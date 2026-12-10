/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Works out how far a compile or an upload has got from what arduino-cli
 * prints. Compiling is run with -v, whose stage lines ("Compiling core...")
 * and command lines give the progress; uploading reads the tools' own bars:
 * avrdude "Writing | #####", esptool "Writing at 0x… (45 %)", bossac
 * "[====  ] 45%".
 * <p>
 * Not thread-safe: feed it from one thread (the reader thread).
 */
final class CliProgress {

    enum Mode { COMPILE, UPLOAD }

    /** Compile stages: line start, percent at its start, percent it creeps toward, phase key, phase text. */
    private static final Object[][] STAGES = {
        {"Detecting libraries used", 4, 15, "pr.libs", "Finding libraries"},
        {"Generating function prototypes", 15, 22, "pr.prototypes", "Generating prototypes"},
        {"Compiling sketch", 22, 35, "pr.sketch", "Compiling sketch"},
        {"Compiling libraries", 35, 50, "pr.libraries", "Compiling libraries"},
        {"Compiling core", 50, 88, "pr.core", "Compiling core"},
        {"Linking everything together", 88, 97, "pr.link", "Linking"},
    };

    /** avrdude's bar, also while it is still being drawn: "Writing | ######". */
    private static final Pattern AVRDUDE = Pattern.compile("^(Reading|Writing) \\| (#*)");
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,3}(?:\\.\\d+)?) ?%");

    private final Mode mode;
    private double pct;
    private double creepTo;
    private String phase;
    private boolean wrote;

    CliProgress(Mode mode) {
        this.mode = mode;
        if (mode == Mode.COMPILE) {
            pct = 1;
            creepTo = 4;
            phase = Msg.t("pr.preparing", "Preparing");
        } else {
            pct = -1; // not known until the tool starts writing
            phase = Msg.t("pr.connecting", "Connecting");
        }
    }

    /** 0–100, or -1 when unknown (show a moving bar). */
    int percent() {
        return pct < 0 ? -1 : (int) Math.min(100, Math.round(pct));
    }

    String phase() {
        return phase;
    }

    /** A whole output line. True when the progress changed. */
    boolean line(String s) {
        double before = pct;
        String ph = phase;
        if (mode == Mode.COMPILE) {
            compileLine(s);
        } else {
            uploadLine(s);
        }
        return before != pct || !ph.equals(phase);
    }

    /** The start of a line that is still being written (avrdude draws its bar one # at a time). */
    boolean partial(String s) {
        if (mode != Mode.UPLOAD) {
            return false;
        }
        double before = pct;
        return avrdude(s) && before != pct;
    }

    /** Mark the end: 100 %. */
    void done() {
        pct = 100;
        phase = Msg.t("pr.done", "Done");
    }

    private void compileLine(String s) {
        for (Object[] st : STAGES) {
            if (s.startsWith((String) st[0])) {
                pct = Math.max(pct, (Integer) st[1]);
                creepTo = (Integer) st[2];
                phase = Msg.t((String) st[3], (String) st[4]);
                return;
            }
        }
        if (s.startsWith("Sketch uses") || s.startsWith("Global variables use")) {
            pct = Math.max(pct, 98);
            return;
        }
        if (isCommand(s) || s.startsWith("Using previously compiled file") || s.startsWith("Using cached")
                || s.startsWith("Compiling library")) {
            pct += (creepTo - pct) * 0.12; // each step goes part of the way to the next stage
        }
    }

    private void uploadLine(String s) {
        if (avrdude(s)) {
            return;
        }
        String l = s.toLowerCase();
        if (l.startsWith("connecting")) {
            phase = Msg.t("pr.connecting", "Connecting");
            return;
        }
        if (l.startsWith("erasing")) {
            phase = Msg.t("pr.erasing", "Erasing");
            return;
        }
        if (l.contains("hash of data verified") || l.contains("bytes of flash verified") || l.startsWith("verify successful")) {
            pct = Math.max(pct, 98);
            phase = Msg.t("pr.verifying", "Verifying");
            return;
        }
        if (l.startsWith("hard resetting") || l.startsWith("leaving") || l.startsWith("reset")) {
            pct = Math.max(pct, 99);
            phase = Msg.t("pr.resetting", "Resetting the board");
            return;
        }
        if (l.startsWith("writing at") || s.startsWith("[")) { // esptool / bossac
            Matcher m = PERCENT.matcher(s);
            if (m.find()) {
                pct = Math.min(97, Double.parseDouble(m.group(1)) * 0.97);
                phase = Msg.t("pr.writing", "Writing");
                wrote = true;
            }
        }
    }

    /** avrdude: signature read 0–5 %, write 5–75 %, verify 75–98 %. */
    private boolean avrdude(String s) {
        Matcher m = AVRDUDE.matcher(s);
        if (!m.find()) {
            return false;
        }
        double f = Math.min(50, m.group(2).length()) / 50.0;
        if (m.group(1).equals("Writing")) {
            wrote = true;
            pct = 5 + 70 * f;
            phase = Msg.t("pr.writing", "Writing");
        } else if (wrote) {
            pct = 75 + 23 * f;
            phase = Msg.t("pr.verifying", "Verifying");
        } else {
            pct = 5 * f;
            phase = Msg.t("pr.connecting", "Connecting");
        }
        return true;
    }

    // ── Which lines verbose output adds ──────────────────────────────────────
    /** A tool's command line, as arduino-cli -v prints it ("C:\…\avr-g++" -c …). */
    static boolean isCommand(String line) {
        String exe;
        if (line.startsWith("\"")) {
            int q = line.indexOf('"', 1);
            if (q < 0) {
                return false;
            }
            exe = line.substring(1, q);
        } else {
            int sp = line.indexOf(' ');
            if (sp < 0) {
                return false;
            }
            exe = line.substring(0, sp);
            if (!(exe.startsWith("/") || exe.matches("^[A-Za-z]:[\\\\/].*"))) {
                return false;
            }
        }
        if (exe.endsWith(":") || exe.contains(".ino:") || exe.contains(".cpp:")) {
            return false; // "/x/sketch.ino: In function 'void loop()':"
        }
        String name = exe.substring(Math.max(exe.lastIndexOf('/'), exe.lastIndexOf('\\')) + 1).toLowerCase();
        return name.contains("gcc") || name.contains("g++") || name.endsWith("-ar") || name.endsWith("-ar.exe")
                || name.contains("objcopy") || name.contains("-size") || name.contains("ctags") || name.contains("esptool")
                || name.contains("python") || name.contains("avrdude") || name.contains("elf2hex") || name.contains("bossac")
                || name.contains("preprocessor") || name.equals("cmd") || name.equals("cmd.exe") || name.equals("bash")
                || name.equals("sh") || name.endsWith(".py") || name.contains("mkspiffs") || name.contains("mklittlefs")
                || name.contains("signing") || name.contains("elf");
    }

    /** Lines only compile -v prints: stages, "Using …" notes, library resolution, commands. */
    static boolean compileVerboseOnly(String line) {
        if (line.trim().isEmpty()) {
            return true; // -v separates its sections with blank lines
        }
        for (Object[] st : STAGES) {
            if (line.startsWith((String) st[0])) {
                return true;
            }
        }
        return line.startsWith("FQBN:") || line.startsWith("Using board ") || line.startsWith("Using core ")
                || line.startsWith("Using library ") || line.startsWith("Using cached") || line.startsWith("Using previously compiled file")
                || line.startsWith("Compiling library ") || line.startsWith("Alternatives for ") || line.startsWith("ResolveLibrary(")
                || line.trim().startsWith("-> candidates:") || line.startsWith("Build options changed")
                || line.startsWith("Skipping dependencies detection") || isCommand(line);
    }

    /** A tool's progress line (shown as the bar instead, unless verbose). */
    static boolean uploadProgressLine(String line) {
        return AVRDUDE.matcher(line).find() || line.startsWith("Writing at 0x")
                || line.startsWith("[") && PERCENT.matcher(line).find();
    }

    /** avrdude only draws its bar with -v (arduino-cli passes -q -q otherwise). */
    static boolean needsVerboseForProgress(String fqbn) {
        String[] p = fqbn.split(":");
        return p.length > 1 && (p[1].equals("avr") || p[1].equals("megaavr"));
    }

    /**
     * With upload -v added only for the progress bar, what still shows:
     * errors, warnings, and the written / verified byte counts.
     */
    static boolean forcedVerboseWorthShowing(String line) {
        ToolsPanel.Kind k = ToolsPanel.classify(line);
        String l = line.toLowerCase();
        return k == ToolsPanel.Kind.ERROR || k == ToolsPanel.Kind.WARNING
                || l.contains("bytes of flash written") || l.contains("bytes of flash verified");
    }
}
