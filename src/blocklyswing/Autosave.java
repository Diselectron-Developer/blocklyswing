/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Crash protection: unsaved sketches are written to
 * data/autosave (next to the app) every minute. A clean exit clears the folder; if
 * files are still there at the next start, BlocklySwing offers to recover them.
 */
final class Autosave {

    private Autosave() {
    }

    static File dir() {
        return AppData.autosave();
    }

    static void save(int number, String json, File original) {
        try {
            File d = dir();
            Files.createDirectories(d.toPath());
            Files.write(new File(d, "sketch_" + number + ".bsw").toPath(), BswSeal.seal(json).getBytes(StandardCharsets.UTF_8));
            File path = new File(d, "sketch_" + number + ".path");
            if (original != null) {
                Files.write(path.toPath(), original.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
            } else if (path.exists()) {
                path.delete();
            }
        } catch (IOException ignored) {
            // autosave is best-effort
        }
    }

    static void remove(int number) {
        new File(dir(), "sketch_" + number + ".bsw").delete();
        new File(dir(), "sketch_" + number + ".path").delete();
    }

    static void clear() {
        File[] files = dir().listFiles();
        if (files != null) {
            for (File f : files) {
                f.delete();
            }
        }
    }

    /** Autosaved sketches left behind by a crash. */
    static List<File> pending() {
        File[] files = dir().listFiles((d, n) -> n.endsWith(".bsw"));
        List<File> l = new ArrayList<>();
        if (files != null) {
            l.addAll(Arrays.asList(files));
        }
        return l;
    }

    /** The file the autosaved sketch belonged to, or null if it was never saved. */
    static File originalOf(File autosaved) {
        File p = new File(autosaved.getPath().replaceAll("\\.bsw$", ".path"));
        try {
            return p.isFile() ? new File(new String(Files.readAllBytes(p.toPath()), StandardCharsets.UTF_8).trim()) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
