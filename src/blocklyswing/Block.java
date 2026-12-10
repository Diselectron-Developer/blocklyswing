/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Color;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;

/**
 * A live block instance.
 *
 * Connections (Blockly model):
 *   next        — statement directly below (same nesting level)
 *   stmts       — first block in each statement slot, by slot name
 *   inputs      — expression blocks plugged into value sockets, by param name
 *   parent      — the block this one hangs from
 *   parentInput — set when plugged into a value socket
 *   parentStmt  — set when first block of a statement slot
 *
 * Layout: a block is a list of rows. Each row is a line of "parts" (text,
 * fields, sockets, icons) optionally followed by a statement slot.
 */
public class Block {

    // ── Geometry (canvas units) ──────────────────────────────────────────────
    public static final int STATEMENT_H = 40;
    public static final int EXPRESSION_H = 30;
    public static final int C_ARM = 16;
    public static final int C_BOTTOM = 18;
    public static final int MIN_INNER_H = 24;
    public static final int MIN_W = 70;
    public static final int MIN_C_W = 140;
    public static final int PAD_L = 10, PAD_R = 10, GAP = 5;
    public static final int FIELD_H = 22;
    public static final int SOCKET_H = 24;
    public static final int ICON = 16;
    public static final int MAX_FIELD_CHARS = 28;

    public static final Font LABEL_FONT = new Font("SansSerif", Font.BOLD, 13);
    public static final Font FIELD_FONT = new Font("SansSerif", Font.PLAIN, 12);
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    // Code-range markers (stripped by CodeGenerator)
    static final char M_BEGIN = '\u0001', M_SEP = '\u0002', M_END = '\u0003';

    private static final AtomicInteger IDS = new AtomicInteger(1);

    /** One piece of a row. Offsets are relative to the block. */
    public static final class Part {
        public static final int TEXT = 0, FIELD = 1, SOCKET = 2, ICON = 3;
        public final int kind;
        public final String text;                  // TEXT; icon name for ICON
        public final BlockDefinition.Param param;  // FIELD / SOCKET
        public int dx, dy, w, h;

        Part(int kind, String text, BlockDefinition.Param param) {
            this.kind = kind;
            this.text = text;
            this.param = param;
        }
    }

    /** Laid-out row: header band at y..y+h, then a statement slot (if any). */
    public static final class RowLayout {
        public final String statement;
        public int y, h, slotY, slotH;

        RowLayout(String statement) {
            this.statement = statement;
        }
    }

    public final int id = IDS.getAndIncrement();
    /** Short per-sketch number used for generated names like _t1 (set by CodeGenerator). */
    public int codeId;
    public final BlockDefinition definition;
    public int x, y;
    public int width = 120;
    public int height;            // first row height
    private int totalH;

    public final Map<String, String> paramValues = new LinkedHashMap<>();
    public final Map<String, Block> inputs = new LinkedHashMap<>();
    public final Map<String, Block> stmts = new LinkedHashMap<>();
    public final List<Part> parts = new ArrayList<>();

    /** Width of the ▾ that opens the variable list on a typed-in expression. */
    static final int ARROW_W = 12;

    /** Expression sockets (typed text, nothing plugged in) get a ▾ with the variables. */
    static boolean hasVarArrow(BlockDefinition.Param p) {
        return p != null && "expression".equals(p.type);
    }
    public final List<RowLayout> rowLayouts = new ArrayList<>();
    public final List<String> warnings = new ArrayList<>();
    /** Names this block uses that nobody declared (filled by Workspace.validate): they stop compiling. */
    public final java.util.Set<String> undeclared = new java.util.LinkedHashSet<>();
    /** Other problems that stop compiling (filled by Workspace.validate), e.g. a missing init block. */
    public final List<String> blockers = new ArrayList<>();
    /** Objects this block uses that no block creates, with the block that would: for the quick fix. */
    public final java.util.Map<String, BlockDefinition> needsInit = new java.util.LinkedHashMap<>();

    public Block next;
    public Block parent;
    public String parentInput;
    public String parentStmt;

    // Mutation (if / switch)
    public int elseIfCount = 0;
    public boolean hasElse = false;
    public int caseCount = 1;
    public boolean hasDefault = true;

    public boolean collapsed, disabled, externalInputs;
    public String comment;
    public boolean commentOpen;

    private List<BlockDefinition.Param> params;

    public Block(BlockDefinition def, int x, int y) {
        this.definition = def;
        this.x = x;
        this.y = y;
        if (def.branches != null) { // a custom growing block starts with its own number of branches
            elseIfCount = def.branches.start;
            hasElse = def.branches.lastOn;
        }
        rebuildParams();
        measureOnly();
    }

    // ── Shape classification ─────────────────────────────────────────────────
    public boolean isContainer()  { return definition.container; }
    public boolean isExpression() { return definition.isExpression(); }
    public boolean hasPrev()      { return definition.hasPrev; }
    public boolean hasNext()      { return definition.hasNext; }
    public Color getColor()       { return definition.color; }

    public static boolean isSocketParam(BlockDefinition.Param p) {
        return "expression".equals(p.type);
    }

    // ── Params & rows (mutation-aware) ───────────────────────────────────────
    public List<BlockDefinition.Param> params() {
        return params;
    }

    public BlockDefinition.Param param(String name) {
        for (BlockDefinition.Param p : params) {
            if (p.name.equals(name)) {
                return p;
            }
        }
        return null;
    }

    /** Recompute the param list after a mutation change. */
    public void rebuildParams() {
        List<BlockDefinition.Param> l = new ArrayList<>(definition.params);
        if ("if".equals(definition.mutator)) {
            for (int i = 1; i <= elseIfCount; i++) {
                l.add(new BlockDefinition.Param("condition" + i, "expression", "false",
                        "else if " + i, null, "Boolean"));
            }
        } else if ("switch".equals(definition.mutator)) {
            for (int i = 1; i <= caseCount; i++) {
                l.add(new BlockDefinition.Param("case" + i, "constant", String.valueOf(i),
                        "case " + i, null, null));
            }
        } else if (definition.branches != null) {
            for (int i = 1; i <= elseIfCount; i++) {
                for (BlockDefinition.Param p : definition.branches.params) {
                    l.add(new BlockDefinition.Param(p.name + i, p.type, p.defaultVal, p.label + " " + i,
                            p.options, p.check, p.pinKind));
                }
            }
        }
        params = l;
        for (BlockDefinition.Param p : l) {
            if (!paramValues.containsKey(p.name)) {
                paramValues.put(p.name, p.defaultVal);
            }
        }
        paramValues.keySet().retainAll(names(l));
    }

    private static List<String> names(List<BlockDefinition.Param> l) {
        List<String> n = new ArrayList<>();
        for (BlockDefinition.Param p : l) {
            n.add(p.name);
        }
        return n;
    }

    public List<BlockDefinition.Row> rows() {
        if ("if".equals(definition.mutator)) {
            List<BlockDefinition.Row> r = new ArrayList<>();
            r.add(new BlockDefinition.Row(definition.label, "children"));
            for (int i = 1; i <= elseIfCount; i++) {
                r.add(new BlockDefinition.Row("else if {condition" + i + "}", "do" + i));
            }
            if (hasElse) {
                r.add(new BlockDefinition.Row("else", "else"));
            }
            return r;
        }
        if (definition.branches != null) {
            BlockDefinition.Branches br = definition.branches;
            List<BlockDefinition.Row> r = new ArrayList<>(definition.rows);
            for (int i = 1; i <= elseIfCount; i++) {
                r.add(new BlockDefinition.Row(BlockDefinition.Branches.number(br.label, i),
                        br.statement == null ? null : br.statement + i));
            }
            if (hasElse && br.lastLabel != null) {
                r.add(new BlockDefinition.Row(br.lastLabel, br.lastStatement));
            }
            return r;
        }
        if ("switch".equals(definition.mutator)) {
            List<BlockDefinition.Row> r = new ArrayList<>();
            r.add(new BlockDefinition.Row(definition.label, null));
            for (int i = 1; i <= caseCount; i++) {
                r.add(new BlockDefinition.Row("case {case" + i + "}", "case" + i));
            }
            if (hasDefault) {
                r.add(new BlockDefinition.Row("default", "default"));
            }
            return r;
        }
        return definition.rows;
    }

    public List<String> statementNames() {
        List<String> l = new ArrayList<>();
        for (BlockDefinition.Row r : rows()) {
            if (r.statement != null) {
                l.add(r.statement);
            }
        }
        return l;
    }

    // ── Mutations — each returns blocks that were bumped out ─────────────────
    public void addElseIf() {
        elseIfCount++;
        rebuildParams();
    }

    public List<Block> removeElseIf() {
        if (elseIfCount == 0) {
            return Collections.emptyList();
        }
        List<Block> out = takeSlot("do" + elseIfCount);
        out.addAll(takeInput("condition" + elseIfCount));
        elseIfCount--;
        rebuildParams();
        return out;
    }

    public List<Block> setElse(boolean on) {
        hasElse = on;
        return on ? new ArrayList<Block>() : takeSlot("else");
    }

    public void addCase() {
        caseCount++;
        rebuildParams();
    }

    public List<Block> removeCase() {
        if (caseCount == 0) {
            return Collections.emptyList();
        }
        List<Block> out = takeSlot("case" + caseCount);
        caseCount--;
        rebuildParams();
        return out;
    }

    /** Custom growing block: one more branch (like else-if). */
    public void addBranch() {
        elseIfCount++;
        rebuildParams();
    }

    public List<Block> removeBranch() {
        if (elseIfCount == 0 || definition.branches == null) {
            return Collections.emptyList();
        }
        List<Block> out = new ArrayList<>();
        if (definition.branches.statement != null) {
            out.addAll(takeSlot(definition.branches.statement + elseIfCount));
        }
        for (BlockDefinition.Param p : definition.branches.params) {
            out.addAll(takeInput(p.name + elseIfCount));
        }
        elseIfCount--;
        rebuildParams();
        return out;
    }

    /** Custom growing block: its optional last branch (like else / default) on or off. */
    public List<Block> setLast(boolean on) {
        hasElse = on;
        String slot = definition.branches == null ? null : definition.branches.lastStatement;
        return on || slot == null ? new ArrayList<Block>() : takeSlot(slot);
    }

    public List<Block> setDefault(boolean on) {
        hasDefault = on;
        return on ? new ArrayList<Block>() : takeSlot("default");
    }

    private List<Block> takeSlot(String name) {
        List<Block> out = new ArrayList<>();
        Block b = stmts.remove(name);
        if (b != null) {
            b.parent = null;
            b.parentStmt = null;
            out.add(b);
        }
        return out;
    }

    private List<Block> takeInput(String name) {
        List<Block> out = new ArrayList<>();
        Block b = inputs.remove(name);
        if (b != null) {
            b.parent = null;
            b.parentInput = null;
            out.add(b);
        }
        return out;
    }

    // ── Header template ──────────────────────────────────────────────────────
    /** A template naming every param; params missing from a label are added. */
    public String headerTemplate(String label, boolean firstRow) {
        if (!firstRow) {
            return label;
        }
        List<String> missing = new ArrayList<>();
        for (BlockDefinition.Param p : definition.params) {
            boolean used = false;
            for (BlockDefinition.Row r : rows()) {
                if (r.template.contains("{" + p.name + "}")) {
                    used = true;
                }
            }
            if (!used) {
                missing.add("{" + p.name + "}");
            }
        }
        if (missing.isEmpty()) {
            return label;
        }
        if (missing.size() == definition.params.size() && label.endsWith("()")) {
            return label.substring(0, label.length() - 1) + String.join(", ", missing) + ")";
        }
        return label + " " + String.join(" ", missing);
    }

    /** Old single-row helper (toolbox tooltips etc.). */
    public static String headerTemplate(BlockDefinition def) {
        return new Block(def, 0, 0).headerTemplate(def.rows.get(0).template, true);
    }

    // ── Layout ───────────────────────────────────────────────────────────────
    public int totalHeight() { return totalH; }

    /** Height of the first statement slot (kept for older callers). */
    public int innerHeight() {
        for (RowLayout r : rowLayouts) {
            if (r.statement != null) {
                return r.slotH;
            }
        }
        return 0;
    }

    public int stackHeight() {
        int h = 0;
        for (Block b = this; b != null; b = b.next) {
            h += b.totalH;
        }
        return h;
    }

    public static int textWidth(String s, Font f) {
        return (int) Math.ceil(Theme.fontFor(f, s).getStringBounds(s, FRC).getWidth());
    }

    public static String shorten(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > MAX_FIELD_CHARS ? s.substring(0, MAX_FIELD_CHARS - 1) + "…" : s;
    }

    private void measureOnly() {
        layoutSelf(false);
    }

    /**
     * Recompute sizes and positions for this block, its inputs, its slots and
     * its next chain. Call on a stack's top block after any change.
     */
    public void layout() {
        for (Block b = this; b != null; b = b.next) {
            b.layoutSelf(true);
            if (b.next != null) {
                b.next.x = b.x;
                b.next.y = b.y + b.totalH;
            }
        }
    }

    private void layoutSelf(boolean children) {
        parts.clear();
        rowLayouts.clear();

        if (collapsed) {
            String s = getDisplayLabel();
            if (s.length() > 40) {
                s = s.substring(0, 39) + "…";
            }
            Part t = new Part(Part.TEXT, s, null);
            t.w = textWidth(s, LABEL_FONT);
            int h = isExpression() ? EXPRESSION_H : STATEMENT_H;
            t.dx = PAD_L;
            t.dy = 0;
            t.h = h;
            parts.add(t);
            addIcons(PAD_L + t.w + GAP, 0, h);
            int iconsW = 0;
            for (Part p : parts) {
                if (p.kind == Part.ICON) {
                    iconsW += p.w + GAP;
                }
            }
            height = h;
            width = PAD_L + t.w + GAP + iconsW + PAD_R + 10; // + jagged edge
            RowLayout rl = new RowLayout(null);
            rl.h = h;
            rowLayouts.add(rl);
            totalH = h;
            return;
        }

        List<BlockDefinition.Row> rows = rows();
        int cy = 0, maxW = 0;
        for (int ri = 0; ri < rows.size(); ri++) {
            BlockDefinition.Row row = rows.get(ri);
            RowLayout rl = new RowLayout(row.statement);
            rl.y = cy;
            int[] wh = layoutRow(headerTemplate(row.template, ri == 0), cy, ri == 0);
            rl.h = wh[1];
            maxW = Math.max(maxW, wh[0]);
            cy += rl.h;
            if (row.statement != null) {
                rl.slotY = cy;
                Block first = stmts.get(row.statement);
                int slot = MIN_INNER_H;
                if (first != null && children) {
                    first.x = x + C_ARM;
                    first.y = y + cy;
                    first.layout();
                    slot = Math.max(MIN_INNER_H, first.stackHeight());
                }
                rl.slotH = slot;
                cy += slot;
            }
            rowLayouts.add(rl);
        }
        height = rowLayouts.get(0).h;
        boolean endsWithSlot = rowLayouts.get(rowLayouts.size() - 1).statement != null;
        if (definition.container && endsWithSlot) {
            cy += C_BOTTOM;
        }
        int minW = definition.container ? MIN_C_W : (isExpression() ? 40 : MIN_W);
        width = Math.max(minW, maxW);
        totalH = cy;

        // place plugged inputs inside their sockets
        for (Part p : parts) {
            if (p.kind == Part.SOCKET) {
                Block c = inputs.get(p.param.name);
                if (c != null) {
                    c.x = x + p.dx + (int) BlockShapes.TW;
                    c.y = y + p.dy;
                    c.layoutSelf(children);
                }
            }
        }
    }

    /** Lay out one header row at vertical offset {@code top}; returns {width, height}. */
    private int[] layoutRow(String tpl, int top, boolean first) {
        // tokens
        List<Part> toks = new ArrayList<>();
        Matcher m = BlockDefinition.PLACEHOLDER.matcher(tpl);
        int last = 0;
        while (m.find()) {
            addText(toks, tpl.substring(last, m.start()));
            BlockDefinition.Param p = param(m.group(1));
            if (p == null) {
                addText(toks, m.group(0));
            } else {
                toks.add(new Part(isSocketParam(p) ? Part.SOCKET : Part.FIELD, null, p));
            }
            last = m.end();
        }
        addText(toks, tpl.substring(last));

        // sizes
        for (Part p : toks) {
            switch (p.kind) {
                case Part.TEXT:
                    p.w = textWidth(p.text, LABEL_FONT);
                    p.h = 16;
                    break;
                case Part.FIELD: {
                    String v = fieldText(p.param);
                    p.w = Math.max(22, textWidth(v.isEmpty() ? " " : v, FIELD_FONT) + 14
                            + (isDropdownLike(p.param) ? 12 : 0));
                    if ("checkbox".equals(p.param.type)) {
                        p.w = 20;
                    } else if ("colour".equals(p.param.type)) {
                        p.w = 34;
                    }
                    p.h = FIELD_H;
                    break;
                }
                default: {
                    Block child = inputs.get(p.param.name);
                    if (child != null) {
                        child.layoutSelf(false);
                        p.w = (int) BlockShapes.TW + child.width;
                        p.h = child.totalH;
                    } else {
                        String v = shorten(paramValues.get(p.param.name));
                        p.w = (int) BlockShapes.TW + Math.max(26, textWidth(v.isEmpty() ? " " : v, FIELD_FONT) + 16)
                                + (hasVarArrow(p.param) ? ARROW_W : 0);
                        p.h = SOCKET_H;
                    }
                }
            }
        }

        // lines (external inputs: one param per line)
        List<List<Part>> lines = new ArrayList<>();
        int paramCount = 0;
        for (Part p : toks) {
            if (p.kind != Part.TEXT) {
                paramCount++;
            }
        }
        if (externalInputs && paramCount > 1) {
            List<Part> cur = new ArrayList<>();
            for (Part p : toks) {
                cur.add(p);
                if (p.kind != Part.TEXT) {
                    lines.add(cur);
                    cur = new ArrayList<>();
                }
            }
            if (!cur.isEmpty()) {
                if (lines.isEmpty()) {
                    lines.add(cur);
                } else {
                    lines.get(lines.size() - 1).addAll(cur);
                }
            }
        } else {
            lines.add(toks);
        }

        int rowW = 0, cy = top;
        boolean single = lines.size() == 1;
        int rowH = 0;
        List<int[]> lineBands = new ArrayList<>();
        for (List<Part> line : lines) {
            int maxH = 0;
            for (Part p : line) {
                maxH = Math.max(maxH, p.h);
            }
            int lh = single
                    ? (isExpression() ? Math.max(EXPRESSION_H, maxH + 8) : Math.max(STATEMENT_H, maxH + 14))
                    : maxH + 8;
            lineBands.add(new int[]{cy, lh});
            cy += lh;
            rowH += lh;
        }
        if (!single) {
            rowH += 6; // breathing room at the bottom of a multi-line row
        }
        for (int li = 0; li < lines.size(); li++) {
            int lt = lineBands.get(li)[0], lh = lineBands.get(li)[1];
            if (!single && li == 0) {
                lt += 3;
            }
            int cx = PAD_L;
            for (Part p : lines.get(li)) {
                p.dx = cx;
                if (p.kind == Part.TEXT) {
                    p.dy = lt;
                    p.h = lh;
                } else {
                    p.dy = lt + (lh - p.h) / 2;
                }
                cx += p.w + GAP;
                parts.add(p);
            }
            rowW = Math.max(rowW, cx - GAP);
        }
        if (first) {
            rowW = addIcons(rowW + GAP, top, single ? rowH : lineBands.get(0)[1]);
        }
        return new int[]{rowW + PAD_R, rowH};
    }

    /** Gear / comment / warning icons at the end of the first row. */
    private int addIcons(int cx, int top, int bandH) {
        List<String> icons = new ArrayList<>();
        if (definition.mutator != null && !collapsed) {
            icons.add("gear");
        }
        if (comment != null && !comment.trim().isEmpty()) {
            icons.add("comment");
        }
        if (!warnings.isEmpty()) {
            icons.add("warning");
        }
        int end = cx - GAP;
        for (String ic : icons) {
            Part p = new Part(Part.ICON, ic, null);
            p.w = ICON;
            p.h = ICON;
            p.dx = cx;
            p.dy = top + (bandH - ICON) / 2;
            parts.add(p);
            cx += ICON + GAP;
            end = cx - GAP;
        }
        return end;
    }

    public static boolean isDropdownLike(BlockDefinition.Param p) {
        return "dropdown".equals(p.type) || "variable".equals(p.type) || "function".equals(p.type);
    }

    private String fieldText(BlockDefinition.Param p) {
        String v = paramValues.get(p.name);
        if ("string".equals(p.type)) {
            return shorten("“" + v + "”");
        }
        return shorten(v);
    }

    private static void addText(List<Part> out, String s) {
        s = s.trim();
        if (!s.isEmpty()) {
            out.add(new Part(Part.TEXT, s, null));
        }
    }

    // ── Tree helpers ─────────────────────────────────────────────────────────
    public Block root() {
        Block b = this;
        while (b.parent != null) {
            b = b.parent;
        }
        return b;
    }

    public Block lastInStack() {
        Block b = this;
        while (b.next != null) {
            b = b.next;
        }
        return b;
    }

    /** Unhook from whatever this block hangs off (keeps its own next chain). */
    public void detach() {
        if (parent == null) {
            return;
        }
        if (parentInput != null) {
            parent.inputs.remove(parentInput);
        } else if (parentStmt != null) {
            parent.stmts.remove(parentStmt);
        } else if (parent.next == this) {
            parent.next = null;
        }
        parent = null;
        parentInput = null;
        parentStmt = null;
    }

    public void plug(String param, Block child) {
        inputs.put(param, child);
        child.parent = this;
        child.parentInput = param;
        child.parentStmt = null;
    }

    public void putStmt(String slot, Block child) {
        if (child == null) {
            stmts.remove(slot);
            return;
        }
        stmts.put(slot, child);
        child.parent = this;
        child.parentStmt = slot;
        child.parentInput = null;
    }

    public void setNext(Block n) {
        next = n;
        if (n != null) {
            n.parent = this;
            n.parentInput = null;
            n.parentStmt = null;
        }
    }

    /** Back-compat accessor: the first statement slot's first block. */
    public Block body() {
        List<String> s = statementNames();
        return s.isEmpty() ? null : stmts.get(s.get(0));
    }

    public boolean containsInSubtree(Block other) {
        for (Block b = this; b != null; b = b.next) {
            if (b == other) {
                return true;
            }
            for (Block in : b.inputs.values()) {
                if (in.containsInSubtree(other)) {
                    return true;
                }
            }
            for (Block s : b.stmts.values()) {
                if (s.containsInSubtree(other)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Every block in this stack, parents before children (model order). */
    public void collect(List<Block> out) {
        for (Block b = this; b != null; b = b.next) {
            out.add(b);
            for (Block in : b.inputs.values()) {
                in.collect(out);
            }
            for (Block s : b.stmts.values()) {
                s.collect(out);
            }
        }
    }

    /** Like collect, but skips what collapsed blocks hide (paint / hit order). */
    public void collectVisible(List<Block> out) {
        for (Block b = this; b != null; b = b.next) {
            out.add(b);
            if (b.collapsed) {
                continue;
            }
            for (Block in : b.inputs.values()) {
                in.collectVisible(out);
            }
            for (String slot : b.statementNames()) {
                Block s = b.stmts.get(slot);
                if (s != null) {
                    s.collectVisible(out);
                }
            }
        }
    }

    public List<Block> allInStack() {
        List<Block> l = new ArrayList<>();
        collect(l);
        return l;
    }

    public List<Block> visibleInStack() {
        List<Block> l = new ArrayList<>();
        collectVisible(l);
        return l;
    }

    /** Is this block (or an ancestor) hidden inside a collapsed block? */
    public boolean isHidden() {
        for (Block b = this; b.parent != null; b = b.parent) {
            if ((b.parentInput != null || b.parentStmt != null) && b.parent.collapsed) {
                return true;
            }
        }
        return false;
    }

    /** Is this block, or any block enclosing it, disabled? */
    public boolean isEffectivelyDisabled() {
        Block b = this;
        while (b != null) {
            if (b.disabled) {
                return true;
            }
            Block h = b; // climb to the head of b's next-chain
            while (h.parent != null && h.parentInput == null && h.parentStmt == null) {
                h = h.parent;
            }
            b = h.parent; // the enclosing block (via a slot or socket), if any
        }
        return false;
    }

    /** Deep copy of this block, its inputs and slots; optionally its next chain. */
    public Block copy(boolean withNext) {
        Block c = new Block(definition, x, y);
        c.elseIfCount = elseIfCount;
        c.hasElse = hasElse;
        c.caseCount = caseCount;
        c.hasDefault = hasDefault;
        c.rebuildParams();
        c.paramValues.putAll(paramValues);
        c.collapsed = collapsed;
        c.disabled = disabled;
        c.externalInputs = externalInputs;
        c.comment = comment;
        c.commentOpen = commentOpen;
        for (Map.Entry<String, Block> e : inputs.entrySet()) {
            c.plug(e.getKey(), e.getValue().copy(false));
        }
        for (Map.Entry<String, Block> e : stmts.entrySet()) {
            c.putStmt(e.getKey(), e.getValue().copy(true));
        }
        if (withNext && next != null) {
            c.setNext(next.copy(true));
        }
        return c;
    }

    /** Part under a canvas point (fields, sockets, icons), or null. */
    public Part partAt(double px, double py) {
        for (Part p : parts) {
            if (p.kind != Part.TEXT && px >= x + p.dx && px <= x + p.dx + p.w
                    && py >= y + p.dy && py <= y + p.dy + p.h) {
                return p;
            }
        }
        return null;
    }

    // ── Labels ───────────────────────────────────────────────────────────────
    /** One-line text form, e.g. "analogWrite(9, analogRead(A0))". */
    public String getDisplayLabel() {
        List<BlockDefinition.Row> rows = rows();
        Matcher m = BlockDefinition.PLACEHOLDER.matcher(headerTemplate(rows.get(0).template, true));
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String k = m.group(1);
            Block in = inputs.get(k);
            String v = in != null ? in.getDisplayLabel() : paramValues.get(k);
            BlockDefinition.Param p = param(k);
            if (v != null && p != null && "string".equals(p.type)) {
                v = "\"" + v + "\"";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(v != null ? v : m.group(0)));
        }
        m.appendTail(sb);
        String s = sb.toString();
        if (definition.container) {
            s += " …";
        }
        return s.length() > 80 ? s.substring(0, 79) + "…" : s;
    }

    // ── Code generation ──────────────────────────────────────────────────────
    public String generateCode() {
        return code(false);
    }

    /**
     * Code for this block alone (inputs and slots included, next excluded).
     * Slot contents are indented two spaces relative to this block.
     * With {@code marks}, the result is wrapped in range markers.
     */
    public String code(boolean marks) {
        if (disabled) {
            return "";
        }
        Map<String, String> vals = new LinkedHashMap<>();
        for (BlockDefinition.Param p : params) {
            String v = paramValues.get(p.name);
            if ("string".equals(p.type)) {
                v = v.replace("\\", "\\\\").replace("\"", "\\\"");
            } else if ("checkbox".equals(p.type)) {
                v = "true".equals(v) ? "true" : "false";
            }
            vals.put(p.name, v);
        }
        for (Map.Entry<String, Block> e : inputs.entrySet()) {
            Block child = e.getValue();
            if (child.disabled) {
                continue; // fall back to the typed value
            }
            String c = child.code(marks);
            String key = e.getKey();
            if (definition.mutator != null || isWholeArgument(definition.codeTemplate, key)) {
                c = stripParensMarked(c);
            }
            vals.put(key, c);
        }
        vals.put("__id", String.valueOf(codeId > 0 ? codeId : id));

        String raw;
        if ("if".equals(definition.mutator)) {
            StringBuilder sb = new StringBuilder();
            sb.append("if (").append(vals.get("condition")).append(") {\n")
                    .append(slotCode("children", marks)).append('}');
            for (int i = 1; i <= elseIfCount; i++) {
                sb.append(" else if (").append(vals.get("condition" + i)).append(") {\n")
                        .append(slotCode("do" + i, marks)).append('}');
            }
            if (hasElse) {
                sb.append(" else {\n").append(slotCode("else", marks)).append('}');
            }
            raw = sb.toString();
        } else if ("switch".equals(definition.mutator)) {
            StringBuilder sb = new StringBuilder();
            sb.append("switch (").append(stripParensMarked(vals.get("value"))).append(") {\n");
            for (int i = 1; i <= caseCount; i++) {
                sb.append("  case ").append(vals.get("case" + i)).append(":\n")
                        .append(chainCode(stmts.get("case" + i), "    ", marks))
                        .append("    break;\n");
            }
            if (hasDefault) {
                sb.append("  default:\n").append(chainCode(stmts.get("default"), "    ", marks))
                        .append("    break;\n");
            }
            raw = sb.append('}').toString();
        } else {
            for (String slot : statementNames()) {
                vals.put(slot, slotCode(slot, marks));
            }
            if (!vals.containsKey("children")) {
                vals.put("children", "");
            }
            if (definition.branches != null) { // {branches}: each branch's code, numbered; {last}: the last one if on
                BlockDefinition.Branches br = definition.branches;
                StringBuilder all = new StringBuilder();
                for (int i = 1; i <= elseIfCount; i++) {
                    all.append(BlockDefinition.fill(BlockDefinition.Branches.number(br.code, i), vals));
                }
                vals.put("branches", all.toString());
                vals.put("last", hasElse && br.lastLabel != null ? BlockDefinition.fill(br.lastCode, vals) : "");
            }
            raw = BlockDefinition.fill(definition.codeTemplate, vals);
        }

        if (comment != null && !comment.trim().isEmpty() && !isExpression()) {
            StringBuilder c = new StringBuilder();
            for (String line : comment.trim().split("\n")) {
                c.append("// ").append(line).append('\n');
            }
            raw = c + raw;
        }
        if (marks) {
            raw = M_BEGIN + String.valueOf(id) + M_SEP + raw + M_END + id + M_SEP;
        }
        return raw;
    }

    /**
     * Is {key} a complete argument in the template — after "(", ",", "=" or
     * "return" and before ")", ";" or ","? Then its outer parentheses are noise:
     * analogWrite(9, (x + 1)) → analogWrite(9, x + 1).
     */
    static boolean isWholeArgument(String template, String key) {
        return java.util.regex.Pattern.compile("(\\(|,|(?<![=!<>])=(?!=)|\\breturn)\\s*\\{" + java.util.regex.Pattern.quote(key)
                + "\\}\\s*(\\)|;|,)").matcher(template).find();
    }

    private String slotCode(String slot, boolean marks) {
        return chainCode(stmts.get(slot), "  ", marks);
    }

    /** Code for a whole stack, every line prefixed with {@code indent}. */
    public static String chainCode(Block first, String indent) {
        return chainCode(first, indent, false);
    }

    public static String chainCode(Block first, String indent, boolean marks) {
        StringBuilder out = new StringBuilder();
        for (Block b = first; b != null; b = b.next) {
            String code = b.code(marks);
            if (code.isEmpty()) {
                continue;
            }
            if (code.endsWith("\n")) {
                code = code.substring(0, code.length() - 1);
            }
            for (String line : code.split("\n", -1)) {
                if (isBlank(line)) {
                    out.append(line.trim().isEmpty() && line.isEmpty() ? "" : markersOnly(line)).append('\n');
                } else {
                    out.append(indent).append(line).append('\n');
                }
            }
        }
        return out.toString();
    }

    private static boolean isBlank(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == M_BEGIN || c == M_END) {
                int k = line.indexOf(M_SEP, i);
                if (k < 0) {
                    return false;
                }
                i = k;
                continue;
            }
            if (!Character.isWhitespace(c)) {
                return false;
            }
        }
        return true;
    }

    private static String markersOnly(String line) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == M_BEGIN || c == M_END) {
                int k = line.indexOf(M_SEP, i);
                sb.append(line, i, k + 1);
                i = k;
            }
        }
        return sb.toString();
    }

    /** Like stripOuterParens, but looks inside this block's own range markers. */
    static String stripParensMarked(String c) {
        if (c == null) {
            return null;
        }
        String pre = "", post = "";
        if (!c.isEmpty() && c.charAt(0) == M_BEGIN) {
            int k = c.indexOf(M_SEP);
            pre = c.substring(0, k + 1);
            c = c.substring(k + 1);
            int e = c.lastIndexOf(M_END);
            if (e >= 0) {
                post = c.substring(e);
                c = c.substring(0, e);
            }
        }
        return pre + stripOuterParens(c) + post;
    }

    /** "(a + (b))" → "a + (b)"; "(a) + (b)" is left alone. */
    static String stripOuterParens(String s) {
        String t = s.trim();
        if (t.length() < 2 || t.charAt(0) != '(' || t.charAt(t.length() - 1) != ')') {
            return s;
        }
        int depth = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0 && i < t.length() - 1) {
                    return s;
                }
            }
        }
        return t.substring(1, t.length() - 1);
    }
}
