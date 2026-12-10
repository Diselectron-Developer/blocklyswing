/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks for Arduino installations on this computer: Arduino IDE 2, Arduino
 * IDE 1.x (installed or portable), and arduino-cli on its own. Each result
 * says which folders BlocklySwing should use with it.
 */
final class ArduinoFinder {

    enum Kind {
        IDE2("Arduino IDE 2"), IDE1("Arduino IDE 1.x"), IDE1_PORTABLE("Arduino IDE 1.x (portable)"), CLI("arduino-cli");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /** One installation and the folders that go with it. */
    static final class Install {
        final Kind kind;
        final File folder;
        String version = "";
        File cli;        // arduino-cli program, if this installation has one
        File dataDir;    // where its board cores live (packages/)
        File sketchbook; // where its libraries live (libraries/)
        File ideDir;     // IDE 1.x folder (bundled AVR core and libraries)

        Install(Kind kind, File folder) {
            this.kind = kind;
            this.folder = folder;
        }

        /** Number of board cores in its data folder (or bundled with it). */
        int cores() {
            int n = 0;
            File[] vendors = dataDir == null ? null : new File(dataDir, "packages").listFiles(File::isDirectory);
            if (vendors != null) {
                for (File v : vendors) {
                    File[] archs = new File(v, "hardware").listFiles(File::isDirectory);
                    n += archs == null ? 0 : archs.length;
                }
            }
            if (ideDir != null && new File(ideDir, "hardware/arduino/avr/boards.txt").isFile()) {
                n++;
            }
            return n;
        }

        @Override
        public String toString() {
            return kind.label + (version.isEmpty() ? "" : " " + version) + " — " + folder.getPath();
        }
    }

    private ArduinoFinder() {
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static boolean mac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    private static volatile List<Install> quick;

    /** {@link #quick()} if it has already run, else null (never waits: for the UI thread). */
    static List<Install> quickIfDone() {
        return quick;
    }

    /** findAll(false), worked out once per run (used when nothing is set and nothing obvious was found). */
    static synchronized List<Install> quick() {
        if (quick == null) {
            quick = findAll(false);
        }
        return quick;
    }

    /**
     * Everything found on this computer, best first (IDE 2, IDE 1.x,
     * arduino-cli). {@code deep} also looks at the root of every drive, for
     * portable copies such as D:\arduino-1.8.19 (slower with network drives).
     */
    static List<Install> findAll(boolean deep) {
        Set<File> places = new LinkedHashSet<>();
        String home = System.getProperty("user.home");
        if (windows()) {
            String local = System.getenv("LOCALAPPDATA");
            for (String pf : new String[]{System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"),
                local == null ? null : local + "\\Programs"}) {
                if (pf != null) {
                    places.add(new File(pf));
                }
            }
            places.addAll(registryInstallFolders());
            if (deep) {
                for (File root : File.listRoots()) {
                    places.add(root); // portable copies such as D:\arduino-1.8.19
                }
            }
        } else if (mac()) {
            places.add(new File("/Applications"));
            places.add(new File(home, "Applications"));
        } else {
            places.addAll(Arrays.asList(new File("/opt"), new File("/usr/share"), new File("/usr/local/share"),
                    new File(home, ".local/share"), new File(home, "Applications")));
        }
        places.addAll(Arrays.asList(new File(home), new File(home, "Downloads"), new File(home, "Desktop"),
                new File(home, "Documents")));
        List<Install> out = scan(new ArrayList<>(places));
        addStandaloneCli(out);
        return out;
    }

    /**
     * Look in each place, and in its sub-folders whose name says "arduino",
     * for IDE installations (one level deep, so a drive root stays quick).
     */
    static List<Install> scan(List<File> places) {
        Map<String, Install> found = new LinkedHashMap<>();
        for (File place : places) {
            if (place == null || !place.isDirectory()) {
                continue;
            }
            List<File> candidates = new ArrayList<>();
            candidates.add(place);
            File[] subs = place.listFiles(f -> f.isDirectory() && f.getName().toLowerCase().contains("arduino"));
            if (subs != null) {
                candidates.addAll(Arrays.asList(subs));
            }
            for (File c : candidates) {
                Install in = identify(c);
                if (in != null) {
                    try {
                        found.putIfAbsent(c.getCanonicalPath(), in);
                    } catch (IOException e) {
                        found.putIfAbsent(c.getAbsolutePath(), in);
                    }
                }
            }
        }
        List<Install> out = new ArrayList<>(found.values());
        // ones with board cores first, then IDE 2, IDE 1.x, arduino-cli, newest first
        out.sort((a, b) -> (a.cores() > 0) != (b.cores() > 0) ? (a.cores() > 0 ? -1 : 1)
                : a.kind.ordinal() != b.kind.ordinal() ? a.kind.ordinal() - b.kind.ordinal()
                : ArduinoEnv.compareVersions(b.version, a.version));
        return out;
    }

    /** What kind of Arduino folder this is, or null. */
    static Install identify(File dir) {
        String exe = windows() ? "arduino-cli.exe" : "arduino-cli";
        // IDE 2 (Windows/Linux layout, and the macOS app bundle)
        for (File res : new File[]{new File(dir, "resources/app"), new File(dir, "Contents/Resources/app")}) {
            File cli = new File(res, "lib/backend/resources/" + exe);
            if (cli.isFile()) {
                Install in = new Install(Kind.IDE2, dir);
                in.cli = cli;
                in.version = jsonVersion(new File(res, "package.json"));
                in.dataDir = firstDir(ArduinoEnv.defaultDataDirs());
                in.sketchbook = firstDir(ArduinoEnv.defaultSketchbooks(in.dataDir));
                return in;
            }
        }
        // IDE 1.x: has hardware/arduino/avr (macOS: inside Contents/Java)
        for (File base : new File[]{dir, new File(dir, "Contents/Java")}) {
            if (new File(base, "hardware/arduino/avr/boards.txt").isFile() && new File(base, "lib").isDirectory()) {
                File portable = new File(base, "portable");
                boolean isPortable = portable.isDirectory();
                Install in = new Install(isPortable ? Kind.IDE1_PORTABLE : Kind.IDE1, dir);
                in.version = readFirstLine(new File(base, "lib/version.txt"));
                in.ideDir = base;
                if (isPortable) { // everything lives inside the IDE folder
                    in.dataDir = portable;
                    in.sketchbook = new File(portable, "sketchbook");
                } else {
                    in.dataDir = firstDir(ArduinoEnv.defaultDataDirs());
                    in.sketchbook = firstDir(ArduinoEnv.defaultSketchbooks(in.dataDir));
                }
                File cli = new File(base, exe); // some people drop arduino-cli next to the IDE
                in.cli = cli.isFile() ? cli : null;
                return in;
            }
        }
        // arduino-cli on its own, in this folder
        File cli = new File(dir, exe);
        if (cli.isFile() && !new File(dir, "resources").isDirectory()) {
            Install in = new Install(Kind.CLI, dir);
            in.cli = cli;
            in.dataDir = firstDir(ArduinoEnv.defaultDataDirs());
            in.sketchbook = firstDir(ArduinoEnv.defaultSketchbooks(in.dataDir));
            return in;
        }
        return null;
    }

    /** The installation an arduino-cli program belongs to (IDE 2 bundles it deep inside). */
    static Install forCli(File cli) {
        File d = cli == null ? null : cli.getAbsoluteFile().getParentFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            Install in = identify(d);
            if (in != null && in.cli != null && canonical(in.cli).equals(canonical(cli))) {
                return in;
            }
        }
        Install in = new Install(Kind.CLI, cli == null ? new File(".") : cli.getParentFile());
        in.cli = cli;
        return in;
    }

    /** True for the copy in BlocklySwing's tools/arduino-cli folder. */
    static boolean isBundled(Install in) {
        return in.kind == Kind.CLI && in.cli != null && canonical(in.cli.getParentFile()).replace('\\', '/')
                .endsWith("tools/arduino-cli");
    }

    /** "Arduino IDE 2.3.4", "Arduino IDE 1.8.19 (portable)", "arduino-cli 1.6.0 (bundled)". */
    static String shortName(Install in) {
        String v = in.version.isEmpty() ? "" : " " + in.version;
        if (isBundled(in)) {
            return "arduino-cli" + v + " (bundled)";
        }
        switch (in.kind) {
            case IDE2:
                return "Arduino IDE" + (v.isEmpty() ? " 2" : v);
            case IDE1:
                return "Arduino IDE" + (v.isEmpty() ? " 1.x" : v);
            case IDE1_PORTABLE:
                return "Arduino IDE" + (v.isEmpty() ? " 1.x" : v) + " (portable)";
            default:
                return "arduino-cli" + v;
        }
    }

    /** arduino-cli on the PATH or from a package manager, if not found already. */
    private static void addStandaloneCli(List<Install> out) {
        Set<String> have = new LinkedHashSet<>();
        for (Install in : out) {
            if (in.cli != null) {
                have.add(canonical(in.cli));
            }
        }
        List<File> extra = new ArrayList<>(ArduinoCli.candidates());
        String home = System.getProperty("user.home");
        String local = System.getenv("LOCALAPPDATA");
        if (windows()) {
            extra.add(new File(home, "scoop\\shims\\arduino-cli.exe"));
            extra.add(new File("C:\\ProgramData\\chocolatey\\bin\\arduino-cli.exe"));
            if (local != null) {
                extra.add(new File(local, "Microsoft\\WinGet\\Links\\arduino-cli.exe"));
            }
        }
        for (File f : extra) {
            if (f.isFile() && !f.getPath().replace('\\', '/').contains("lib/backend/resources") && have.add(canonical(f))) {
                Install in = new Install(Kind.CLI, f.getParentFile());
                in.cli = f;
                in.dataDir = firstDir(ArduinoEnv.defaultDataDirs());
                in.sketchbook = firstDir(ArduinoEnv.defaultSketchbooks(in.dataDir));
                out.add(in);
            }
        }
    }

    // ── Windows: installed programs ──────────────────────────────────────────
    private static final Pattern REG_VALUE = Pattern.compile("^\\s+(InstallLocation|UninstallString|DisplayIcon)\\s+REG_\\w+\\s+(.+)$");

    /** Install folders of programs called "Arduino…" in Windows' list of installed programs. */
    static List<File> registryInstallFolders() {
        List<File> out = new ArrayList<>();
        if (!windows()) {
            return out;
        }
        String[] roots = {
            "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKLM\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKCU\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall"};
        for (String root : roots) {
            String all = run("reg", "query", root, "/s", "/f", "Arduino", "/d");
            if (all == null) {
                continue;
            }
            for (String key : all.split("\r?\n")) {
                if (!key.startsWith("HKEY_")) {
                    continue;
                }
                String vals = run("reg", "query", key.trim());
                if (vals != null) {
                    out.addAll(parseRegistryFolders(vals));
                }
            }
        }
        return out;
    }

    /** Folders named by InstallLocation / UninstallString / DisplayIcon values of one key. */
    static List<File> parseRegistryFolders(String regOutput) {
        List<File> out = new ArrayList<>();
        for (String line : regOutput.split("\r?\n")) {
            Matcher m = REG_VALUE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            String v = m.group(2).trim();
            if (v.startsWith("\"")) {
                int e = v.indexOf('"', 1);
                v = e > 0 ? v.substring(1, e) : v.substring(1);
            } else if (!m.group(1).equals("InstallLocation")) {
                int sp = v.toLowerCase().indexOf(".exe");
                v = sp > 0 ? v.substring(0, sp + 4) : v;
            }
            v = v.replaceAll(",\\d+$", ""); // DisplayIcon "...\\app.exe,0"
            if (v.toLowerCase().endsWith(".exe")) { // the folder of the program
                int cut = Math.max(v.lastIndexOf('\\'), v.lastIndexOf('/'));
                v = cut > 0 ? v.substring(0, cut) : "";
            }
            if (!v.isEmpty()) {
                out.add(new File(v));
            }
        }
        return out;
    }

    private static String run(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            return p.exitValue() == 0 ? sb.toString() : null;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    // ── Small helpers ────────────────────────────────────────────────────────
    private static File firstDir(List<File> l) {
        for (File f : l) {
            if (f != null && f.isDirectory()) {
                return f;
            }
        }
        return null;
    }

    private static String readFirstLine(File f) {
        try {
            List<String> l = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            return l.isEmpty() ? "" : l.get(0).trim();
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static String jsonVersion(File packageJson) {
        try {
            String s = new String(Files.readAllBytes(packageJson.toPath()), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"").matcher(s);
            return m.find() ? m.group(1) : "";
        } catch (IOException e) {
            return "";
        }
    }

    private static String canonical(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }
}
