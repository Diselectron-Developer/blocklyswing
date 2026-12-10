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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What Arduino has installed on this computer: board cores (boards.txt,
 * platform.txt, variants) and libraries.
 *
 * Arduino IDE 1.8, IDE 2 and arduino-cli all keep these in the same places,
 * so reading the folders works with any of them and needs no extra program:
 * <ul>
 * <li>data folder ("Arduino15"): packages/&lt;vendor&gt;/hardware/&lt;arch&gt;/&lt;version&gt;/</li>
 * <li>sketchbook ("Documents/Arduino"): libraries/ and hardware/&lt;vendor&gt;/&lt;arch&gt;/</li>
 * <li>IDE 1.x install folder: hardware/arduino/avr/ and libraries/</li>
 * </ul>
 */
public final class ArduinoEnv {

    /** One menu of board options, e.g. "cpu" = "Processor". */
    public static final class Menu {
        public final String id;
        public final String label;
        /** option id → label, in boards.txt order (the first is Arduino's default). */
        public final Map<String, String> options = new LinkedHashMap<>();

        Menu(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public String defaultOption() {
            return options.isEmpty() ? null : options.keySet().iterator().next();
        }
    }

    /** A board from an installed core's boards.txt. */
    public static final class InstalledBoard {
        public final Platform platform;
        public final String id;
        public String name;
        public String variant;
        public boolean hidden;
        public final Map<String, Menu> menus = new LinkedHashMap<>();

        InstalledBoard(Platform p, String id) {
            this.platform = p;
            this.id = id;
        }

        /** vendor:arch:board */
        public String fqbn() {
            return platform.vendor + ":" + platform.arch + ":" + id;
        }

        /** The variant's pins_arduino.h, or null. */
        public File pinsHeader() {
            if (variant == null || variant.isEmpty() || variant.contains(":")) {
                return null;
            }
            File f = new File(new File(new File(platform.root, "variants"), variant), "pins_arduino.h");
            return f.isFile() ? f : null;
        }
    }

    /** An installed core, e.g. "Arduino AVR Boards" 1.8.6. */
    public static final class Platform {
        public final String vendor, arch, version;
        public final File root;
        public String name;
        public final List<InstalledBoard> boards = new ArrayList<>();

        Platform(String vendor, String arch, String version, File root) {
            this.vendor = vendor;
            this.arch = arch;
            this.version = version;
            this.root = root;
        }
    }

    /** What the app found at its last scan (null until then, or in tests). */
    public static volatile ArduinoEnv current;

    // ── Folders ──────────────────────────────────────────────────────────────
    public final File dataDir, sketchbookDir, ideDir;
    public final List<Platform> platforms = new ArrayList<>();
    private final Set<String> globalHeaders = new HashSet<>();
    private final Map<Platform, Set<String>> platformHeaders = new HashMap<>();
    public long scanMillis;

    private ArduinoEnv(File dataDir, File sketchbookDir, File ideDir) {
        this.dataDir = dataDir;
        this.sketchbookDir = sketchbookDir;
        this.ideDir = ideDir;
    }

    /** True when at least one board core was found. */
    public boolean found() {
        return !platforms.isEmpty();
    }

    public int boardCount() {
        int n = 0;
        for (Platform p : platforms) {
            for (InstalledBoard b : p.boards) {
                if (!b.hidden) {
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * Find and read the Arduino folders. Each argument overrides automatic
     * detection when not null/empty.
     */
    public static ArduinoEnv scan(String dataOverride, String sketchbookOverride, String ideOverride) {
        long t0 = System.currentTimeMillis();
        File data = pick(dataOverride, defaultDataDirs());
        File sketch = pick(sketchbookOverride, defaultSketchbooks(data));
        File ide = pick(ideOverride, defaultIdeDirs());
        ArduinoEnv env = new ArduinoEnv(data, sketch, ide);
        if (data != null) {
            File pk = new File(data, "packages");
            for (File vendor : list(pk)) {
                for (File arch : list(new File(vendor, "hardware"))) {
                    File newest = newestVersion(arch);
                    if (newest != null) {
                        env.addPlatform(vendor.getName(), arch.getName(), newest.getName(), newest);
                    }
                }
            }
        }
        // IDE 1.x bundled core, and hand-installed cores in sketchbook/hardware
        for (File hw : new File[]{ide == null ? null : new File(ide, "hardware"),
            sketch == null ? null : new File(sketch, "hardware")}) {
            for (File vendor : list(hw)) {
                for (File arch : list(vendor)) {
                    if (new File(arch, "boards.txt").isFile() && !env.has(vendor.getName(), arch.getName())) {
                        env.addPlatform(vendor.getName(), arch.getName(), "", arch);
                    }
                }
            }
        }
        // Libraries everyone can use
        for (File libs : new File[]{sketch == null ? null : new File(sketch, "libraries"),
            data == null ? null : new File(data, "libraries"),
            ide == null ? null : new File(ide, "libraries")}) {
            addHeaders(libs, env.globalHeaders);
        }
        env.scanMillis = System.currentTimeMillis() - t0;
        return env;
    }

    private boolean has(String vendor, String arch) {
        for (Platform p : platforms) {
            if (p.vendor.equals(vendor) && p.arch.equals(arch)) {
                return true;
            }
        }
        return false;
    }

    private void addPlatform(String vendor, String arch, String version, File root) {
        File boardsTxt = new File(root, "boards.txt");
        if (!boardsTxt.isFile()) {
            return;
        }
        Platform p = new Platform(vendor, arch, version, root);
        p.name = readName(new File(root, "platform.txt"), vendor + " " + arch);
        try {
            readBoards(p, boardsTxt);
            File local = new File(root, "boards.local.txt");
            if (local.isFile()) {
                readBoards(p, local);
            }
        } catch (IOException e) {
            return;
        }
        if (p.boards.isEmpty()) {
            return;
        }
        platforms.add(p);
        Set<String> h = new HashSet<>();
        addHeaders(new File(root, "libraries"), h);
        File cores = new File(root, "cores");
        for (File c : list(cores)) {
            addHeaderFiles(c, h);
        }
        platformHeaders.put(p, h);
    }

    // ── boards.txt ───────────────────────────────────────────────────────────
    /**
     * Reads only what BlocklySwing needs: names, variants, hidden flags and
     * option menus. ESP32's boards.txt is several MB, so this is one pass with
     * plain string work.
     */
    static void readBoards(Platform p, File f) throws IOException {
        Map<String, String> menuLabels = new HashMap<>();
        Map<String, InstalledBoard> byId = new LinkedHashMap<>();
        for (InstalledBoard b : p.boards) {
            byId.put(b.id, b);
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Files.newInputStream(f.toPath()),
                StandardCharsets.UTF_8), 1 << 16)) {
            String line;
            while ((line = r.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq <= 0 || line.charAt(0) == '#') {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String val = line.substring(eq + 1).trim();
                if (key.startsWith("menu.")) {
                    menuLabels.put(key.substring(5), val);
                    continue;
                }
                int d1 = key.indexOf('.');
                if (d1 <= 0) {
                    continue;
                }
                String id = key.substring(0, d1);
                String rest = key.substring(d1 + 1);
                InstalledBoard b = byId.get(id);
                if (b == null) {
                    if (!rest.equals("name")) {
                        // properties before the name line still belong to the board
                        if (!(rest.equals("build.variant") || rest.equals("hide") || rest.startsWith("menu."))) {
                            continue;
                        }
                    }
                    b = new InstalledBoard(p, id);
                    byId.put(id, b);
                }
                switch (rest) {
                    case "name":
                        b.name = val;
                        break;
                    case "build.variant":
                        b.variant = val;
                        break;
                    case "hide":
                        b.hidden = true;
                        break;
                    default:
                        if (rest.startsWith("menu.")) {
                            // menu.<menu>.<option> = label   (deeper keys are option properties)
                            String m = rest.substring(5);
                            int d2 = m.indexOf('.');
                            if (d2 > 0 && m.indexOf('.', d2 + 1) < 0) {
                                String menuId = m.substring(0, d2);
                                Menu menu = b.menus.get(menuId);
                                if (menu == null) {
                                    menu = new Menu(menuId, menuId);
                                    b.menus.put(menuId, menu);
                                }
                                menu.options.put(m.substring(d2 + 1), val);
                            }
                        }
                        break;
                }
            }
        }
        p.boards.clear();
        for (InstalledBoard b : byId.values()) {
            if (b.name == null) {
                continue; // property set with no board (e.g. a template block)
            }
            Map<String, Menu> fixed = new LinkedHashMap<>();
            for (Menu m : b.menus.values()) {
                Menu nm = new Menu(m.id, menuLabels.containsKey(m.id) ? menuLabels.get(m.id) : m.id);
                nm.options.putAll(m.options);
                fixed.put(m.id, nm);
            }
            b.menus.clear();
            b.menus.putAll(fixed);
            p.boards.add(b);
        }
    }

    private static String readName(File platformTxt, String fallback) {
        if (platformTxt.isFile()) {
            try (BufferedReader r = Files.newBufferedReader(platformTxt.toPath(), StandardCharsets.UTF_8)) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("name=")) {
                        return line.substring(5).trim();
                    }
                }
            } catch (IOException ignored) {
            }
        }
        return fallback;
    }

    // ── Libraries ────────────────────────────────────────────────────────────
    private static void addHeaders(File libsDir, Set<String> into) {
        for (File lib : list(libsDir)) {
            addHeaderFiles(lib, into);
            addHeaderFiles(new File(lib, "src"), into);
        }
    }

    private static void addHeaderFiles(File dir, Set<String> into) {
        File[] hs = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".h") || n.endsWith(".hpp"));
        if (hs != null) {
            for (File h : hs) {
                into.add(h.getName());
            }
        }
    }

    /**
     * Can a sketch for this board include {@code header}? True when it is in a
     * library folder, the board's core, or when we can't tell (no Arduino found).
     */
    public boolean hasHeader(String header, Board board) {
        if (!found() || header == null) {
            return true;
        }
        if (globalHeaders.contains(header)) {
            return true;
        }
        Platform p = board == null || board.installed == null ? null : board.installed.platform;
        if (p == null) {
            // not an installed board: any core that has it will do
            for (Set<String> s : platformHeaders.values()) {
                if (s.contains(header)) {
                    return true;
                }
            }
            return false;
        }
        Set<String> s = platformHeaders.get(p);
        return s != null && s.contains(header);
    }

    /** Library Manager names for the libraries our blocks use. */
    private static final Map<String, String> LIBRARY_NAMES = new HashMap<>();

    static {
        LIBRARY_NAMES.put("LiquidCrystal_I2C.h", "LiquidCrystal I2C");
        LIBRARY_NAMES.put("Adafruit_NeoPixel.h", "Adafruit NeoPixel");
        LIBRARY_NAMES.put("DHT.h", "DHT sensor library");
        LIBRARY_NAMES.put("ESP32Servo.h", "ESP32Servo");
        LIBRARY_NAMES.put("Servo.h", "Servo");
        LIBRARY_NAMES.put("Stepper.h", "Stepper");
        LIBRARY_NAMES.put("AccelStepper.h", "AccelStepper");
        LIBRARY_NAMES.put("Otto.h", "OttoDIYLib");
        LIBRARY_NAMES.put("LedControl.h", "LedControl");
        LIBRARY_NAMES.put("Adafruit_LEDBackpack.h", "Adafruit LED Backpack Library");
        LIBRARY_NAMES.put("Adafruit_GFX.h", "Adafruit GFX Library");
        LIBRARY_NAMES.put("Adafruit_SSD1306.h", "Adafruit SSD1306");
    }

    /** "LiquidCrystal I2C" for LiquidCrystal_I2C.h, or null. */
    public static String libraryFor(String header) {
        return LIBRARY_NAMES.get(header);
    }

    /**
     * Libraries a block needs that aren't installed, by Library Manager name: for each header it
     * includes that can't be found, the name we know for it, else the block's own "libraries".
     * Headers nobody can name are added to {@code unnamed}.
     */
    public java.util.Set<String> missingLibraries(BlockDefinition d, Board board, java.util.Set<String> unnamed) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (!found() || board == null) {
            return out;
        }
        for (String h : headersOf(d, board)) {
            if (hasHeader(h, board)) {
                continue;
            }
            String lib = libraryFor(h);
            if (lib != null) {
                out.add(lib);
            } else if (!d.libraries.isEmpty()) {
                out.addAll(d.libraries);
            } else if (unnamed != null) {
                unnamed.add(h);
            }
        }
        return out;
    }

    /** The headers a block includes on this board (board-chosen ones resolved, raw # lines skipped). */
    public static List<String> headersOf(BlockDefinition d, Board board) {
        List<String> needs = new ArrayList<>();
        for (String inc : d.includes) {
            String h = inc.startsWith("@") ? board.header(inc.substring(1)) : inc;
            if (h != null && !h.trim().isEmpty() && !h.startsWith("#")) {
                needs.add(h.trim());
            }
        }
        if (d.type.startsWith("otto_")) {
            needs.add("Otto.h"); // added by the code generator, not listed in the block
        }
        if (d.type.startsWith("servo_") && board.servoHeader != null) {
            needs.add(board.servoHeader);
        }
        return needs;
    }

    // ── Finding the folders ──────────────────────────────────────────────────
    private static File pick(String override, List<File> candidates) {
        if (override != null && !override.trim().isEmpty()) {
            File f = new File(override.trim());
            return f.isDirectory() ? f : null;
        }
        for (File f : candidates) {
            if (f != null && f.isDirectory()) {
                return f;
            }
        }
        return null;
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static boolean mac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    static List<File> defaultDataDirs() {
        List<File> l = new ArrayList<>();
        String home = System.getProperty("user.home");
        File yaml = cliYamlDir("data");
        if (yaml != null) {
            l.add(yaml);
        }
        if (windows()) {
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) {
                l.add(new File(local, "Arduino15"));
            }
            l.add(new File(home, "AppData\\Local\\Arduino15"));
            l.add(new File(home, "Documents\\ArduinoData")); // Microsoft Store IDE
        } else if (mac()) {
            l.add(new File(home, "Library/Arduino15"));
        } else {
            l.add(new File(home, ".arduino15"));
        }
        return l;
    }

    static List<File> defaultSketchbooks(File dataDir) {
        List<File> l = new ArrayList<>();
        String home = System.getProperty("user.home");
        File yaml = cliYamlDir("user");
        if (yaml != null) {
            l.add(yaml);
        }
        String pref = ide1Preference(dataDir, "sketchbook.path");
        if (pref != null) {
            l.add(new File(pref));
        }
        l.add(new File(home, mac() || windows() ? "Documents/Arduino" : "Arduino"));
        l.add(new File(home, "Arduino"));
        return l;
    }

    static List<File> defaultIdeDirs() {
        List<File> l = new ArrayList<>();
        if (windows()) {
            for (String env : new String[]{"ProgramFiles(x86)", "ProgramFiles"}) {
                String pf = System.getenv(env);
                if (pf != null) {
                    l.add(new File(pf, "Arduino"));
                }
            }
        } else if (mac()) {
            l.add(new File("/Applications/Arduino.app/Contents/Java"));
        } else {
            l.add(new File("/usr/share/arduino"));
        }
        return l;
    }

    /** "directories: data/user:" from the arduino-cli.yaml that IDE 2 or arduino-cli wrote. */
    private static File cliYamlDir(String key) {
        String home = System.getProperty("user.home");
        List<File> yamls = new ArrayList<>();
        yamls.add(new File(home, ".arduinoIDE/arduino-cli.yaml"));
        for (File d : new File[]{windows() && System.getenv("LOCALAPPDATA") != null
            ? new File(System.getenv("LOCALAPPDATA"), "Arduino15") : null,
            new File(home, mac() ? "Library/Arduino15" : ".arduino15")}) {
            if (d != null) {
                yamls.add(new File(d, "arduino-cli.yaml"));
            }
        }
        for (File y : yamls) {
            if (!y.isFile()) {
                continue;
            }
            try {
                boolean inDirs = false;
                for (String line : Files.readAllLines(y.toPath(), StandardCharsets.UTF_8)) {
                    if (!line.startsWith(" ") && !line.startsWith("\t")) {
                        inDirs = line.trim().startsWith("directories:");
                        continue;
                    }
                    String t = line.trim();
                    if (inDirs && t.startsWith(key + ":")) {
                        String v = t.substring(key.length() + 1).trim().replaceAll("^[\"']|[\"']$", "");
                        if (!v.isEmpty() && new File(v).isDirectory()) {
                            return new File(v);
                        }
                    }
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static String ide1Preference(File dataDir, String key) {
        if (dataDir == null) {
            return null;
        }
        File prefs = new File(dataDir, "preferences.txt");
        if (!prefs.isFile()) {
            return null;
        }
        try {
            for (String line : Files.readAllLines(prefs.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith(key + "=")) {
                    return line.substring(key.length() + 1).trim();
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    private static List<File> list(File dir) {
        File[] fs = dir == null ? null : dir.listFiles(File::isDirectory);
        if (fs == null) {
            return Collections.emptyList();
        }
        List<File> l = new ArrayList<>();
        for (File f : fs) {
            l.add(f);
        }
        l.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return l;
    }

    /** The highest version folder (1.8.10 beats 1.8.9). */
    private static File newestVersion(File arch) {
        File best = null;
        for (File v : list(arch)) {
            if (new File(v, "boards.txt").isFile() && (best == null || compareVersions(v.getName(), best.getName()) > 0)) {
                best = v;
            }
        }
        return best;
    }

    static int compareVersions(String a, String b) {
        String[] x = a.split("[.\\-+]"), y = b.split("[.\\-+]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0", q = i < y.length ? y[i] : "0";
            int c;
            if (p.matches("\\d+") && q.matches("\\d+")) {
                c = Long.compare(Long.parseLong(p), Long.parseLong(q));
            } else {
                c = p.compareTo(q);
            }
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }
}
