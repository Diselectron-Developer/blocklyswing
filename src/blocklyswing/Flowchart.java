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
import java.util.List;

/**
 * Builds a flowchart from the block program and lays it out.
 *
 * Shapes: oval = start/end, rectangle = action, diamond = decision,
 * parallelogram = Serial input/output, double-sided box = function call,
 * red pill = break / continue / return.
 *
 * Layout is structured (no general graph layout needed): sequences stack
 * vertically on one centre line; "yes" goes down, "no" goes right; loops
 * route back up on the left; switch fans out into columns.
 * Drawing goes through {@link Pen}, so the same code renders to the screen,
 * PNG and SVG.
 */
public final class Flowchart {

    // ── Geometry ─────────────────────────────────────────────────────────────
    static final int GAP = 24;      // vertical gap / arrow length
    static final int HG = 34;       // horizontal gap between branches
    static final int MARGIN = 22;   // room for loop-back lines
    static final int MAX_CHARS = 38;
    static final Font FONT = new Font("SansSerif", Font.PLAIN, 12);
    static final Font BOLD = FONT.deriveFont(Font.BOLD);
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    public static final int TERMINAL = 0, PROCESS = 1, DECISION = 2, IO = 3, CALL = 4, JUMP = 5, NOTE = 6;

    // ═════════════════════════════════════════════════════════════════════════
    //  DRAWING ABSTRACTION
    // ═════════════════════════════════════════════════════════════════════════

    /** Minimal drawing surface implemented by Java2D and SVG writers. */
    public interface Pen {
        void shape(int kind, double x, double y, double w, double h, Color fill, Color stroke, double strokeW);
        void text(String s, double cx, double cy, Color c, boolean bold);
        /** Polyline through xy pairs; arrowhead at the end if {@code arrow}. */
        void line(double[] xy, Color c, boolean arrow);
        void label(String s, double x, double y, Color c);
        void dot(double x, double y, Color c);
        /** Dashed polyline (or curve for 2 points with {@code arrow}) — used for jumps and notes. */
        void dashed(double[] xy, Color c, boolean arrow);
    }

    static final Color DARK_BG = new Color(0x1e1e2e);

    /** Colours for one rendering (dark UI or light print). */
    public static final class Palette {
        public final Color bg, line, text, label, highlight, noteFill, noteStroke, noteText, jump;
        public final boolean dark;

        Palette(boolean dark) {
            this.dark = dark;
            bg = dark ? DARK_BG : Color.WHITE;
            line = dark ? new Color(0xa6adc8) : new Color(0x444444);
            text = dark ? Color.WHITE : new Color(0x111111);
            label = dark ? new Color(0x7f849c) : new Color(0x666666);
            highlight = dark ? new Color(0xf9e2af) : new Color(0xE69500);
            noteFill = new Color(0xfdf3d8);
            noteStroke = new Color(0xd9b96a);
            noteText = new Color(0x3b3226);
            jump = dark ? new Color(0xf38ba8) : new Color(0xc0392b);
        }

        public static final Palette DARK = new Palette(true);
        public static final Palette LIGHT = new Palette(false);

        Color fill(Color block, int kind) {
            if (kind == JUMP) {
                return dark ? new Color(0x8c3a4f) : new Color(0xf7d4dc);
            }
            if (kind == TERMINAL) {
                return dark ? new Color(0x45475a) : new Color(0xe8e8ee);
            }
            return dark ? Theme.blend(block, DARK_BG, 0.35f) : Theme.blend(block, Color.WHITE, 0.78f);
        }

        Color stroke(Color block, int kind) {
            if (kind == JUMP) {
                return dark ? new Color(0xf38ba8) : new Color(0xc0392b);
            }
            if (kind == TERMINAL) {
                return dark ? new Color(0x9399b2) : new Color(0x666666);
            }
            return dark ? Theme.blend(block, Color.WHITE, 0.2f) : block.darker();
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  NODES
    // ═════════════════════════════════════════════════════════════════════════

    /** Laid-out element. Entry is (x+cx, y), exit is (x+cx, y+h). */
    public abstract static class Node {
        public double x, y, w, h, cx;

        abstract void measure();

        abstract void place(double x, double y);

        abstract void paint(Pen p, Palette pal, int selectedId);

        abstract void collect(List<Shape> out);
    }

    /** A single box. */
    public static final class Shape extends Node {
        public final int kind;
        public final String text, full;
        public final List<String> lines = new ArrayList<>();
        public final int blockId;
        public final Color color;
        /** Width of the box itself; w also includes a comment note. */
        public double boxW;
        public String note;
        public final List<String> noteLines = new ArrayList<>();
        double noteW, noteH;
        /** For break / continue / return: where it jumps. */
        Target target;
        String jump;

        Shape(int kind, String text, int blockId, Color color) {
            this.kind = kind;
            this.full = text;
            this.text = text;
            this.blockId = blockId;
            this.color = color == null ? new Color(0x888888) : color;
            // up to two lines, broken at a space or comma near the middle
            if (text.length() <= MAX_CHARS || kind == DECISION || kind == TERMINAL) {
                lines.add(cut(text, kind == DECISION ? 30 : MAX_CHARS));
            } else {
                int mid = Math.min(text.length() / 2 + 6, MAX_CHARS), br = -1;
                for (int i = mid; i > 8; i--) {
                    char ch = text.charAt(i);
                    if (ch == ' ' || ch == ',') {
                        br = i + 1;
                        break;
                    }
                }
                if (br < 0) {
                    br = mid;
                }
                lines.add(text.substring(0, br).trim());
                lines.add(cut(text.substring(br).trim(), MAX_CHARS));
            }
        }

        private static String cut(String s, int max) {
            return s.length() > max ? s.substring(0, max - 1) + "\u2026" : s;
        }

        void measure() {
            double tw = 0;
            for (String l : lines) {
                tw = Math.max(tw, Theme.fontFor(BOLD, l).getStringBounds(l, FRC).getWidth());
            }
            switch (kind) {
                case DECISION: w = Math.max(110, tw + 64); h = 52; break;
                case TERMINAL: w = Math.max(90, tw + 40); h = 32; break;
                case JUMP:     w = Math.max(70, tw + 30); h = 28; break;
                case IO:       w = Math.max(90, tw + 44); h = 34; break;
                case CALL:     w = Math.max(90, tw + 44); h = 34; break;
                default:       w = Math.max(80, tw + 28); h = 34;
            }
            h += (lines.size() - 1) * 15;
            boxW = w;
            cx = w / 2;
            noteLines.clear();
            if (note != null && !note.trim().isEmpty()) {
                List<String> wrapped = new ArrayList<>();
                for (String para : note.trim().split("\n")) {
                    StringBuilder line = new StringBuilder();
                    for (String word : para.split(" ")) {
                        String t = line.length() == 0 ? word : line + " " + word;
                        if (Theme.fontFor(FONT, t).getStringBounds(t, FRC).getWidth() > 150 && line.length() > 0) {
                            wrapped.add(line.toString());
                            line = new StringBuilder(word);
                        } else {
                            line = new StringBuilder(t);
                        }
                    }
                    wrapped.add(line.toString());
                }
                int max = kind == DECISION ? 1 : 3;
                for (int i = 0; i < Math.min(max, wrapped.size()); i++) {
                    String l = wrapped.get(i);
                    if (i == max - 1 && wrapped.size() > max) {
                        l = l + " \u2026";
                    }
                    noteLines.add(l);
                }
                double nw = 0;
                for (String l : noteLines) {
                    nw = Math.max(nw, Theme.fontFor(FONT, l).getStringBounds(l, FRC).getWidth());
                }
                noteW = nw + 14;
                noteH = noteLines.size() * 14 + 8;
                w = boxW + 14 + noteW;
            }
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
        }

        void paint(Pen p, Palette pal, int sel) {
            boolean hi = blockId == sel && sel >= 0;
            p.shape(kind, x, y, boxW, h, pal.fill(color, kind), hi ? pal.highlight : pal.stroke(color, kind), hi ? 3 : 1.4);
            double ty = y + h / 2 - (lines.size() - 1) * 7.5;
            for (String l : lines) {
                p.text(l, x + boxW / 2, ty, pal.text, kind != JUMP);
                ty += 15;
            }
            if (!noteLines.isEmpty()) {
                double nx = x + boxW + 14;
                double ny = kind == DECISION ? y - noteH + 6 : y + (h - noteH) / 2;
                p.dashed(new double[]{x + (kind == DECISION ? boxW * 0.75 : boxW), kind == DECISION ? y + h / 4 : y + h / 2,
                        nx, ny + noteH / 2}, pal.noteStroke, false);
                p.shape(NOTE, nx, ny, noteW, noteH, pal.noteFill, pal.noteStroke, 1);
                double ly = ny + 15;
                for (String l : noteLines) {
                    p.label(l, nx + 7, ly, pal.noteText);
                    ly += 14;
                }
            }
        }

        void collect(List<Shape> out) {
            out.add(this);
        }
    }

    /** Vertical sequence. */
    static final class Seq extends Node {
        final List<Node> items = new ArrayList<>();

        void measure() {
            double left = 10, right = 10, hh = 0;
            for (Node n : items) {
                n.measure();
                left = Math.max(left, n.cx);
                right = Math.max(right, n.w - n.cx);
                hh += n.h;
            }
            if (!items.isEmpty()) {
                hh += GAP * (items.size() - 1);
            } else {
                hh = 14;
            }
            w = left + right;
            cx = left;
            h = hh;
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
            double cy = y;
            for (Node n : items) {
                n.place(x + cx - n.cx, cy);
                cy += n.h + GAP;
            }
        }

        void paint(Pen p, Palette pal, int sel) {
            Node prev = null;
            for (Node n : items) {
                if (prev != null && !endsWithJump(prev)) {
                    p.line(new double[]{x + cx, prev.y + prev.h, x + cx, n.y}, pal.line, true);
                }
                n.paint(p, pal, sel);
                prev = n;
            }
            if (items.isEmpty()) {
                p.line(new double[]{x + cx, y, x + cx, y + h}, pal.line, false);
            }
        }

        void collect(List<Shape> out) {
            for (Node n : items) {
                n.collect(out);
            }
        }
    }

    /** if / else: yes goes down, no goes right. */
    static final class If extends Node {
        final Shape d;
        final Node yes, no; // no may be null
        double noOff, rightX;

        If(Shape d, Node yes, Node no) {
            this.d = d;
            this.yes = yes;
            this.no = no;
        }

        void measure() {
            d.measure();
            yes.measure();
            double left = Math.max(d.cx, yes.cx);
            double yesRight = Math.max(d.w - d.cx, yes.w - yes.cx);
            double right;
            if (no != null) {
                no.measure();
                noOff = yesRight + HG + no.cx;
                right = noOff + (no.w - no.cx);
            } else {
                noOff = yesRight + HG;
                right = noOff + 8;
            }
            w = left + right;
            cx = left;
            h = d.h + GAP + Math.max(yes.h, no != null ? no.h : 0) + GAP;
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
            d.place(x + cx - d.cx, y);
            yes.place(x + cx - yes.cx, y + d.h + GAP);
            if (no != null) {
                no.place(x + cx + noOff - no.cx, y + d.h + GAP);
            }
            rightX = x + cx + noOff;
        }

        void paint(Pen p, Palette pal, int sel) {
            d.paint(p, pal, sel);
            double c = x + cx, dy = y + d.h / 2, mergeY = y + h - 8;
            p.line(new double[]{c, y + d.h, c, yes.y}, pal.line, true);
            p.label(Msg.t("fc.yes", "yes"), c + 6, y + d.h + 12, pal.label);
            yes.paint(p, pal, sel);
            if (!endsWithJump(yes)) {
                p.line(new double[]{c, yes.y + yes.h, c, y + h}, pal.line, false);
            }
            if (no != null) {
                p.line(new double[]{c + d.boxW / 2, dy, rightX, dy, rightX, no.y}, pal.line, true);
                no.paint(p, pal, sel);
                if (!endsWithJump(no)) {
                    p.line(new double[]{rightX, no.y + no.h, rightX, mergeY, c, mergeY}, pal.line, true);
                }
            } else {
                p.line(new double[]{c + d.boxW / 2, dy, rightX, dy, rightX, mergeY, c, mergeY}, pal.line, true);
            }
            p.label(Msg.t("fc.no", "no"), c + d.boxW / 2 + 6, dy - 6, pal.label);
            p.dot(c, mergeY, pal.line);
        }

        void collect(List<Shape> out) {
            d.collect(out);
            yes.collect(out);
            if (no != null) {
                no.collect(out);
            }
        }
    }

    /** while / for / repeat: test at top, loop back on the left, exit right. */
    static final class Loop extends Node {
        final Shape d;
        final Node body;

        Loop(Shape d, Node body) {
            this.d = d;
            this.body = body;
        }

        void measure() {
            d.measure();
            body.measure();
            double left = Math.max(d.cx, body.cx) + MARGIN;
            double right = Math.max(d.w - d.cx, body.w - body.cx) + MARGIN;
            w = left + right;
            cx = left;
            h = d.h + GAP + body.h + GAP + 14;
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
            d.place(x + cx - d.cx, y);
            body.place(x + cx - body.cx, y + d.h + GAP);
        }

        void paint(Pen p, Palette pal, int sel) {
            d.paint(p, pal, sel);
            double c = x + cx, dy = y + d.h / 2;
            double xl = x + 4, xr = x + w - 4;
            double bottom = body.y + body.h;
            p.line(new double[]{c, y + d.h, c, body.y}, pal.line, true);
            p.label(Msg.t("fc.yes", "yes"), c + 6, y + d.h + 12, pal.label);
            body.paint(p, pal, sel);
            // back to the test
            if (!endsWithJump(body)) {
                p.line(new double[]{c, bottom, c, bottom + 10, xl, bottom + 10, xl, dy, c - d.boxW / 2, dy}, pal.line, true);
            }
            // exit
            p.line(new double[]{c + d.boxW / 2, dy, xr, dy, xr, y + h - 6, c, y + h - 6, c, y + h}, pal.line, false);
            p.label(Msg.t("fc.no", "no"), c + d.boxW / 2 + 6, dy - 6, pal.label);
            p.dot(c, y + h - 6, pal.line);
        }

        void collect(List<Shape> out) {
            d.collect(out);
            body.collect(out);
        }
    }

    /** do … while: body first, test at the bottom, yes loops back up. */
    static final class DoWhile extends Node {
        final Node body;
        final Shape d;

        DoWhile(Node body, Shape d) {
            this.body = body;
            this.d = d;
        }

        void measure() {
            body.measure();
            d.measure();
            double left = Math.max(d.cx, body.cx) + MARGIN;
            double right = Math.max(d.w - d.cx, body.w - body.cx) + 8;
            w = left + right;
            cx = left;
            h = 12 + body.h + GAP + d.h + GAP / 2;
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
            body.place(x + cx - body.cx, y + 12);
            d.place(x + cx - d.cx, body.y + body.h + GAP);
        }

        void paint(Pen p, Palette pal, int sel) {
            double c = x + cx, joinY = y + 5;
            p.line(new double[]{c, y, c, body.y}, pal.line, true);
            body.paint(p, pal, sel);
            if (!endsWithJump(body)) {
                p.line(new double[]{c, body.y + body.h, c, d.y}, pal.line, true);
            }
            d.paint(p, pal, sel);
            double dy = d.y + d.h / 2;
            p.line(new double[]{c - d.boxW / 2, dy, x + 4, dy, x + 4, joinY, c, joinY}, pal.line, true);
            p.label(Msg.t("fc.yes", "yes"), c - d.boxW / 2 - 26, dy - 6, pal.label);
            p.dot(c, joinY, pal.line);
            p.line(new double[]{c, d.y + d.h, c, y + h}, pal.line, false);
            p.label(Msg.t("fc.no", "no"), c + 6, d.y + d.h + 10, pal.label);
        }

        void collect(List<Shape> out) {
            body.collect(out);
            d.collect(out);
        }
    }

    /** switch: one column per case. */
    static final class Switch extends Node {
        final Shape d;
        final List<String> labels;
        final List<Node> branches;
        final List<Double> centers = new ArrayList<>();

        Switch(Shape d, List<String> labels, List<Node> branches) {
            this.d = d;
            this.labels = labels;
            this.branches = branches;
        }

        void measure() {
            d.measure();
            double total = 0, maxH = 0;
            for (Node b : branches) {
                b.measure();
                total += b.w;
                maxH = Math.max(maxH, b.h);
            }
            total += HG * Math.max(0, branches.size() - 1);
            w = Math.max(total, d.w);
            cx = w / 2;
            h = d.h + 16 + GAP + maxH + GAP;
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
            d.place(x + cx - d.cx, y);
            double total = 0;
            for (Node b : branches) {
                total += b.w;
            }
            total += HG * Math.max(0, branches.size() - 1);
            double bx = x + (w - total) / 2;
            centers.clear();
            for (Node b : branches) {
                b.place(bx, y + d.h + 16 + GAP);
                centers.add(bx + b.cx);
                bx += b.w + HG;
            }
        }

        void paint(Pen p, Palette pal, int sel) {
            d.paint(p, pal, sel);
            double c = x + cx, busY = y + d.h + 16, mergeY = y + h - 8;
            if (branches.isEmpty()) {
                p.line(new double[]{c, y + d.h, c, y + h}, pal.line, false);
                return;
            }
            double first = centers.get(0), last = centers.get(centers.size() - 1);
            p.line(new double[]{c, y + d.h, c, busY}, pal.line, false);
            p.line(new double[]{Math.min(first, c), busY, Math.max(last, c), busY}, pal.line, false);
            for (int i = 0; i < branches.size(); i++) {
                Node b = branches.get(i);
                double bc = centers.get(i);
                p.line(new double[]{bc, busY, bc, b.y}, pal.line, true);
                p.label(labels.get(i), bc + 5, busY + 13, pal.label);
                b.paint(p, pal, sel);
                if (!endsWithJump(b)) {
                    p.line(new double[]{bc, b.y + b.h, bc, mergeY}, pal.line, false);
                }
            }
            p.line(new double[]{Math.min(first, c), mergeY, Math.max(last, c), mergeY}, pal.line, false);
            p.line(new double[]{c, mergeY, c, y + h}, pal.line, false);
            p.dot(c, mergeY, pal.line);
        }

        void collect(List<Shape> out) {
            d.collect(out);
            for (Node b : branches) {
                b.collect(out);
            }
        }
    }

    /** loop(): the body runs again and again. */
    static final class Forever extends Node {
        final Node body;

        Forever(Node body) {
            this.body = body;
        }

        void measure() {
            body.measure();
            double left = body.cx + MARGIN, right = body.w - body.cx + 8;
            w = left + right;
            cx = left;
            h = 12 + body.h + GAP;
        }

        void place(double x, double y) {
            this.x = x;
            this.y = y;
            body.place(x + cx - body.cx, y + 12);
        }

        void paint(Pen p, Palette pal, int sel) {
            double c = x + cx, joinY = y + 5;
            p.line(new double[]{c, y, c, body.y}, pal.line, true);
            body.paint(p, pal, sel);
            double b = body.y + body.h;
            if (!endsWithJump(body)) {
                p.line(new double[]{c, b, c, b + 12, x + 4, b + 12, x + 4, joinY, c, joinY}, pal.line, true);
            }
            p.dot(c, joinY, pal.line);
            p.label(Msg.t("fc.again", "repeat forever"), x + 8, b + 24, pal.label);
        }

        void collect(List<Shape> out) {
            body.collect(out);
        }
    }

    /** Where a break / continue / return goes (filled in after the node is built). */
    static final class Target {
        Node node;          // Loop, DoWhile or Switch
        Shape cont;         // for/repeat: continue goes to the step box
        Shape end;          // return: the chart's end terminal
        boolean isSwitch;

        double[] breakPoint() {
            if (node instanceof Loop || node instanceof Switch) {
                return new double[]{node.x + node.cx, node.y + node.h - (node instanceof Loop ? 6 : 8)};
            }
            return node == null ? null : new double[]{node.x + node.cx, node.y + node.h - 2};
        }

        double[] continuePoint() {
            if (cont != null) {
                return new double[]{cont.x + cont.boxW / 2, cont.y};
            }
            if (node instanceof Loop) {
                Shape d = ((Loop) node).d;
                return new double[]{d.x, d.y + d.h / 2};
            }
            if (node instanceof DoWhile) {
                Shape d = ((DoWhile) node).d;
                return new double[]{d.x + d.boxW / 2, d.y};
            }
            return null;
        }
    }

    /** Build context: enclosing loops/switches and the current chart's end. */
    static final class Ctx {
        final java.util.ArrayDeque<Target> loops = new java.util.ArrayDeque<>();
        Target fn;
    }

    static boolean endsWithJump(Node n) {
        if (n instanceof Shape) {
            return ((Shape) n).jump != null;
        }
        if (n instanceof Seq) {
            List<Node> it = ((Seq) n).items;
            return !it.isEmpty() && endsWithJump(it.get(it.size() - 1));
        }
        if (n instanceof If) {
            If f = (If) n;
            return f.no != null && endsWithJump(f.yes) && endsWithJump(f.no);
        }
        return false;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  BUILDING FROM BLOCKS
    // ═════════════════════════════════════════════════════════════════════════

    /** One chart per entry point: setup(), loop(), each function. */
    public static final class Chart {
        public final String title;
        public final Node root;

        Chart(String title, Node root) {
            this.title = title;
            this.root = root;
        }
    }

    public static List<Chart> build(Workspace ws) {
        List<Chart> out = new ArrayList<>();
        List<Block> setups = new ArrayList<>(), loops = new ArrayList<>(), funcs = new ArrayList<>();
        for (Block r : ws.roots) {
            if (r.disabled) {
                continue;
            }
            if ("setup".equals(r.definition.type)) setups.add(r);
            else if ("loop".equals(r.definition.type)) loops.add(r);
            else if (r.definition.function) funcs.add(r);
        }
        if (!setups.isEmpty()) {
            Block s = setups.get(0);
            Seq q = new Seq();
            Shape end = new Shape(TERMINAL, Msg.t("fc.toLoop", "go to loop()"), s.id, s.getColor());
            Ctx ctx = new Ctx();
            ctx.fn = new Target();
            ctx.fn.end = end;
            q.items.add(new Shape(TERMINAL, "setup()", s.id, s.getColor()));
            q.items.addAll(seq(s.stmts.get("children"), ctx).items);
            q.items.add(end);
            out.add(new Chart("setup()", q));
        }
        if (!loops.isEmpty()) {
            Block l = loops.get(0);
            Seq q = new Seq();
            Shape start = new Shape(TERMINAL, "loop()", l.id, l.getColor());
            Ctx ctx = new Ctx();
            ctx.fn = new Target();
            ctx.fn.end = start; // return in loop() starts loop() again
            q.items.add(start);
            q.items.add(new Forever(seq(l.stmts.get("children"), ctx)));
            out.add(new Chart("loop()", q));
        }
        for (Block f : funcs) {
            Seq q = new Seq();
            String sig = f.paramValues.get("rtype") + " " + f.paramValues.get("name")
                    + "(" + f.paramValues.get("params") + ")";
            Shape end = new Shape(TERMINAL, Msg.t("fc.end", "end"), f.id, f.getColor());
            Ctx ctx = new Ctx();
            ctx.fn = new Target();
            ctx.fn.end = end;
            Shape start = new Shape(TERMINAL, sig, f.id, f.getColor());
            start.note = f.comment;
            q.items.add(start);
            q.items.addAll(seq(f.stmts.get("children"), ctx).items);
            q.items.add(end);
            out.add(new Chart(f.paramValues.get("name"), q));
        }
        return out;
    }

    static Seq seq(Block first) {
        return seq(first, new Ctx());
    }

    static Seq seq(Block first, Ctx ctx) {
        Seq s = new Seq();
        for (Block b = first; b != null; b = b.next) {
            if (b.disabled) {
                continue;
            }
            Node n = node(b, ctx);
            if (n instanceof Shape && b.comment != null && ((Shape) n).note == null) {
                ((Shape) n).note = b.comment;
            } else if (n instanceof Seq && !((Seq) n).items.isEmpty() && ((Seq) n).items.get(0) instanceof Shape) {
                Shape f = (Shape) ((Seq) n).items.get(0);
                if (f.note == null) {
                    f.note = b.comment;
                }
            } else if ((n instanceof If) && b.comment != null) {
                ((If) n).d.note = b.comment;
            } else if ((n instanceof Loop) && b.comment != null) {
                ((Loop) n).d.note = b.comment;
            } else if ((n instanceof Switch) && b.comment != null) {
                ((Switch) n).d.note = b.comment;
            }
            if (n instanceof Seq) {
                s.items.addAll(((Seq) n).items);
            } else if (n != null) {
                s.items.add(n);
            }
        }
        return s;
    }

    /** Text of a value param: the plugged block's label, else the typed value. */
    static String val(Block b, String name) {
        Block in = b.inputs.get(name);
        if (in != null && !in.disabled) {
            return Block.stripOuterParens(in.getDisplayLabel());
        }
        String v = b.paramValues.get(name);
        return v == null ? "" : v;
    }

    static Shape dec(Block b, String text) {
        return new Shape(DECISION, text, b.id, b.getColor());
    }

    static Shape proc(Block b, String text) {
        return new Shape(PROCESS, text, b.id, b.getColor());
    }

    static Node node(Block b) {
        return node(b, new Ctx());
    }

    static Node node(Block b, Ctx ctx) {
        String t = b.definition.type;
        if ("if".equals(b.definition.mutator)) {
            return ifChain(b, 0, ctx);
        }
        if ("switch".equals(b.definition.mutator)) {
            Target tg = new Target();
            tg.isSwitch = true;
            ctx.loops.push(tg);
            List<String> labels = new ArrayList<>();
            List<Node> branches = new ArrayList<>();
            for (int i = 1; i <= b.caseCount; i++) {
                labels.add("case " + b.paramValues.get("case" + i));
                branches.add(seq(b.stmts.get("case" + i), ctx));
            }
            if (b.hasDefault) {
                labels.add("default");
                branches.add(seq(b.stmts.get("default"), ctx));
            }
            ctx.loops.pop();
            Switch sw = new Switch(dec(b, val(b, "value") + " = ?"), labels, branches);
            tg.node = sw;
            return sw;
        }
        boolean isLoop = b.definition.loop;
        Target tg = new Target();
        if (isLoop) {
            ctx.loops.push(tg);
        }
        Seq body = b.isContainer() ? seq(b.stmts.get("children"), ctx) : null;
        if (isLoop) {
            ctx.loops.pop();
        }
        Node made = loopNode(b, t, body, tg);
        if (made != null) {
            tg.node = made instanceof Seq ? ((Seq) made).items.get(((Seq) made).items.size() - 1) : made;
            return made;
        }
        switch (t) {
            case "break":
            case "continue": {
                Shape j = new Shape(JUMP, t, b.id, b.getColor());
                j.jump = t;
                for (Target l : ctx.loops) {
                    if ("break".equals(t) || !l.isSwitch) {
                        j.target = l;
                        break;
                    }
                }
                return j;
            }
            case "return_void":
            case "return": {
                Shape j = new Shape(JUMP, "return".equals(t) ? "return " + val(b, "value") : "return", b.id, b.getColor());
                j.jump = "return";
                j.target = ctx.fn;
                return j;
            }
            default:
                break;
        }
        return simpleNode(b, t, ctx);
    }

    /** Loop-like blocks; null if {@code b} isn't one. */
    static Node loopNode(Block b, String t, Seq body, Target tg) {
        switch (t) {
            case "while":
                return new Loop(dec(b, val(b, "condition") + " ?"), body);
            case "for": {
                String v = b.paramValues.get("var");
                Seq s = new Seq();
                s.items.add(proc(b, v + " = " + val(b, "from")));
                Shape step = proc(b, v + " += " + b.paramValues.get("step"));
                tg.cont = step;
                body.items.add(step);
                s.items.add(new Loop(dec(b, v + " < " + val(b, "to") + " ?"), body));
                return s;
            }
            case "repeat": {
                Seq s = new Seq();
                s.items.add(proc(b, "n = 0"));
                Shape step = proc(b, "n++");
                tg.cont = step;
                body.items.add(step);
                s.items.add(new Loop(dec(b, "n < " + val(b, "times") + " ?"), body));
                return s;
            }
            case "for_each": {
                String item = b.paramValues.get("item"), arr = b.paramValues.get("array");
                body.items.add(0, proc(b, item + " = " + Msg.f("fc.nextIn", "next of {0}", arr)));
                return new Loop(dec(b, Msg.f("fc.moreIn", "more in {0} ?", arr)), body);
            }
            case "do_while":
                return new DoWhile(body, dec(b, val(b, "condition") + " ?"));
            default:
                return null;
        }
    }

    static Node simpleNode(Block b, String t, Ctx ctx) {
        switch (t) {
            case "every_ms":
                return new If(dec(b, Msg.f("fc.msPassed", "{0} ms passed?", val(b, "ms"))),
                        seq(b.stmts.get("children"), ctx), null);
            case "func_call":
                return new Shape(CALL, val(b, "name") + "(" + b.paramValues.get("args") + ")", b.id, b.getColor());
            default:
                break;
        }
        String label = b.getDisplayLabel();
        if (label.endsWith(" \u2026")) {
            label = label.substring(0, label.length() - 2);
        }
        int kind = t.startsWith("serial_") ? IO : PROCESS;
        if (b.isContainer()) {
            Seq s = new Seq();
            s.items.add(new Shape(kind, label, b.id, b.getColor()));
            for (String slot : b.statementNames()) {
                s.items.addAll(seq(b.stmts.get(slot), ctx).items);
            }
            return s;
        }
        return new Shape(kind, label, b.id, b.getColor());
    }

    /** if / else-if / else: each else-if becomes a nested if in the "no" branch. */
    static Node ifChain(Block b, int i, Ctx ctx) {
        String cond = val(b, i == 0 ? "condition" : "condition" + i) + " ?";
        Node yes = seq(b.stmts.get(i == 0 ? "children" : "do" + i), ctx);
        Node no;
        if (i < b.elseIfCount) {
            Seq s = new Seq();
            s.items.add(ifChain(b, i + 1, ctx));
            no = s;
        } else if (b.hasElse && !seq(b.stmts.get("else"), ctx).items.isEmpty()) {
            no = seq(b.stmts.get("else"), ctx);
        } else {
            no = null;
        }
        return new If(dec(b, cond), yes, no);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  LAYOUT OF ALL CHARTS
    // ═════════════════════════════════════════════════════════════════════════

    public static final int PAD = 30, CHART_GAP = 70, TITLE_H = 0;

    /** Measure and place charts side by side; returns {width, height}. */
    public static double[] layout(List<Chart> charts) {
        return layout(charts, false);
    }

    /** Side by side, or stacked top to bottom when {@code vertical}. */
    public static double[] layout(List<Chart> charts, boolean vertical) {
        double x = PAD, y = PAD, maxW = 0, maxH = 0;
        for (Chart c : charts) {
            c.root.measure();
        }
        for (Chart c : charts) {
            if (vertical) {
                maxW = Math.max(maxW, c.root.w);
            }
        }
        for (Chart c : charts) {
            if (vertical) {
                c.root.place(PAD + (maxW - c.root.w) / 2, y);
                y += c.root.h + CHART_GAP;
            } else {
                c.root.place(x, PAD + TITLE_H);
                x += c.root.w + CHART_GAP;
                maxH = Math.max(maxH, c.root.h);
            }
        }
        if (vertical) {
            return new double[]{Math.max(maxW + PAD * 2 + 60, 200), Math.max(y - CHART_GAP + PAD, 200)};
        }
        return new double[]{Math.max(x - CHART_GAP + PAD + 60, 200), maxH + PAD * 2 + TITLE_H};
    }

    public static void paint(List<Chart> charts, Pen p, Palette pal, int selectedId) {
        for (Chart c : charts) {
            c.root.paint(p, pal, selectedId);
        }
        // break / continue / return: dashed arrows to where they really go
        for (Shape s : shapes(charts)) {
            if (s.jump == null || s.target == null) {
                continue;
            }
            double[] to = "break".equals(s.jump) ? s.target.breakPoint()
                    : "continue".equals(s.jump) ? s.target.continuePoint()
                    : (s.target.end == null ? null : new double[]{s.target.end.x + s.target.end.boxW, s.target.end.y + s.target.end.h / 2});
            if (to != null) {
                p.dashed(new double[]{s.x + s.boxW, s.y + s.h / 2, to[0], to[1]}, pal.jump, true);
            }
        }
    }

    public static List<Shape> shapes(List<Chart> charts) {
        List<Shape> out = new ArrayList<>();
        for (Chart c : charts) {
            c.root.collect(out);
        }
        return out;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  PENS
    // ═════════════════════════════════════════════════════════════════════════

    static java.awt.Shape outline(int kind, double x, double y, double w, double h) {
        java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
        switch (kind) {
            case DECISION:
                p.moveTo(x + w / 2, y);
                p.lineTo(x + w, y + h / 2);
                p.lineTo(x + w / 2, y + h);
                p.lineTo(x, y + h / 2);
                p.closePath();
                return p;
            case IO: {
                double k = 10;
                p.moveTo(x + k, y);
                p.lineTo(x + w, y);
                p.lineTo(x + w - k, y + h);
                p.lineTo(x, y + h);
                p.closePath();
                return p;
            }
            case TERMINAL:
            case JUMP:
                return new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, h, h);
            case NOTE:
                return new java.awt.geom.Rectangle2D.Double(x, y, w, h);
            default:
                return new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, 6, 6);
        }
    }

    /** Draws onto a Graphics2D. */
    public static final class G2Pen implements Pen {
        private final java.awt.Graphics2D g;

        public G2Pen(java.awt.Graphics2D g) {
            this.g = g;
        }

        public void shape(int kind, double x, double y, double w, double h, Color fill, Color stroke, double sw) {
            java.awt.Shape s = outline(kind, x, y, w, h);
            g.setColor(fill);
            g.fill(s);
            g.setColor(stroke);
            g.setStroke(new java.awt.BasicStroke((float) sw));
            g.draw(s);
            if (kind == CALL) {
                g.draw(new java.awt.geom.Line2D.Double(x + 8, y, x + 8, y + h));
                g.draw(new java.awt.geom.Line2D.Double(x + w - 8, y, x + w - 8, y + h));
            }
        }

        public void text(String s, double cx, double cy, Color c, boolean bold) {
            g.setFont(Theme.fontFor(bold ? BOLD : FONT, s));
            java.awt.FontMetrics fm = g.getFontMetrics();
            g.setColor(c);
            g.drawString(s, (float) (cx - fm.stringWidth(s) / 2.0), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        }

        public void line(double[] xy, Color c, boolean arrow) {
            g.setColor(c);
            g.setStroke(new java.awt.BasicStroke(1.4f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
            p.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) {
                p.lineTo(xy[i], xy[i + 1]);
            }
            g.draw(p);
            if (arrow && xy.length >= 4) {
                double[] h = arrowHead(xy);
                java.awt.geom.Path2D.Double a = new java.awt.geom.Path2D.Double();
                a.moveTo(h[0], h[1]);
                a.lineTo(h[2], h[3]);
                a.lineTo(h[4], h[5]);
                a.closePath();
                g.fill(a);
            }
        }

        public void dashed(double[] xy, Color c, boolean arrow) {
            g.setColor(c);
            g.setStroke(new java.awt.BasicStroke(1.4f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND,
                    1f, new float[]{5f, 4f}, 0f));
            java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
            if (arrow && xy.length == 4) {
                double[] k = curve(xy);
                p.moveTo(k[0], k[1]);
                p.curveTo(k[2], k[3], k[4], k[5], k[6], k[7]);
                g.draw(p);
                double[] h = arrowHead(new double[]{k[4], k[5], k[6], k[7]});
                java.awt.geom.Path2D.Double a = new java.awt.geom.Path2D.Double();
                a.moveTo(h[0], h[1]);
                a.lineTo(h[2], h[3]);
                a.lineTo(h[4], h[5]);
                a.closePath();
                g.setStroke(new java.awt.BasicStroke(1f));
                g.fill(a);
                return;
            }
            p.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) {
                p.lineTo(xy[i], xy[i + 1]);
            }
            g.draw(p);
        }

        public void label(String s, double x, double y, Color c) {
            g.setFont(Theme.fontFor(FONT.deriveFont(11f), s));
            g.setColor(c);
            g.drawString(s, (float) x, (float) y);
        }

        public void dot(double x, double y, Color c) {
            g.setColor(c);
            g.fill(new java.awt.geom.Ellipse2D.Double(x - 3, y - 3, 6, 6));
        }
    }

    /** Control points for a jump curve from (x1,y1) to (x2,y2): bows out sideways. */
    static double[] curve(double[] xy) {
        double x1 = xy[0], y1 = xy[1], x2 = xy[2], y2 = xy[3];
        double c2x = x2 + (x2 < x1 - 10 ? -55 : 55);
        return new double[]{x1, y1, x1 + 55, y1, c2x, y2, x2, y2};
    }

    /** Arrowhead triangle at the end of a polyline: tip, left, right. */
    static double[] arrowHead(double[] xy) {
        int n = xy.length;
        double x2 = xy[n - 2], y2 = xy[n - 1], x1 = xy[n - 4], y1 = xy[n - 3];
        double ang = Math.atan2(y2 - y1, x2 - x1), len = 8, spread = 0.45;
        return new double[]{x2, y2,
                x2 - len * Math.cos(ang - spread), y2 - len * Math.sin(ang - spread),
                x2 - len * Math.cos(ang + spread), y2 - len * Math.sin(ang + spread)};
    }

    /** Writes SVG markup. */
    public static final class SvgPen implements Pen {
        private final StringBuilder sb = new StringBuilder();

        private static String c(Color c) {
            return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
        }

        private static String n(double v) {
            return String.format(java.util.Locale.ROOT, "%.1f", v);
        }

        private static String esc(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
        }

        public void shape(int kind, double x, double y, double w, double h, Color fill, Color stroke, double sw) {
            String st = " fill=\"" + c(fill) + "\" stroke=\"" + c(stroke) + "\" stroke-width=\"" + n(sw) + "\"";
            switch (kind) {
                case DECISION:
                    sb.append("<polygon points=\"").append(n(x + w / 2)).append(',').append(n(y)).append(' ')
                            .append(n(x + w)).append(',').append(n(y + h / 2)).append(' ')
                            .append(n(x + w / 2)).append(',').append(n(y + h)).append(' ')
                            .append(n(x)).append(',').append(n(y + h / 2)).append('"').append(st).append("/>\n");
                    break;
                case IO:
                    sb.append("<polygon points=\"").append(n(x + 10)).append(',').append(n(y)).append(' ')
                            .append(n(x + w)).append(',').append(n(y)).append(' ')
                            .append(n(x + w - 10)).append(',').append(n(y + h)).append(' ')
                            .append(n(x)).append(',').append(n(y + h)).append('"').append(st).append("/>\n");
                    break;
                default: {
                    double r = (kind == TERMINAL || kind == JUMP) ? h / 2 : 3;
                    sb.append("<rect x=\"").append(n(x)).append("\" y=\"").append(n(y)).append("\" width=\"")
                            .append(n(w)).append("\" height=\"").append(n(h)).append("\" rx=\"").append(n(r))
                            .append('"').append(st).append("/>\n");
                    if (kind == CALL) {
                        sb.append("<path d=\"M").append(n(x + 8)).append(' ').append(n(y)).append("V").append(n(y + h))
                                .append("M").append(n(x + w - 8)).append(' ').append(n(y)).append("V").append(n(y + h))
                                .append("\" stroke=\"").append(c(stroke)).append("\" stroke-width=\"").append(n(sw))
                                .append("\"/>\n");
                    }
                }
            }
        }

        public void text(String s, double cx, double cy, Color col, boolean bold) {
            sb.append("<text x=\"").append(n(cx)).append("\" y=\"").append(n(cy + 4)).append("\" fill=\"").append(c(col))
                    .append("\" text-anchor=\"middle\" font-size=\"12\"").append(bold ? " font-weight=\"bold\"" : "")
                    .append('>').append(esc(s)).append("</text>\n");
        }

        public void line(double[] xy, Color col, boolean arrow) {
            sb.append("<polyline fill=\"none\" stroke=\"").append(c(col)).append("\" stroke-width=\"1.4\" points=\"");
            for (int i = 0; i < xy.length; i += 2) {
                sb.append(n(xy[i])).append(',').append(n(xy[i + 1])).append(' ');
            }
            sb.append("\"/>\n");
            if (arrow && xy.length >= 4) {
                double[] h = arrowHead(xy);
                sb.append("<polygon fill=\"").append(c(col)).append("\" points=\"")
                        .append(n(h[0])).append(',').append(n(h[1])).append(' ')
                        .append(n(h[2])).append(',').append(n(h[3])).append(' ')
                        .append(n(h[4])).append(',').append(n(h[5])).append("\"/>\n");
            }
        }

        public void dashed(double[] xy, Color col, boolean arrow) {
            if (arrow && xy.length == 4) {
                double[] k = curve(xy);
                sb.append("<path fill=\"none\" stroke=\"").append(c(col)).append("\" stroke-width=\"1.4\" stroke-dasharray=\"5 4\" d=\"M")
                        .append(n(k[0])).append(' ').append(n(k[1])).append(" C").append(n(k[2])).append(' ').append(n(k[3]))
                        .append(' ').append(n(k[4])).append(' ').append(n(k[5])).append(' ').append(n(k[6])).append(' ')
                        .append(n(k[7])).append("\"/>\n");
                double[] h = arrowHead(new double[]{k[4], k[5], k[6], k[7]});
                sb.append("<polygon fill=\"").append(c(col)).append("\" points=\"")
                        .append(n(h[0])).append(',').append(n(h[1])).append(' ')
                        .append(n(h[2])).append(',').append(n(h[3])).append(' ')
                        .append(n(h[4])).append(',').append(n(h[5])).append("\"/>\n");
                return;
            }
            sb.append("<polyline fill=\"none\" stroke=\"").append(c(col)).append("\" stroke-width=\"1.2\" stroke-dasharray=\"4 3\" points=\"");
            for (int i = 0; i < xy.length; i += 2) {
                sb.append(n(xy[i])).append(',').append(n(xy[i + 1])).append(' ');
            }
            sb.append("\"/>\n");
        }

        public void label(String s, double x, double y, Color col) {
            sb.append("<text x=\"").append(n(x)).append("\" y=\"").append(n(y)).append("\" fill=\"").append(c(col))
                    .append("\" font-size=\"11\">").append(esc(s)).append("</text>\n");
        }

        public void dot(double x, double y, Color col) {
            sb.append("<circle cx=\"").append(n(x)).append("\" cy=\"").append(n(y)).append("\" r=\"3\" fill=\"")
                    .append(c(col)).append("\"/>\n");
        }

        public String toSvg(double w, double h, Color bg) {
            return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + n(w) + "\" height=\"" + n(h)
                    + "\" viewBox=\"0 0 " + n(w) + " " + n(h) + "\" font-family=\"Segoe UI, Arial, sans-serif\">\n"
                    + "<rect width=\"100%\" height=\"100%\" fill=\"" + c(bg) + "\"/>\n" + sb + "</svg>\n";
        }
    }

    /** Writes vector PDF through PdfWriter, scaled by s and offset by (ox, oy). */
    public static final class PdfPen implements Pen {
        private final PdfWriter w;
        private final double s, ox, oy;

        public PdfPen(PdfWriter w, double s, double ox, double oy) {
            this.w = w;
            this.s = s;
            this.ox = ox;
            this.oy = oy;
        }

        private java.awt.Shape t(java.awt.Shape sh) {
            java.awt.geom.AffineTransform at = new java.awt.geom.AffineTransform(s, 0, 0, s, ox, oy);
            return at.createTransformedShape(sh);
        }

        private static java.awt.geom.Path2D.Double poly(double[] xy) {
            java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
            p.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) {
                p.lineTo(xy[i], xy[i + 1]);
            }
            return p;
        }

        public void shape(int kind, double x, double y, double ww, double h, Color fill, Color stroke, double sw) {
            w.shape(t(outline(kind, x, y, ww, h)), fill, stroke, sw * s, null);
            if (kind == CALL) {
                w.shape(t(new java.awt.geom.Line2D.Double(x + 8, y, x + 8, y + h)), null, stroke, sw * s, null);
                w.shape(t(new java.awt.geom.Line2D.Double(x + ww - 8, y, x + ww - 8, y + h)), null, stroke, sw * s, null);
            }
        }

        public void text(String str, double cx, double cy, Color c, boolean bold) {
            double size = 12 * s;
            double tw = PdfWriter.textWidth(str, size, bold);
            w.text(str, ox + cx * s - tw / 2, oy + cy * s + size * 0.35, size, bold, c);
        }

        public void line(double[] xy, Color c, boolean arrow) {
            w.shape(t(poly(xy)), null, c, 1.4 * s, null);
            if (arrow && xy.length >= 4) {
                arrow(arrowHead(xy), c);
            }
        }

        private void arrow(double[] h, Color c) {
            java.awt.geom.Path2D.Double a = new java.awt.geom.Path2D.Double();
            a.moveTo(h[0], h[1]);
            a.lineTo(h[2], h[3]);
            a.lineTo(h[4], h[5]);
            a.closePath();
            w.shape(t(a), c, null, 0, null);
        }

        public void label(String str, double x, double y, Color c) {
            w.text(str, ox + x * s, oy + y * s, 11 * s, false, c);
        }

        public void dot(double x, double y, Color c) {
            w.shape(t(new java.awt.geom.Ellipse2D.Double(x - 3, y - 3, 6, 6)), c, null, 0, null);
        }

        public void dashed(double[] xy, Color c, boolean arrow) {
            float[] dash = {(float) (5 * s), (float) (4 * s)};
            if (arrow && xy.length == 4) {
                double[] k = curve(xy);
                java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
                p.moveTo(k[0], k[1]);
                p.curveTo(k[2], k[3], k[4], k[5], k[6], k[7]);
                w.shape(t(p), null, c, 1.4 * s, dash);
                arrow(arrowHead(new double[]{k[4], k[5], k[6], k[7]}), c);
                return;
            }
            w.shape(t(poly(xy)), null, c, 1.2 * s, dash);
        }
    }

    /**
     * Vector PDF of the flowchart. With {@code fitA4} the charts are arranged
     * and scaled to fill one A4 page (portrait or landscape, whichever is
     * bigger); otherwise the page is the chart's own size.
     */
    public static byte[] toPdf(Workspace ws, Palette pal, boolean fitA4) throws java.io.IOException {
        List<Chart> charts = build(ws);
        double margin = 28;
        double[] best = null;
        boolean bestVertical = false, bestLandscape = false;
        double bestScale = 0;
        if (fitA4) {
            for (boolean vertical : new boolean[]{false, true}) {
                double[] sz = layout(charts, vertical);
                for (boolean land : new boolean[]{false, true}) {
                    double pw = land ? PdfWriter.A4_H : PdfWriter.A4_W, ph = land ? PdfWriter.A4_W : PdfWriter.A4_H;
                    double sc = Math.min((pw - 2 * margin) / sz[0], (ph - 2 * margin) / sz[1]);
                    if (sc > bestScale) {
                        bestScale = sc;
                        best = sz;
                        bestVertical = vertical;
                        bestLandscape = land;
                    }
                }
            }
            bestScale = Math.min(bestScale, 1.0);
        } else {
            best = layout(charts, false);
            bestScale = 1.0;
        }
        double[] size = layout(charts, bestVertical);
        double pw = fitA4 ? (bestLandscape ? PdfWriter.A4_H : PdfWriter.A4_W) : size[0];
        double ph = fitA4 ? (bestLandscape ? PdfWriter.A4_W : PdfWriter.A4_H) : size[1];
        PdfWriter w = new PdfWriter(pw, ph);
        w.fillRect(0, 0, pw, ph, pal.bg);
        double ox = (pw - size[0] * bestScale) / 2, oy = fitA4 ? margin : 0;
        paint(charts, new PdfPen(w, bestScale, ox, oy), pal, -1);
        return w.toBytes();
    }

    /** Convenience: full SVG document for a workspace. */
    public static String toSvg(Workspace ws, Palette pal) {
        List<Chart> charts = build(ws);
        double[] size = layout(charts);
        SvgPen p = new SvgPen();
        paint(charts, p, pal, -1);
        return p.toSvg(size[0], size[1], pal.bg);
    }

    /** Convenience: PNG-ready image of a workspace's flowchart. */
    public static java.awt.image.BufferedImage toImage(Workspace ws, Palette pal, double scale) {
        List<Chart> charts = build(ws);
        double[] size = layout(charts);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                (int) Math.ceil(size[0] * scale), (int) Math.ceil(size[1] * scale),
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        BlockRenderer.setup(g);
        g.setColor(pal.bg);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.scale(scale, scale);
        paint(charts, new G2Pen(g), pal, -1);
        g.dispose();
        return img;
    }

    private Flowchart() {
    }
}
