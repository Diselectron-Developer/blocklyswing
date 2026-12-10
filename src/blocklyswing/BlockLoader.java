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
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads every *.json file in the blocks folder into category → definitions.
 * Problems are collected in {@link #getWarnings()} so the UI can show them
 * instead of failing silently on the console.
 */
public class BlockLoader {

    private static final List<String> warnings = new ArrayList<>();

    public static List<String> getWarnings() {
        return warnings;
    }

    /**
     * Find the blocks folder: working dir first (NetBeans "Run"), then next to
     * the jar, then the jar's parent (dist/../blocks).
     */
    public static File locateBlocksDir(String name) {
        List<File> candidates = new ArrayList<>();
        candidates.add(new File(name));
        try {
            File code = new File(BlockLoader.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            File dir = code.isFile() ? code.getParentFile() : code;
            for (int up = 0; up < 3 && dir != null; up++) {
                candidates.add(new File(dir, name));
                dir = dir.getParentFile();
            }
        } catch (URISyntaxException | SecurityException | NullPointerException ignored) {
        }
        for (File f : candidates) {
            if (f.isDirectory()) {
                return f;
            }
        }
        return candidates.get(0);
    }

    public static Map<String, List<BlockDefinition>> loadAll(String blocksDir) {
        return loadAll(new File(blocksDir));
    }

    public static Map<String, List<BlockDefinition>> loadAll(File dir) {
        warnings.clear();
        Map<String, List<BlockDefinition>> result = new LinkedHashMap<>();
        if (!dir.isDirectory()) {
            warnings.add("Blocks folder not found: " + dir.getAbsolutePath());
            return result;
        }
        File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith(".json"));
        if (files == null) {
            return result;
        }
        Arrays.sort(files, Comparator.comparing(File::getName));
        Map<String, String> seenTypes = new LinkedHashMap<>();
        for (File f : files) {
            try {
                String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                if (!json.isEmpty() && json.charAt(0) == '﻿') {
                    json = json.substring(1); // strip UTF-8 BOM (Notepad)
                }
                if (BswSeal.check(json) != BswSeal.Status.OK) { // only files BlocklySwing wrote / shipped
                    warnings.add(f.getName() + ": " + Msg.t("seal.blocksFile", "changed outside BlocklySwing, so it isn't loaded"));
                    continue;
                }
                parseFile(f.getName(), json, result, seenTypes);
            } catch (IOException | IllegalArgumentException e) {
                warnings.add(f.getName() + ": " + e.getMessage());
            }
        }
        for (String w : warnings) {
            System.err.println("[BlockLoader] " + w);
        }
        return result;
    }

    private static void parseFile(String fileName, String json,
            Map<String, List<BlockDefinition>> result, Map<String, String> seenTypes) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        if (root == null) {
            throw new IllegalArgumentException("top level must be an object");
        }
        String category = MiniJson.str(root, "category", fileName.replace(".json", ""));
        Color catColor = parseColor(MiniJson.str(root, "color", "#888888"), fileName);

        List<BlockDefinition> defs = result.get(category);
        if (defs == null) {
            defs = new ArrayList<>();
            result.put(category, defs);
        }
        int idx = 0;
        for (Object o : MiniJson.arr(root.get("blocks"))) {
            idx++;
            Map<String, Object> b = MiniJson.obj(o);
            if (b == null) {
                continue;
            }
            try {
                BlockDefinition def = parseBlock(b, category, catColor, fileName);
                String prev = seenTypes.put(def.type, fileName);
                if (prev != null) {
                    warnings.add(fileName + ": block type '" + def.type
                            + "' already defined in " + prev + " (later one wins on load)");
                }
                defs.add(def);
            } catch (IllegalArgumentException e) {
                warnings.add(fileName + " block #" + idx + ": " + e.getMessage());
            }
        }
    }

    /** Parse one block's JSON (as in a blocks file; also used by the Block Editor and for embedded blocks). */
    static BlockDefinition parseBlock(Map<String, Object> b, String category,
            Color catColor, String fileName) {
        String type = MiniJson.str(b, "type", "");
        if (type.isEmpty()) {
            throw new IllegalArgumentException("missing \"type\"");
        }
        String label = MiniJson.str(b, "label", type);
        String code = MiniJson.str(b, "code", "");
        boolean hasChildrenSlot = code.contains("{children}");

        // ── Shape → connection flags ─────────────────────────────────────────
        String shape = MiniJson.str(b, "shape", "");
        boolean hasPrev, hasNext;
        switch (shape) {
            case "hat":        hasPrev = false; hasNext = false; break;
            case "terminal":   hasPrev = true;  hasNext = false; break;
            case "expression": hasPrev = false; hasNext = false; break;
            case "statement":  hasPrev = true;  hasNext = true;  break;
            default:
                // Legacy files without "shape": derive from the old booleans.
                boolean top = MiniJson.bool(b, "hasTopConnector", true);
                boolean kids = MiniJson.bool(b, "canHaveChildren", true);
                shape = !top && !kids ? "expression" : !top ? "hat" : !kids ? "terminal" : "statement";
                hasPrev = top;
                hasNext = kids;
        }

        // ── Rows (multi-slot blocks) ─────────────────────────────────────────
        List<BlockDefinition.Row> rows = new ArrayList<>();
        for (Object ro : MiniJson.arr(b.get("rows"))) {
            Map<String, Object> r = MiniJson.obj(ro);
            if (r != null) {
                String st = MiniJson.str(r, "statement", null);
                rows.add(new BlockDefinition.Row(MiniJson.str(r, "label", ""), st));
                if (st != null && !code.contains("{" + st + "}")) {
                    warnings.add(fileName + ": '" + type + "' slot '" + st + "' is not used in its code");
                }
            }
        }
        String mutator = MiniJson.str(b, "mutator", null);
        if (rows.isEmpty() && "hat".equals(shape) && !hasChildrenSlot && mutator == null) {
            warnings.add(fileName + ": '" + type + "' is a hat block but its code has no {children}");
        }

        String colorHex = MiniJson.str(b, "color", "");
        Color color = colorHex.isEmpty() ? catColor : parseColor(colorHex, fileName);

        List<BlockDefinition.Param> params = new ArrayList<>();
        for (Object po : MiniJson.arr(b.get("params"))) {
            Map<String, Object> p = MiniJson.obj(po);
            if (p == null) {
                continue;
            }
            String name = MiniJson.str(p, "name", "");
            if (name.isEmpty()) {
                throw new IllegalArgumentException("param without \"name\"");
            }
            List<String> options = new ArrayList<>();
            for (Object opt : MiniJson.arr(p.get("options"))) {
                if (opt != null) {
                    options.add(opt instanceof java.math.BigDecimal
                            ? ((java.math.BigDecimal) opt).toPlainString() : opt.toString());
                }
            }
            String ptype = MiniJson.str(p, "type", "expression");
            if ("dropdown".equals(ptype) && options.isEmpty()) {
                throw new IllegalArgumentException("dropdown '" + name + "' has no options");
            }
            params.add(new BlockDefinition.Param(name, ptype, MiniJson.str(p, "default", ""),
                    MiniJson.str(p, "label", name), options, MiniJson.str(p, "check", null),
                    MiniJson.str(p, "pins", null)));
        }

        BlockDefinition def = new BlockDefinition(type, label, category, color, shape, hasPrev, hasNext,
                MiniJson.bool(b, "global", false), MiniJson.bool(b, "loop", false),
                MiniJson.bool(b, "function", false), MiniJson.str(b, "output", null), mutator,
                MiniJson.str(b, "tooltip", null), params, rows, code);
        def.includes = strings(b.get("includes"));
        def.globals = strings(b.get("globals"));
        def.helpers = strings(b.get("helpers"));
        def.libraries = strings(b.get("libraries"));
        if ("branches".equals(mutator)) {
            def.branches = parseBranches(MiniJson.obj(b.get("branches")), type);
        }
        def.source = b; // the JSON it came from: copied exactly by Duplicate / embedding
        def.categoryColor = catColor;
        return def;
    }

    /** "branches": what each extra branch adds (row, params, slot, code) and the optional last one. */
    private static BlockDefinition.Branches parseBranches(Map<String, Object> m, String type) {
        if (m == null) {
            throw new IllegalArgumentException("'" + type + "' has \"mutator\": \"branches\" but no \"branches\"");
        }
        List<BlockDefinition.Param> ps = new ArrayList<>();
        for (Object po : MiniJson.arr(m.get("params"))) {
            Map<String, Object> p = MiniJson.obj(po);
            if (p != null && !MiniJson.str(p, "name", "").isEmpty()) {
                List<String> options = new ArrayList<>();
                for (Object opt : MiniJson.arr(p.get("options"))) {
                    if (opt != null) {
                        options.add(opt.toString());
                    }
                }
                ps.add(new BlockDefinition.Param(MiniJson.str(p, "name", ""), MiniJson.str(p, "type", "expression"),
                        MiniJson.str(p, "default", ""), MiniJson.str(p, "label", MiniJson.str(p, "name", "")), options,
                        MiniJson.str(p, "check", null), MiniJson.str(p, "pins", null)));
            }
        }
        Map<String, Object> last = MiniJson.obj(m.get("last"));
        return new BlockDefinition.Branches(MiniJson.str(m, "label", ""), MiniJson.str(m, "statement", null),
                MiniJson.str(m, "code", ""), ps, MiniJson.integer(m, "start", 0),
                MiniJson.str(m, "add", null),
                last == null ? null : MiniJson.str(last, "label", ""), last == null ? null : MiniJson.str(last, "statement", null),
                last == null ? "" : MiniJson.str(last, "code", ""), last != null && MiniJson.bool(last, "on", false));
    }

    private static List<String> strings(Object o) {
        List<String> l = new ArrayList<>();
        for (Object v : MiniJson.arr(o)) {
            if (v != null) {
                l.add(v.toString());
            }
        }
        return l;
    }

    private static Color parseColor(String hex, String fileName) {
        try {
            return Color.decode(hex.trim());
        } catch (NumberFormatException e) {
            warnings.add(fileName + ": bad colour '" + hex + "'");
            return Color.GRAY;
        }
    }

    /** Flatten categories into a type → definition lookup. */
    public static Map<String, BlockDefinition> byType(Map<String, List<BlockDefinition>> cats) {
        Map<String, BlockDefinition> m = new LinkedHashMap<>();
        for (List<BlockDefinition> l : cats.values()) {
            for (BlockDefinition d : l) {
                m.put(d.type, d);
            }
        }
        return m;
    }
}
