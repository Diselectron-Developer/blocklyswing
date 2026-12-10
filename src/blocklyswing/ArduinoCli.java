/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Runs arduino-cli: compile, upload, list ports, serial monitor, install
 * libraries. Found from the user's setting, the PATH, or the copy that
 * Arduino IDE 2 ships inside its install folder.
 */
public final class ArduinoCli {

    /** A serial port from {@code board list}. */
    public static final class Port {
        public final String address, label, protocolLabel, boardName, boardFqbn;

        Port(String address, String label, String protocolLabel, String boardName, String boardFqbn) {
            this.address = address;
            this.label = label == null || label.isEmpty() ? address : label;
            this.protocolLabel = protocolLabel == null ? "" : protocolLabel;
            this.boardName = boardName;
            this.boardFqbn = boardFqbn;
        }

        @Override
        public String toString() {
            return boardName != null ? label + "  (" + boardName + ")" : label;
        }
    }

    /** A running command; {@link #cancel()} stops it. */
    public static final class Task {
        private volatile Process process;
        private volatile boolean cancelled;

        /** Stop it. Returns at once: waiting for the process to end happens on another thread. */
        public void cancel() {
            cancelled = true;
            final Process p = process;
            if (p != null) {
                p.destroy();
                Thread t = new Thread(() -> {
                    try {
                        if (!p.waitFor(2, TimeUnit.SECONDS)) {
                            p.destroyForcibly();
                        }
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }, "arduino-cli-stop");
                t.setDaemon(true);
                t.start();
            }
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public boolean isRunning() {
            Process p = process;
            return p != null && p.isAlive();
        }
    }

    public final File exe;
    private String version;

    private ArduinoCli(File exe) {
        this.exe = exe;
    }

    // ── Finding it ───────────────────────────────────────────────────────────
    /** arduino-cli from the setting, the PATH or an Arduino IDE 2 install; null if none. */
    public static ArduinoCli find(String override) {
        File f = locate(override);
        return f == null ? null : new ArduinoCli(f);
    }

    static File locate(String override) {
        if (override != null && !override.trim().isEmpty()) {
            File f = new File(override.trim());
            if (f.isDirectory()) {
                f = new File(f, exeName());
            }
            return f.isFile() ? f : null;
        }
        for (File f : candidates()) {
            if (f.isFile() && f.canExecute()) {
                return f;
            }
        }
        return null;
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static String exeName() {
        return windows() ? "arduino-cli.exe" : "arduino-cli";
    }

    /**
     * The copy shipped in tools/arduino-cli: next to the project when run
     * from NetBeans (build/classes), or next to the jar (dist/blockly.jar),
     * or in the working folder.
     */
    static List<File> bundled() {
        List<File> l = new ArrayList<>();
        List<File> bases = new ArrayList<>();
        bases.add(new File(System.getProperty("user.dir")));
        try {
            File here = new File(ArduinoCli.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            for (int i = 0; i < 4 && here != null; i++, here = here.getParentFile()) {
                bases.add(here);
            }
        } catch (Exception ignored) { // no code source (unusual class loaders): working folder only
        }
        for (File b : bases) {
            File f = new File(b, "tools/arduino-cli/" + exeName());
            if (!l.contains(f)) {
                l.add(f);
            }
        }
        return l;
    }

    static List<File> candidates() {
        List<File> l = new ArrayList<>(bundled());
        String path = System.getenv("PATH");
        if (path != null) {
            for (String d : path.split(File.pathSeparator)) {
                if (!d.isEmpty()) {
                    l.add(new File(d, exeName()));
                }
            }
        }
        String inIde = "resources/app/lib/backend/resources/" + exeName();
        String home = System.getProperty("user.home");
        if (windows()) {
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) {
                l.add(new File(local, "Programs/Arduino IDE/" + inIde));
                l.add(new File(local, "Arduino15/" + exeName()));
            }
            for (String env : new String[]{"ProgramFiles", "ProgramFiles(x86)"}) {
                String pf = System.getenv(env);
                if (pf != null) {
                    l.add(new File(pf, "Arduino IDE/" + inIde));
                    l.add(new File(pf, "Arduino CLI/" + exeName()));
                }
            }
        } else if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            l.add(new File("/Applications/Arduino IDE.app/Contents/Resources/app/lib/backend/resources/arduino-cli"));
            l.add(new File("/opt/homebrew/bin/arduino-cli"));
            l.add(new File("/usr/local/bin/arduino-cli"));
        } else {
            l.add(new File(home, "bin/arduino-cli"));
            l.add(new File(home, ".local/bin/arduino-cli"));
            l.add(new File("/opt/arduino-ide/" + inIde));
        }
        return l;
    }

    // ── Running ──────────────────────────────────────────────────────────────
    /**
     * A process for {@code args}. It uses the same folders BlocklySwing read
     * (so a copy bundled with IDE 2 still sees your cores and libraries) and
     * IDE 2's settings file when there is one (for extra board-manager URLs).
     */
    ProcessBuilder builder(List<String> args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(exe.getPath());
        File ideConfig = new File(System.getProperty("user.home"), ".arduinoIDE/arduino-cli.yaml");
        if (ideConfig.isFile()) {
            cmd.add("--config-file");
            cmd.add(ideConfig.getPath());
        }
        cmd.addAll(args);
        cmd.add("--no-color"); // no ANSI colour codes in the output (they show as boxes in the log)
        ProcessBuilder pb = new ProcessBuilder(cmd);
        Map<String, String> env = pb.environment();
        env.put("NO_COLOR", "1"); // the same for tools that follow this convention
        env.put("ARDUINO_BUILD_CACHE_PATH", AppData.buildCache().getPath()); // compiled cores: in the app's data folder, not %TEMP%
        ArduinoEnv ae = ArduinoEnv.current;
        if (ae != null && ae.dataDir != null) {
            env.put("ARDUINO_DIRECTORIES_DATA", ae.dataDir.getPath());
        }
        if (ae != null && ae.sketchbookDir != null) {
            env.put("ARDUINO_DIRECTORIES_USER", ae.sketchbookDir.getPath());
        }
        env.put("ARDUINO_UPDATER_ENABLE_NOTIFICATION", "false");
        pb.redirectErrorStream(true);
        return pb;
    }

    /**
     * Run in the background, handing each output line to {@code onLine} (on
     * the reader thread) and the exit code to {@code onExit} (-1: could not
     * start or was cancelled).
     */
    public Task run(List<String> args, Consumer<String> onLine, IntConsumer onExit) {
        return run(args, onLine, null, onExit);
    }

    /**
     * As above; {@code onPartial} (may be null) also gets the start of a line
     * that is still being written, e.g. avrdude's "Writing | ####".
     */
    public Task run(List<String> args, Consumer<String> onLine, Consumer<String> onPartial, IntConsumer onExit) {
        Task t = new Task();
        Thread th = new Thread(() -> {
            int code = -1;
            try {
                Process p = builder(args).start();
                t.process = p;
                p.getOutputStream().close();
                readLines(p.getInputStream(), onLine, onPartial);
                code = p.waitFor();
            } catch (IOException e) {
                onLine.accept("! " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            onExit.accept(t.cancelled ? -1 : code);
        }, "arduino-cli");
        th.setDaemon(true);
        th.start();
        return t;
    }

    /** Split a byte stream into lines (\n, \r\n, or \r used by progress bars). */
    /** Terminal colour / cursor codes (ESC [ … m and the like). */
    private static final java.util.regex.Pattern ANSI = java.util.regex.Pattern.compile(
            "\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B[@-Z\\\\-_]");

    /** A line without terminal colour codes, in case a tool still sends them. */
    static String plain(String s) {
        return s.indexOf('\u001B') < 0 ? s : ANSI.matcher(s).replaceAll("").replace("\u001B", "");
    }

    static void readLines(InputStream in, Consumer<String> onLine) throws IOException {
        readLines(in, onLine, null);
    }

    /** As above, also passing a part-written line to {@code onPartial} each time a '#' arrives. */
    static void readLines(InputStream in, Consumer<String> onLine, Consumer<String> onPartial) throws IOException {
        ByteArrayOutputStream cur = new ByteArrayOutputStream();
        int c;
        boolean lastCr = false;
        while ((c = in.read()) >= 0) {
            if (c == '\n' || c == '\r') {
                if (!(c == '\n' && lastCr)) {
                    onLine.accept(plain(new String(cur.toByteArray(), StandardCharsets.UTF_8)));
                }
                cur.reset();
                lastCr = c == '\r';
                continue;
            }
            lastCr = false;
            cur.write(c);
            if (c == '#' && onPartial != null) {
                onPartial.accept(plain(new String(cur.toByteArray(), StandardCharsets.UTF_8)));
            }
        }
        if (cur.size() > 0) {
            onLine.accept(plain(new String(cur.toByteArray(), StandardCharsets.UTF_8)));
        }
    }

    /** Run and wait, returning stdout (with stderr); throws on a non-zero exit. */
    String runAndWait(List<String> args, long timeoutSec) throws IOException {
        Process p = builder(args).start();
        p.getOutputStream().close();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try {
                byte[] buf = new byte[8192];
                int n;
                InputStream in = p.getInputStream();
                while ((n = in.read(buf)) > 0) {
                    synchronized (out) {
                        out.write(buf, 0, n);
                    }
                }
            } catch (IOException ignored) {
            }
        });
        reader.setDaemon(true);
        reader.start();
        try {
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("arduino-cli took too long: " + String.join(" ", args));
            }
            reader.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
        String s;
        synchronized (out) {
            s = new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
        if (p.exitValue() != 0) {
            throw new IOException(s.trim().isEmpty() ? "exit code " + p.exitValue() : s.trim());
        }
        return s;
    }

    // ── Commands ─────────────────────────────────────────────────────────────
    /** "1.1.1", or "" if unknown. Cached. */
    public synchronized String version() {
        if (version == null) {
            try {
                String j = runAndWait(Arrays.asList("version", "--format", "json"), 20);
                Map<String, Object> m = MiniJson.obj(MiniJson.parse(j.substring(j.indexOf('{'))));
                version = m == null ? "" : MiniJson.str(m, "VersionString", "");
            } catch (IOException | RuntimeException e) {
                version = "";
            }
        }
        return version;
    }

    /** True for 0.30 or newer (monitor --quiet, --config key=value). */
    boolean modern() {
        String v = version();
        return v.isEmpty() || ArduinoEnv.compareVersions(v, "0.30") >= 0;
    }

    public static List<String> compileArgs(String fqbn, File buildDir, File sketchDir) {
        return compileArgs(fqbn, buildDir, sketchDir, "default", false);
    }

    /** {@code warnings}: none, default, more or all. {@code verbose} adds -v. */
    public static List<String> compileArgs(String fqbn, File buildDir, File sketchDir, String warnings, boolean verbose) {
        List<String> a = new ArrayList<>(Arrays.asList("compile", "--fqbn", fqbn, "--build-path", buildDir.getPath(),
                "--warnings", warnings));
        if (verbose) {
            a.add("-v");
        }
        a.add(sketchDir.getPath());
        return a;
    }

    public static List<String> uploadArgs(String fqbn, String port, File buildDir, File sketchDir) {
        return uploadArgs(fqbn, port, buildDir, sketchDir, false, false);
    }

    /** {@code verify} reads the flash back afterwards (where the board's tools can). */
    public static List<String> uploadArgs(String fqbn, String port, File buildDir, File sketchDir, boolean verbose, boolean verify) {
        List<String> a = new ArrayList<>(Arrays.asList("upload", "-p", port, "--fqbn", fqbn, "--input-dir", buildDir.getPath()));
        if (verbose) {
            a.add("-v");
        }
        if (verify) {
            a.add("--verify");
        }
        a.add(sketchDir.getPath());
        return a;
    }

    /** Serial ports (with the board Arduino recognises on each, if any). */
    public List<Port> listPorts() throws IOException {
        String json = runAndWait(Arrays.asList("board", "list", "--format", "json"), 40);
        return parsePorts(json);
    }

    /** Reads every format arduino-cli has used: 1.x {"detected_ports":[…]} and older top-level arrays. */
    static List<Port> parsePorts(String json) {
        List<Port> out = new ArrayList<>();
        int start = json.indexOf('{') < 0 ? json.indexOf('[')
                : json.indexOf('[') < 0 ? json.indexOf('{') : Math.min(json.indexOf('{'), json.indexOf('['));
        if (start < 0) {
            return out;
        }
        Object root = MiniJson.parse(json.substring(start));
        List<Object> items;
        Map<String, Object> rm = MiniJson.obj(root);
        if (rm != null) {
            items = MiniJson.arr(rm.containsKey("detected_ports") ? rm.get("detected_ports") : rm.get("ports"));
        } else {
            items = MiniJson.arr(root);
        }
        for (Object it : items) {
            Map<String, Object> item = MiniJson.obj(it);
            if (item == null) {
                continue;
            }
            Map<String, Object> port = MiniJson.obj(item.get("port"));
            if (port == null) {
                port = item; // 0.x: fields on the item itself
            }
            String protocol = MiniJson.str(port, "protocol", "serial");
            if (!"serial".equals(protocol)) {
                continue; // network ports (OTA) are not offered here
            }
            String address = MiniJson.str(port, "address", null);
            if (address == null) {
                continue;
            }
            String bname = null, bfqbn = null;
            List<Object> boards = MiniJson.arr(item.containsKey("matching_boards") ? item.get("matching_boards") : item.get("boards"));
            if (!boards.isEmpty()) {
                Map<String, Object> b = MiniJson.obj(boards.get(0));
                if (b != null) {
                    bname = MiniJson.str(b, "name", null);
                    bfqbn = MiniJson.str(b, "fqbn", null);
                }
            }
            out.add(new Port(address, MiniJson.str(port, "label", address),
                    MiniJson.str(port, "protocol_label", MiniJson.str(port, "protocol_label", "")), bname, bfqbn));
        }
        return out;
    }

    /** arguments for the serial monitor at {@code baud}. */
    List<String> monitorArgs(String port, int baud) {
        List<String> a = new ArrayList<>(Arrays.asList("monitor", "-p", port));
        if (modern()) {
            a.add("--config");
            a.add("baudrate=" + baud);
            a.add("--quiet");
        } else {
            a.add("-c");
            a.add("baudrate=" + baud);
        }
        return a;
    }

    /** Start the serial monitor; read its output, write to its input to send. */
    public Process startMonitor(String port, int baud) throws IOException {
        return builder(monitorArgs(port, baud)).start();
    }

    public static List<String> libInstallArgs(String library) {
        return new ArrayList<>(Arrays.asList("lib", "install", library));
    }
}
