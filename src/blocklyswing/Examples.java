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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The examples folder: {@code examples/<NN Category>/<name>.bsw}, next to the
 * jar like {@code blocks/} and {@code boards/}. File → Examples is built from
 * it each time the menu opens, so adding or updating examples means changing
 * this folder only.
 *
 * <p>An example is an ordinary signed .bsw with one more entry:
 * <pre>
 * "example": { "title": {"en": "Blink", "si": "…", "ta": "…"},
 *              "description": {"en": "…", "si": "…", "ta": "…"},
 *              "builtin": true }
 * </pre>
 * The board is the sketch's own. Examples open read-only: Save makes a copy
 * elsewhere. Built-in ones (shipped with BlocklySwing) can't be replaced, not
 * even by Save as Example; ones you add can.
 */
final class Examples {

    private Examples() {
    }

    static final class Example {
        final File file;
        final String folder;   // "01 Basics"
        final Map<String, String> title, description;
        final boolean builtin;
        final String board;

        Example(File file, String folder, Map<String, String> title, Map<String, String> description,
                boolean builtin, String board) {
            this.file = file;
            this.folder = folder;
            this.title = title;
            this.description = description;
            this.builtin = builtin;
            this.board = board;
        }

        /** Title in the UI language (English when there is none). */
        String title() {
            return pick(title, file.getName().replaceAll("\\.bsw$", ""));
        }

        String description() {
            return pick(description, "");
        }

        private static String pick(Map<String, String> m, String fallback) {
            String v = m.get(Msg.language());
            if (v == null || v.trim().isEmpty()) {
                v = m.get("en");
            }
            return v == null || v.trim().isEmpty() ? fallback : v;
        }
    }

    /** The examples folder: beside the blocks folder, else found like it. */
    static File dir(File blocksDir) {
        if (blocksDir != null) {
            File parent = blocksDir.getAbsoluteFile().getParentFile();
            File d = new File(parent == null ? new File(".") : parent, "examples");
            if (d.isDirectory()) {
                return d;
            }
        }
        return BlockLoader.locateBlocksDir("examples");
    }

    /** Is f inside the examples folder? */
    static boolean inside(File f, File dir) {
        try {
            String d = dir.getCanonicalPath() + File.separator;
            return f.getCanonicalPath().startsWith(d);
        } catch (IOException e) {
            return false;
        }
    }

    /** "01 Basics" → "Basics" (the number only sets the order). */
    static String folderName(String folder) {
        String n = folder.replaceFirst("^\\d+[ _.-]*", "");
        return n.isEmpty() ? folder : n;
    }

    /** The folder's name in the UI language, when we have one. */
    static String folderLabel(String folder) {
        String n = folderName(folder);
        return Msg.t("exf." + n.toLowerCase().replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", ""), n);
    }

    /** Folders (sorted), each with its examples (sorted by file name). Broken files go to warnings. */
    static Map<String, List<Example>> load(File dir, List<String> warnings) {
        Map<String, List<Example>> out = new LinkedHashMap<>();
        File[] folders = dir == null ? null : dir.listFiles(File::isDirectory);
        if (folders == null) {
            return out;
        }
        Arrays.sort(folders);
        for (File folder : folders) {
            File[] files = folder.listFiles((d, n) -> n.toLowerCase().endsWith(".bsw"));
            if (files == null || files.length == 0) {
                continue;
            }
            Arrays.sort(files);
            List<Example> list = new ArrayList<>();
            for (File f : files) {
                try {
                    list.add(read(f));
                } catch (IOException | RuntimeException e) {
                    if (warnings != null) {
                        warnings.add(e.getMessage());
                    }
                }
            }
            if (!list.isEmpty()) {
                out.put(folder.getName(), list);
            }
        }
        return out;
    }

    /** Read one example's details; refuses files changed outside BlocklySwing. */
    static Example read(File f) throws IOException {
        String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        if (BswSeal.check(json) != BswSeal.Status.OK) {
            throw new IOException(Msg.f("ex.tampered", "{0} was changed outside BlocklySwing, so it isn't listed.", f.getName()));
        }
        Map<String, Object> j = MiniJson.obj(MiniJson.parse(json));
        Map<String, Object> e = MiniJson.obj(j.get("example"));
        return new Example(f, f.getParentFile().getName(), texts(e.get("title")), texts(e.get("description")),
                MiniJson.bool(e, "builtin", false), MiniJson.str(j, "board", ""));
    }

    private static Map<String, String> texts(Object o) {
        Map<String, String> m = new LinkedHashMap<>();
        if (o instanceof String) {
            m.put("en", (String) o);
        } else if (o != null) {
            for (Map.Entry<String, Object> en : MiniJson.obj(o).entrySet()) {
                if (en.getValue() != null) {
                    m.put(en.getKey(), en.getValue().toString());
                }
            }
        }
        return m;
    }

    /** A saved workspace's JSON with the "example" entry added (not yet signed). */
    static String withInfo(String workspaceJson, Map<String, String> title, Map<String, String> description, boolean builtin) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("title", new LinkedHashMap<String, Object>(title));
        e.put("description", new LinkedHashMap<String, Object>(description));
        if (builtin) {
            e.put("builtin", true);
        }
        String info = MiniJson.write(e).trim().replace("\n", "\n  ");
        int brace = workspaceJson.indexOf('{');
        if (brace < 0) {
            throw new IllegalArgumentException("not a workspace");
        }
        return workspaceJson.substring(0, brace + 1) + "\n  \"example\": " + info + ","
                + workspaceJson.substring(brace + 1).replaceFirst("^\\s*\\n", "\n");
    }

    /** The "example" entry of a workspace JSON, or null. */
    static Map<String, Object> info(String json) {
        try {
            Object e = MiniJson.obj(MiniJson.parse(json)).get("example");
            return e == null ? null : MiniJson.obj(e);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Every example file under dir (for tests). */
    static List<File> allFiles(File dir) {
        List<File> l = new ArrayList<>();
        for (List<Example> exs : load(dir, null).values()) {
            for (Example e : exs) {
                l.add(e.file);
            }
        }
        return l;
    }
}
