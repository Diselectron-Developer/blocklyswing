/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws blocks: shape, text, fields, sockets, icons, disabled hatching and
 * comment bubbles. Plugged inputs and slot contents are drawn by whoever
 * walks the stack (Block.collectVisible), after their parent.
 */
public final class BlockRenderer {

    private BlockRenderer() {
    }

    public static void setup(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    public static void drawStack(Graphics2D g2, Block top, boolean lifted, Block.Part hover, Block hoverBlock) {
        for (Block b : top.visibleInStack()) {
            draw(g2, b, lifted, b == hoverBlock ? hover : null);
        }
    }

    public static void draw(Graphics2D g2, Block b, boolean lifted, Block.Part hover) {
        boolean off = b.isEffectivelyDisabled();
        Color base = off ? Theme.blend(desaturate(b.getColor()), new Color(0x313244), 0.35f) : b.getColor();
        GeneralPath shape = BlockShapes.build(b);

        if (b.parentInput == null) {
            int o = lifted ? 5 : 2;
            Shape shadow = AffineTransform.getTranslateInstance(o, o).createTransformedShape(shape);
            g2.setColor(new Color(0, 0, 0, lifted ? 80 : 50));
            g2.fill(shadow);
        }
        g2.setColor(base);
        g2.fill(shape);

        Graphics2D gc = (Graphics2D) g2.create();
        gc.clip(shape);
        gc.setColor(new Color(255, 255, 255, off ? 15 : 40));
        gc.fillRect(b.x, b.y, b.width, 6);
        if (off && b.disabled) { // diagonal hatching
            gc.setColor(new Color(0, 0, 0, 45));
            gc.setStroke(new BasicStroke(3f));
            int h = b.totalHeight();
            for (int i = -h; i < b.width; i += 12) {
                gc.drawLine(b.x + i, b.y + h, b.x + i + h, b.y);
            }
        }
        gc.dispose();

        g2.setColor(base.darker());
        g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(shape);

        for (Block.Part p : b.parts) {
            drawPart(g2, b, p, p == hover, off);
        }
    }

    private static Color desaturate(Color c) {
        int l = (int) (0.3 * c.getRed() + 0.59 * c.getGreen() + 0.11 * c.getBlue());
        return new Color(l, l, l);
    }

    private static void drawPart(Graphics2D g2, Block b, Block.Part p, boolean hover, boolean off) {
        int px = b.x + p.dx, py = b.y + p.dy;
        switch (p.kind) {
            case Block.Part.TEXT: {
                g2.setFont(Block.LABEL_FONT);
                FontMetrics fm = g2.getFontMetrics();
                int ty = py + (p.h + fm.getAscent() - fm.getDescent()) / 2;
                g2.setFont(Theme.fontFor(Block.LABEL_FONT, p.text));
                g2.setColor(new Color(0, 0, 0, 80));
                g2.drawString(p.text, px + 1, ty + 1);
                g2.setColor(off ? new Color(255, 255, 255, 150) : Color.WHITE);
                g2.drawString(p.text, px, ty);
                break;
            }
            case Block.Part.FIELD: {
                if ("checkbox".equals(p.param.type)) {
                    RoundRectangle2D box = new RoundRectangle2D.Double(px + 1, py + 2, 18, 18, 5, 5);
                    g2.setColor(new Color(255, 255, 255, hover ? 255 : 225));
                    g2.fill(box);
                    if ("true".equals(b.paramValues.get(p.param.name))) {
                        g2.setColor(b.getColor().darker());
                        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.drawPolyline(new int[]{px + 5, px + 9, px + 15}, new int[]{py + 11, py + 15, py + 7}, 3);
                    }
                    break;
                }
                if ("colour".equals(p.param.type)) {
                    RoundRectangle2D sw = new RoundRectangle2D.Double(px + 1, py + 2, p.w - 2, p.h - 4, 8, 8);
                    g2.setColor(parseColour(b.paramValues.get(p.param.name)));
                    g2.fill(sw);
                    g2.setColor(hover ? Theme.YELLOW : new Color(255, 255, 255, 220));
                    g2.setStroke(new BasicStroke(hover ? 2f : 1.5f));
                    g2.draw(sw);
                    break;
                }
                RoundRectangle2D pill = new RoundRectangle2D.Double(px, py, p.w, p.h, 10, 10);
                g2.setColor(hover ? Color.WHITE : new Color(255, 255, 255, off ? 150 : 225));
                g2.fill(pill);
                if (hover) {
                    g2.setColor(Theme.YELLOW);
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.draw(pill);
                }
                g2.setFont(Block.FIELD_FONT);
                FontMetrics fm = g2.getFontMetrics();
                String v = b.paramValues.get(p.param.name);
                if ("string".equals(p.param.type)) {
                    v = "“" + v + "”";
                }
                v = Block.shorten(v);
                int ty = py + (p.h + fm.getAscent() - fm.getDescent()) / 2;
                g2.setFont(Theme.fontFor(Block.FIELD_FONT, v));
                boolean missing = ("variable".equals(p.param.type) || "function".equals(p.param.type))
                        && (v.isEmpty() || hasWarningFor(b, p));
                g2.setColor(missing ? new Color(0xd20f39) : new Color(0x1e1e2e));
                boolean pick = "variable".equals(p.param.type) || "function".equals(p.param.type);
                g2.drawString(v.isEmpty() && pick ? "?" : v, px + 7, ty);
                if (Block.isDropdownLike(p.param)) {
                    int ax = px + p.w - 11, ay = py + p.h / 2;
                    g2.setColor(b.getColor().darker());
                    g2.fillPolygon(new int[]{ax - 3, ax + 3, ax}, new int[]{ay - 2, ay - 2, ay + 2}, 3);
                }
                break;
            }
            case Block.Part.ICON:
                drawIcon(g2, p.text, px, py, hover);
                break;
            default: { // SOCKET
                double sx = px + BlockShapes.TW;
                double sw = p.w - BlockShapes.TW;
                GeneralPath ghost = BlockShapes.expressionPath(sx, py, sw, p.h);
                g2.setColor(Theme.blend(b.getColor(), Color.BLACK, 0.35f));
                g2.fill(ghost);
                g2.setColor(hover ? Theme.YELLOW : Theme.blend(b.getColor(), Color.BLACK, 0.55f));
                g2.setStroke(new BasicStroke(hover ? 1.6f : 1f));
                g2.draw(ghost);
                if (!b.inputs.containsKey(p.param.name)) {
                    g2.setFont(Block.FIELD_FONT);
                    FontMetrics fm = g2.getFontMetrics();
                    String v = Block.shorten(b.paramValues.get(p.param.name));
                    int ty = py + (p.h + fm.getAscent() - fm.getDescent()) / 2;
                    g2.setFont(Theme.fontFor(Block.FIELD_FONT, v));
                    g2.setColor(new Color(255, 255, 255, 230));
                    g2.drawString(v, (int) sx + 8, ty);
                    if (Block.hasVarArrow(p.param)) { // ▾: pick a variable
                        int ax = (int) (sx + sw) - Block.ARROW_W + 1, ay = py + p.h / 2;
                        g2.setColor(new Color(255, 255, 255, hover ? 255 : 170));
                        g2.fillPolygon(new int[]{ax - 3, ax + 3, ax}, new int[]{ay - 2, ay - 2, ay + 2}, 3);
                    }
                }
            }
        }
    }

    /** "0xFF8800" / "#FF8800" → Color (grey if unreadable). */
    public static Color parseColour(String v) {
        try {
            String h = v.trim().replace("#", "").replaceFirst("(?i)^0x", "");
            return new Color(Integer.parseInt(h, 16));
        } catch (RuntimeException e) {
            return Color.GRAY;
        }
    }

    private static boolean hasWarningFor(Block b, Block.Part p) {
        String v = b.paramValues.get(p.param.name);
        for (String w : b.warnings) {
            if (w.contains("'" + v + "'")) {
                return true;
            }
        }
        return false;
    }

    /** 16×16 icons drawn with Java2D: gear, comment, warning. */
    static void drawIcon(Graphics2D g2, String name, int x, int y, boolean hover) {
        Graphics2D g = (Graphics2D) g2.create();
        g.translate(x, y);
        switch (name) {
            case "gear": {
                g.setColor(hover ? Color.WHITE : new Color(255, 255, 255, 210));
                Path2D gear = new Path2D.Double();
                int teeth = 8;
                for (int i = 0; i < teeth * 2; i++) {
                    double a = Math.PI * i / teeth;
                    double r = (i % 2 == 0) ? 7.6 : 5.6;
                    double a2 = a + Math.PI / teeth;
                    if (i == 0) {
                        gear.moveTo(8 + r * Math.cos(a), 8 + r * Math.sin(a));
                    } else {
                        gear.lineTo(8 + r * Math.cos(a), 8 + r * Math.sin(a));
                    }
                    gear.lineTo(8 + r * Math.cos(a2), 8 + r * Math.sin(a2));
                }
                gear.closePath();
                Area a = new Area(gear);
                a.subtract(new Area(new Ellipse2D.Double(5, 5, 6, 6)));
                g.fill(a);
                break;
            }
            case "comment": {
                g.setColor(hover ? Color.WHITE : new Color(0xf9e2af));
                g.fill(new RoundRectangle2D.Double(1, 1, 14, 10, 5, 5));
                g.fillPolygon(new int[]{4, 9, 4}, new int[]{10, 10, 15}, 3);
                g.setColor(new Color(0x1e1e2e));
                g.fillRect(4, 4, 8, 1);
                g.fillRect(4, 7, 6, 1);
                break;
            }
            default: { // warning
                g.setColor(new Color(0xf9e2af));
                g.fillPolygon(new int[]{8, 15, 1}, new int[]{1, 15, 15}, 3);
                g.setColor(new Color(0x7a4e00));
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(8, 6, 8, 10);
                g.fillOval(7, 12, 2, 2);
            }
        }
        g.dispose();
    }

    private static final class Area extends java.awt.geom.Area {
        Area(Shape s) {
            super(s);
        }
    }

    // ── Comment bubbles ──────────────────────────────────────────────────────
    public static final int BUBBLE_W = 200;

    /** Bubble geometry for an open comment: [x, y, w, h]. */
    public static int[] bubbleRect(Block b) {
        List<String> lines = wrap(b.comment == null ? "" : b.comment, BUBBLE_W - 20);
        int h = 16 + lines.size() * 16;
        return new int[]{b.x + b.width + 24, b.y - 4, BUBBLE_W, Math.max(36, h)};
    }

    public static void drawCommentBubble(Graphics2D g2, Block b) {
        int[] r = bubbleRect(b);
        Block.Part icon = null;
        for (Block.Part p : b.parts) {
            if (p.kind == Block.Part.ICON && "comment".equals(p.text)) {
                icon = p;
            }
        }
        int ax = icon != null ? b.x + icon.dx + 8 : b.x + b.width;
        int ay = icon != null ? b.y + icon.dy + 8 : b.y + 12;
        g2.setColor(new Color(0xf9e2af));
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawLine(ax, ay, r[0], r[1] + 14);
        g2.setColor(new Color(0, 0, 0, 60));
        g2.fillRoundRect(r[0] + 3, r[1] + 3, r[2], r[3], 10, 10);
        g2.setColor(new Color(0xfdf3d8));
        g2.fillRoundRect(r[0], r[1], r[2], r[3], 10, 10);
        g2.setColor(new Color(0xd9b96a));
        g2.drawRoundRect(r[0], r[1], r[2], r[3], 10, 10);
        g2.setFont(Theme.UI_FONT);
        g2.setColor(new Color(0x3b3226));
        int ty = r[1] + 20;
        for (String line : wrap(b.comment == null ? "" : b.comment, BUBBLE_W - 20)) {
            g2.setFont(Theme.fontFor(Theme.UI_FONT, line));
            g2.drawString(line, r[0] + 10, ty);
            ty += 16;
        }
    }

    private static final Graphics2D METRICS =
            new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB).createGraphics();

    static List<String> wrap(String text, int width) {
        Font uf = Theme.fontFor(Theme.UI_FONT, text);
        FontMetrics fm = METRICS.getFontMetrics(uf);
        List<String> out = new ArrayList<>();
        for (String para : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String t = line.length() == 0 ? word : line + " " + word;
                if (fm.stringWidth(t) > width && line.length() > 0) {
                    out.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(t);
                }
            }
            out.add(line.toString());
        }
        return out;
    }
}
