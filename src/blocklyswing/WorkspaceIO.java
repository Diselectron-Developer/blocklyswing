/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Saves / loads workspaces as JSON (.bsw). Also used for undo snapshots, the
 * clipboard and the trash. Stacks are arrays, so long programs stay flat.
 *
 * <pre>
 * { "app":"BlocklySwing", "version":2, "board":"arduino_uno",
 *   "variables": {"count":"int"},
 *   "notes": [ {"x":10,"y":10,"w":200,"h":110,"text":"…"} ],
 *   "stacks":[ { "x":40, "y":40, "blocks":[
 *      { "type":"if", "params":{…}, "mutation":{"elseIf":1,"else":true},
 *        "inputs":{"condition":[ {…} ]},
 *        "slots":{"children":[…], "do1":[…], "else":[…]},
 *        "collapsed":false, "disabled":false, "external":false, "comment":"…" } ] } ] }
 * </pre>
 * Version-1 files (with "body") still load.
 */
public final class WorkspaceIO {

    public static final class Result {
        public final List<Block> roots = new ArrayList<>();
        public final Map<String, String> variables = new LinkedHashMap<>();
        public final List<Workspace.Note> notes = new ArrayList<>();
        public String board;
        /** Full fqbn when saved (for matching boards that only Arduino knows). */
        public String fqbn;
        public final Map<String, String> boardOptions = new LinkedHashMap<>();
        public final List<String> warnings = new ArrayList<>();
    }

    private WorkspaceIO() {
    }

    public static String toJson(List<Block> roots, String board) {
        return toJson(roots, null, null, board);
    }

    public static String toJson(Workspace ws, String board) {
        return toJson(ws.roots, ws.variables, ws.notes, board);
    }

    /** Whole sketch, with the board's fqbn and option choices. */
    public static String toJson(Workspace ws, String board, String fqbn) {
        String j = toJson(ws.roots, ws.variables, ws.notes, board);
        StringBuilder extra = new StringBuilder();
        if (fqbn != null && !fqbn.isEmpty()) {
            extra.append(",\n  \"fqbn\": ").append(MiniJson.quote(fqbn));
        }
        if (!ws.boardOptions.isEmpty()) {
            extra.append(",\n  \"boardOptions\": {");
            boolean f = true;
            for (Map.Entry<String, String> e : ws.boardOptions.entrySet()) {
                extra.append(f ? "" : ", ").append(MiniJson.quote(e.getKey())).append(": ").append(MiniJson.quote(e.getValue()));
                f = false;
            }
            extra.append('}');
        }
        if (extra.length() > 0) {
            String key = "\"board\": " + MiniJson.quote(board);
            int at = j.indexOf(key) + key.length(); // right after the board's value
            j = j.substring(0, at) + extra + j.substring(at);
        }
        return withCustomBlocks(j, ws);
    }

    /**
     * Copies of the custom blocks this sketch uses (and their categories), so
     * it opens on a computer that doesn't have them. Covered by the signature.
     */
    static String withCustomBlocks(String j, Workspace ws) {
        Map<String, BlockDefinition> used = new java.util.TreeMap<>();
        for (Block b : ws.allBlocks()) {
            if (b.definition.custom && b.definition.source != null) {
                used.put(b.definition.type, b.definition);
            }
        }
        if (used.isEmpty()) {
            return j;
        }
        CustomLibrary lib = new CustomLibrary();
        for (BlockDefinition d : used.values()) {
            lib.categories.putIfAbsent(d.category, d.categoryColor != null ? d.categoryColor : d.color);
            Map<String, Object> copy = CustomLibrary.copy(d.source);
            copy.put("category", d.category);
            lib.blocks.add(copy);
        }
        int end = j.lastIndexOf('}');
        return j.substring(0, end).replaceAll("\\s+$", "") + ",\n  \"customBlocks\": "
                + MiniJson.write(lib.toJson()).replace("\n", "\n  ") + "\n}\n";
    }

    /** The custom blocks a sketch carries (empty if none). */
    static CustomLibrary embeddedBlocks(String json) {
        try {
            Map<String, Object> m = MiniJson.obj(MiniJson.parse(json));
            return CustomLibrary.fromJson(m == null ? null : MiniJson.obj(m.get("customBlocks")));
        } catch (RuntimeException e) {
            return new CustomLibrary();
        }
    }

    public static String toJson(List<Block> roots, Map<String, String> vars, List<Workspace.Note> notes,
            String board) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"app\": \"BlocklySwing\",\n  \"version\": 2,\n  \"board\": ")
                .append(MiniJson.quote(board));
        if (vars != null && !vars.isEmpty()) {
            sb.append(",\n  \"variables\": {");
            boolean f = true;
            for (Map.Entry<String, String> e : vars.entrySet()) {
                sb.append(f ? "" : ", ").append(MiniJson.quote(e.getKey())).append(": ")
                        .append(MiniJson.quote(e.getValue()));
                f = false;
            }
            sb.append('}');
        }
        if (notes != null && !notes.isEmpty()) {
            sb.append(",\n  \"notes\": [");
            for (int i = 0; i < notes.size(); i++) {
                Workspace.Note n = notes.get(i);
                sb.append(i == 0 ? "\n" : ",\n").append("    {\"x\": ").append(n.x).append(", \"y\": ").append(n.y)
                        .append(", \"w\": ").append(n.w).append(", \"h\": ").append(n.h)
                        .append(", \"text\": ").append(MiniJson.quote(n.text)).append('}');
            }
            sb.append("\n  ]");
        }
        sb.append(",\n  \"stacks\": [");
        for (int i = 0; i < roots.size(); i++) {
            Block r = roots.get(i);
            sb.append(i == 0 ? "\n" : ",\n");
            sb.append("    { \"x\": ").append(r.x).append(", \"y\": ").append(r.y).append(", \"blocks\": ");
            writeStack(sb, r, "      ");
            sb.append(" }");
        }
        sb.append("\n  ]\n}\n");
        return sb.toString();
    }

    private static void writeStack(StringBuilder sb, Block first, String ind) {
        sb.append('[');
        boolean firstItem = true;
        for (Block b = first; b != null; b = b.next) {
            sb.append(firstItem ? "\n" : ",\n").append(ind).append("{ \"type\": ")
                    .append(MiniJson.quote(b.definition.type)).append(", \"params\": {");
            boolean fp = true;
            for (Map.Entry<String, String> e : b.paramValues.entrySet()) {
                sb.append(fp ? "" : ", ").append(MiniJson.quote(e.getKey())).append(": ")
                        .append(MiniJson.quote(e.getValue()));
                fp = false;
            }
            sb.append('}');
            if ("if".equals(b.definition.mutator)) {
                sb.append(", \"mutation\": {\"elseIf\": ").append(b.elseIfCount)
                        .append(", \"else\": ").append(b.hasElse).append('}');
            } else if ("switch".equals(b.definition.mutator)) {
                sb.append(", \"mutation\": {\"cases\": ").append(b.caseCount)
                        .append(", \"default\": ").append(b.hasDefault).append('}');
            } else if (b.definition.branches != null) {
                sb.append(", \"mutation\": {\"branches\": ").append(b.elseIfCount)
                        .append(", \"last\": ").append(b.hasElse).append('}');
            }
            if (b.collapsed) sb.append(", \"collapsed\": true");
            if (b.disabled) sb.append(", \"disabled\": true");
            if (b.externalInputs) sb.append(", \"external\": true");
            if (b.comment != null && !b.comment.isEmpty()) {
                sb.append(", \"comment\": ").append(MiniJson.quote(b.comment));
                if (b.commentOpen) sb.append(", \"commentOpen\": true");
            }
            if (!b.inputs.isEmpty()) {
                sb.append(", \"inputs\": {");
                boolean fi = true;
                for (Map.Entry<String, Block> e : b.inputs.entrySet()) {
                    sb.append(fi ? "" : ", ").append(MiniJson.quote(e.getKey())).append(": ");
                    writeStack(sb, e.getValue(), ind + "  ");
                    fi = false;
                }
                sb.append('}');
            }
            if (!b.stmts.isEmpty()) {
                sb.append(", \"slots\": {");
                boolean fs = true;
                for (Map.Entry<String, Block> e : b.stmts.entrySet()) {
                    sb.append(fs ? "" : ", ").append(MiniJson.quote(e.getKey())).append(": ");
                    writeStack(sb, e.getValue(), ind + "  ");
                    fs = false;
                }
                sb.append('}');
            }
            sb.append(" }");
            firstItem = false;
        }
        sb.append(']');
    }

    public static Result fromJson(String json, Map<String, BlockDefinition> defs) {
        Result res = new Result();
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        if (root == null) {
            throw new IllegalArgumentException("Not a BlocklySwing workspace");
        }
        res.board = MiniJson.str(root, "board", null);
        res.fqbn = MiniJson.str(root, "fqbn", null);
        Map<String, Object> bo = MiniJson.obj(root.get("boardOptions"));
        if (bo != null) {
            for (String k : bo.keySet()) {
                res.boardOptions.put(k, MiniJson.str(bo, k, ""));
            }
        }
        Map<String, Object> vars = MiniJson.obj(root.get("variables"));
        if (vars != null) {
            for (String k : vars.keySet()) {
                res.variables.put(k, MiniJson.str(vars, k, "int"));
            }
        }
        for (Object no : MiniJson.arr(root.get("notes"))) {
            Map<String, Object> n = MiniJson.obj(no);
            if (n != null) {
                Workspace.Note note = new Workspace.Note(MiniJson.integer(n, "x", 40),
                        MiniJson.integer(n, "y", 40), MiniJson.str(n, "text", ""));
                note.w = MiniJson.integer(n, "w", 200);
                note.h = MiniJson.integer(n, "h", 110);
                res.notes.add(note);
            }
        }
        for (Object so : MiniJson.arr(root.get("stacks"))) {
            Map<String, Object> s = MiniJson.obj(so);
            if (s == null) {
                continue;
            }
            Block top = readStack(MiniJson.arr(s.get("blocks")), defs, res.warnings);
            if (top != null) {
                top.x = MiniJson.integer(s, "x", 40);
                top.y = MiniJson.integer(s, "y", 40);
                top.layout();
                res.roots.add(top);
            }
        }
        return res;
    }

    static Block readStack(List<Object> items, Map<String, BlockDefinition> defs, List<String> warnings) {
        Block first = null, prev = null;
        for (Object o : items) {
            Map<String, Object> m = MiniJson.obj(o);
            if (m == null) {
                continue;
            }
            String type = MiniJson.str(m, "type", "");
            BlockDefinition def = defs.get(type);
            if (def == null) {
                warnings.add("Unknown block type '" + type + "' skipped");
                continue;
            }
            Block b = new Block(def, 0, 0);
            Map<String, Object> mut = MiniJson.obj(m.get("mutation"));
            if (mut != null) {
                b.elseIfCount = Math.max(0, MiniJson.integer(mut, "elseIf", 0));
                b.hasElse = MiniJson.bool(mut, "else", false);
                b.caseCount = Math.max(0, MiniJson.integer(mut, "cases", b.caseCount));
                b.hasDefault = MiniJson.bool(mut, "default", b.hasDefault);
                if (def.branches != null) {
                    b.elseIfCount = Math.max(0, MiniJson.integer(mut, "branches", b.elseIfCount));
                    b.hasElse = MiniJson.bool(mut, "last", b.hasElse);
                }
                b.rebuildParams();
            }
            Map<String, Object> params = MiniJson.obj(m.get("params"));
            if (params != null) {
                for (String k : new ArrayList<>(b.paramValues.keySet())) {
                    if (params.containsKey(k)) {
                        b.paramValues.put(k, MiniJson.str(params, k, ""));
                    }
                }
            }
            b.collapsed = MiniJson.bool(m, "collapsed", false);
            b.disabled = MiniJson.bool(m, "disabled", false);
            b.externalInputs = MiniJson.bool(m, "external", false);
            b.comment = MiniJson.str(m, "comment", null);
            b.commentOpen = MiniJson.bool(m, "commentOpen", false);

            Map<String, Object> ins = MiniJson.obj(m.get("inputs"));
            if (ins != null) {
                for (Map.Entry<String, Object> e : ins.entrySet()) {
                    BlockDefinition.Param p = b.param(e.getKey());
                    Block in = readStack(MiniJson.arr(e.getValue()), defs, warnings);
                    if (p != null && Block.isSocketParam(p) && in != null && in.isExpression()) {
                        b.plug(e.getKey(), in);
                    } else if (in != null) {
                        warnings.add("Input '" + e.getKey() + "' of '" + type + "' skipped");
                    }
                }
            }
            List<String> slots = b.statementNames();
            Map<String, Object> sl = MiniJson.obj(m.get("slots"));
            if (sl != null) {
                for (Map.Entry<String, Object> e : sl.entrySet()) {
                    Block s = readStack(MiniJson.arr(e.getValue()), defs, warnings);
                    if (s != null && slots.contains(e.getKey())) {
                        b.putStmt(e.getKey(), s);
                    } else if (s != null) {
                        warnings.add("Slot '" + e.getKey() + "' of '" + type + "' skipped");
                    }
                }
            } else if (m.containsKey("body") && !slots.isEmpty()) { // version 1
                Block s = readStack(MiniJson.arr(m.get("body")), defs, warnings);
                if (s != null) {
                    b.putStmt(slots.get(0), s);
                }
            }

            if (first == null) {
                first = b;
            } else if (prev.hasNext() && b.hasPrev()) {
                prev.setNext(b);
            } else {
                warnings.add("'" + type + "' could not be connected and was skipped");
                continue;
            }
            prev = b;
        }
        return first;
    }
}
