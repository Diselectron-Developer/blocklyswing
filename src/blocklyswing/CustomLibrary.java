/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The user's own blocks and categories (made in the Block Editor), kept in
 * data/blocks/library.json, signed like .bsw files: a library changed
 * outside BlocklySwing is not loaded. The same JSON shape is embedded in
 * .bsw files that use custom blocks.
 *
 * <pre>
 * { "categories": [ {"name": "My blocks", "color": "#7E57C2"} ],
 *   "blocks": [ { "type": "my_led", "category": "My blocks", "label": …, "code": … } ] }
 * </pre>
 */
final class CustomLibrary {

    static final String DEFAULT_CATEGORY = "My blocks";
    static final Color DEFAULT_COLOR = new Color(0x7E57C2);

    /** Category name → colour, in palette order. */
    final LinkedHashMap<String, Color> categories = new LinkedHashMap<>();
    /** Each block's JSON, with its "category". */
    final List<Map<String, Object>> blocks = new ArrayList<>();
    /** Problems while loading (shown once). */
    final List<String> warnings = new ArrayList<>();

    static File defaultFile() {
        return new File(AppData.sub("blocks"), "library.json");
    }

    /** An empty library with the default category. */
    static CustomLibrary empty() {
        CustomLibrary l = new CustomLibrary();
        l.categories.put(DEFAULT_CATEGORY, DEFAULT_COLOR);
        return l;
    }

    /** The library in {@code f}; a missing file is an empty library, a changed one is set aside. */
    static CustomLibrary load(File f) {
        if (!f.isFile()) {
            return empty();
        }
        try {
            String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (BswSeal.check(json) != BswSeal.Status.OK) {
                CustomLibrary l = empty();
                File aside = new File(f.getPath() + ".rejected");
                Files.move(f.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING);
                l.warnings.add(Msg.f("lib.tampered", "Your block library was changed outside BlocklySwing, so it wasn't loaded (kept as {0}).", aside.getName()));
                return l;
            }
            CustomLibrary l = fromJson(MiniJson.obj(MiniJson.parse(json)));
            if (l.categories.isEmpty()) {
                l.categories.put(DEFAULT_CATEGORY, DEFAULT_COLOR);
            }
            return l;
        } catch (IOException | RuntimeException e) {
            CustomLibrary l = empty();
            l.warnings.add(Msg.f("lib.unreadable", "Your block library couldn't be read: {0}", String.valueOf(e.getMessage())));
            return l;
        }
    }

    /** From the {"categories", "blocks"} object (a library file, or what a .bsw carries). */
    static CustomLibrary fromJson(Map<String, Object> m) {
        CustomLibrary l = new CustomLibrary();
        if (m == null) {
            return l;
        }
        for (Object o : MiniJson.arr(m.get("categories"))) {
            Map<String, Object> c = MiniJson.obj(o);
            if (c != null && !MiniJson.str(c, "name", "").trim().isEmpty()) {
                l.categories.put(MiniJson.str(c, "name", "").trim(), color(MiniJson.str(c, "color", ""), DEFAULT_COLOR));
            }
        }
        for (Object o : MiniJson.arr(m.get("blocks"))) {
            Map<String, Object> b = MiniJson.obj(o);
            if (b != null) {
                l.blocks.add(b);
                String cat = MiniJson.str(b, "category", DEFAULT_CATEGORY);
                if (!l.categories.containsKey(cat)) {
                    l.categories.put(cat, DEFAULT_COLOR);
                }
            }
        }
        return l;
    }

    Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> cats = new ArrayList<>();
        for (Map.Entry<String, Color> e : categories.entrySet()) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("name", e.getKey());
            c.put("color", hex(e.getValue()));
            cats.add(c);
        }
        m.put("categories", cats);
        m.put("blocks", new ArrayList<Object>(blocks));
        return m;
    }

    /** Write it, signed (a temporary file first, so a crash can't leave half a library). */
    void save(File f) throws IOException {
        Files.createDirectories(f.getAbsoluteFile().getParentFile().toPath());
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), BswSeal.seal(MiniJson.write(toJson()) + "\n").getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicNotSupported) {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** The blocks as definitions (marked custom), each in its category's colour unless it has its own. */
    List<BlockDefinition> definitions(List<String> problems) {
        List<BlockDefinition> out = new ArrayList<>();
        for (Map<String, Object> b : blocks) {
            String cat = MiniJson.str(b, "category", DEFAULT_CATEGORY);
            try {
                BlockDefinition d = BlockLoader.parseBlock(b, cat, categories.getOrDefault(cat, DEFAULT_COLOR), "library");
                d.custom = true;
                out.add(d);
            } catch (IllegalArgumentException e) {
                problems.add(MiniJson.str(b, "type", "?") + ": " + e.getMessage());
            }
        }
        return out;
    }

    Map<String, Object> block(String type) {
        for (Map<String, Object> b : blocks) {
            if (type.equals(MiniJson.str(b, "type", ""))) {
                return b;
            }
        }
        return null;
    }

    /** Add or replace (by type). */
    void put(Map<String, Object> b) {
        String type = MiniJson.str(b, "type", "");
        for (int i = 0; i < blocks.size(); i++) {
            if (type.equals(MiniJson.str(blocks.get(i), "type", ""))) {
                blocks.set(i, b);
                return;
            }
        }
        blocks.add(b);
    }

    boolean remove(String type) {
        return blocks.removeIf(b -> type.equals(MiniJson.str(b, "type", "")));
    }

    /** Rename a category; its blocks move with it. */
    void renameCategory(String from, String to) {
        LinkedHashMap<String, Color> c = new LinkedHashMap<>();
        for (Map.Entry<String, Color> e : categories.entrySet()) {
            c.put(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
        }
        categories.clear();
        categories.putAll(c);
        for (Map<String, Object> b : blocks) {
            if (from.equals(MiniJson.str(b, "category", DEFAULT_CATEGORY))) {
                b.put("category", to);
            }
        }
    }

    int countIn(String category) {
        int n = 0;
        for (Map<String, Object> b : blocks) {
            n += category.equals(MiniJson.str(b, "category", DEFAULT_CATEGORY)) ? 1 : 0;
        }
        return n;
    }

    static String hex(Color c) {
        return String.format("#%06X", c.getRGB() & 0xFFFFFF);
    }

    static Color color(String hex, Color fallback) {
        try {
            return Color.decode(hex.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /** A deep copy of a block's JSON (so editing never touches the original). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> copy(Map<String, Object> m) {
        return (Map<String, Object>) MiniJson.parse(MiniJson.write(m));
    }
}
