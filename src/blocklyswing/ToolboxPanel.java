/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Left-hand block palette. Blocks are drawn as their real shapes.
 * Click to drop a block into view, or drag it onto the canvas.
 * Categories collapse on click; the search box filters everything.
 * While a canvas block is dragged over this panel it turns into a trash zone.
 */
public class ToolboxPanel extends JPanel {

    private static final double PREVIEW_SCALE = 0.8;

    private BlockCanvas canvas;
    private final Map<String, List<BlockDefinition>> categories;
    private final JPanel inner = new JPanel();
    private final JTextField search = new JTextField() {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getText().isEmpty()) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(Theme.OVERLAY);
                g2.setFont(getFont());
                Insets in = getInsets();
                g2.drawString(Msg.t("tb.search", "Search blocks…  (Ctrl+F)"), in.left, in.top + g2.getFontMetrics().getAscent());
                g2.dispose();
            }
        }
    };
    private final Set<String> collapsed = new HashSet<>();
    private boolean trashHighlight;
    private Board board;
    private BlockDefinition firstMatch;
    private Map<String, String> firstPrefill;

    public ToolboxPanel(Map<String, List<BlockDefinition>> categories, BlockCanvas canvas) {
        this.canvas = canvas;
        this.categories = categories;
        setBackground(Theme.MANTLE);
        setPreferredSize(new Dimension(250, 0));
        setLayout(new BorderLayout());
        final JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.MANTLE);

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setBackground(Theme.MANTLE);
        top.setBorder(new EmptyBorder(10, 10, 6, 10));
        JLabel title = new JLabel(Msg.t("tb.title", "BLOCKS"));
        title.setForeground(Theme.OVERLAY);
        title.setFont(Theme.UI_BOLD.deriveFont(11f));
        top.add(title, BorderLayout.NORTH);
        search.setToolTipText(Msg.t("tb.searchTip", "Filter blocks (Ctrl+F) — Enter adds the first match"));
        search.addActionListener(e -> {
            if (firstMatch != null) {
                canvas.addBlockAtView(firstMatch, firstPrefill);
                canvas.requestFocusInWindow();
            }
        });
        search.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"), "clear");
        search.getActionMap().put("clear", new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                search.setText("");
                canvas.requestFocusInWindow();
            }
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { rebuild(); }
            public void removeUpdate(DocumentEvent e)  { rebuild(); }
            public void changedUpdate(DocumentEvent e) { rebuild(); }
        });
        search.addFocusListener(new java.awt.event.FocusAdapter() {
            public void focusGained(java.awt.event.FocusEvent e) { search.repaint(); }
            public void focusLost(java.awt.event.FocusEvent e)   { search.repaint(); }
        });
        top.add(search, BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);

        inner.setBackground(Theme.MANTLE);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.setBorder(new EmptyBorder(0, 10, 10, 6));
        JScrollPane scroll = new JScrollPane(inner,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getViewport().setBackground(Theme.MANTLE);
        content.add(scroll, BorderLayout.CENTER);

        // Trash overlay lives on its own layer so it stays on top of any
        // block preview that repaints underneath it.
        final TrashOverlay overlay = new TrashOverlay();
        this.overlay = overlay;
        overlay.setVisible(false);
        JLayeredPane layers = new JLayeredPane() {
            @Override
            public void doLayout() {
                content.setBounds(0, 0, getWidth(), getHeight());
                overlay.setBounds(0, 0, getWidth(), getHeight());
            }
        };
        layers.add(content, JLayeredPane.DEFAULT_LAYER);
        layers.add(overlay, JLayeredPane.PALETTE_LAYER);
        add(layers, BorderLayout.CENTER);

        canvas.setTrashListener(on -> {
            trashHighlight = on;
            overlay.setVisible(on);
        });
        rebuild();
    }

    /** Switch to another sketch's canvas. */
    public void setCanvas(BlockCanvas c) {
        canvas = c;
        canvas.setTrashListener(on -> {
            trashHighlight = on;
            if (overlay != null) {
                overlay.setVisible(on);
            }
        });
        rebuild();
    }

    private JComponent overlay;

    public void setBoard(Board b) {
        board = b;
        rebuild();
    }

    public void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    /** Re-read variables / functions (called when they change). */
    public void refreshPalette() {
        rebuild();
    }

    private void rebuild() {
        String q = search.getText().trim().toLowerCase();
        inner.removeAll();
        firstMatch = null;
        firstPrefill = null;
        Workspace ws = canvas.getWorkspace();
        List<String> vars = ws.variableNames();
        List<String> funcs = ws.functionNames();

        for (Map.Entry<String, List<BlockDefinition>> entry : categories.entrySet()) {
            final String cat = entry.getKey();
            if (board != null && !board.showsCategory(cat)) {
                continue;
            }
            // (definition, prefill) pairs to show
            List<Object[]> shown = new ArrayList<>();
            for (BlockDefinition d : entry.getValue()) {
                boolean varMatch = false; // searching a variable's name finds its ready-made blocks
                if (!q.isEmpty() && PER_VARIABLE.contains(d.type) && "Variables".equals(cat)) {
                    for (String v : vars) {
                        varMatch |= v.toLowerCase().contains(q);
                    }
                }
                if (!(q.isEmpty() || varMatch || d.label.toLowerCase().contains(q) || d.type.toLowerCase().contains(q)
                        || cat.toLowerCase().contains(q) || categoryLabel(cat).toLowerCase().contains(q))) {
                    continue;
                }
                BlockDefinition.Param varP = null, fnP = null;
                for (BlockDefinition.Param p : d.params) {
                    if ("variable".equals(p.type)) varP = p;
                    if ("function".equals(p.type)) fnP = p;
                }
                if ((varP != null && vars.isEmpty()) || (fnP != null && funcs.isEmpty())) {
                    continue; // nothing to point at yet
                }
                if (PER_VARIABLE.contains(d.type) && "Variables".equals(cat)) {
                    // ready-made blocks for each variable: test · set test to · change test by
                    for (String v : vars) {
                        if (q.isEmpty() || v.toLowerCase().contains(q) || d.label.toLowerCase().contains(q)) {
                            shown.add(new Object[]{d, prefill(varP, v, null, null), v});
                        }
                    }
                    continue;
                }
                shown.add(new Object[]{d, prefill(varP, vars.isEmpty() ? null : vars.get(0),
                        fnP, funcs.isEmpty() ? null : funcs.get(0))});
            }
            // function parameters: one getter each, under Functions
            if ("Functions".equals(cat)) {
                BlockDefinition getter = null;
                for (List<BlockDefinition> l : categories.values()) {
                    for (BlockDefinition d : l) {
                        if ("var_get".equals(d.type)) {
                            getter = d;
                        }
                    }
                }
                if (getter != null) {
                    for (Map.Entry<String, List<String>> fp : ws.functionParams().entrySet()) {
                        for (String pn : fp.getValue()) {
                            if (q.isEmpty() || pn.toLowerCase().contains(q)) {
                                Map<String, String> pre = new java.util.LinkedHashMap<>();
                                pre.put("name", pn);
                                shown.add(new Object[]{getter, pre});
                            }
                        }
                    }
                }
            }
            boolean isVars = "Variables".equals(cat);
            if (isVars) { // group the ready-made blocks by variable, after the "declare" blocks
                List<Object[]> plain = new ArrayList<>(), per = new ArrayList<>();
                for (Object[] o : shown) {
                    (o.length > 2 ? per : plain).add(o);
                }
                final List<String> order = vars;
                per.sort((x, y) -> {
                    int c = Integer.compare(order.indexOf((String) x[2]), order.indexOf((String) y[2]));
                    return c != 0 ? c : Integer.compare(PER_VARIABLE.indexOf(((BlockDefinition) x[0]).type),
                            PER_VARIABLE.indexOf(((BlockDefinition) y[0]).type));
                });
                shown = plain;
                shown.addAll(per);
            }
            if (shown.isEmpty() && !isVars) {
                continue;
            }
            Color col = entry.getValue().isEmpty() ? Theme.SURFACE2 : entry.getValue().get(0).color;
            boolean isCollapsed = q.isEmpty() && collapsed.contains(cat);
            inner.add(new CategoryHeader(cat, col, shown.size(), isCollapsed));
            if (isCollapsed) {
                continue;
            }
            if (isVars && q.isEmpty()) {
                JButton create = Theme.button(Msg.t("var.create", "Create variable…"), null,
                        Msg.t("var.createTip", "Make a new variable (it is declared as a global)"));
                create.setAlignmentX(LEFT_ALIGNMENT);
                create.addActionListener(e -> canvas.createVariableDialog());
                JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
                row.setOpaque(false);
                row.setAlignmentX(LEFT_ALIGNMENT);
                row.add(create);
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
                inner.add(row);
            }
            for (Object[] o : shown) {
                @SuppressWarnings("unchecked")
                Map<String, String> pre = (Map<String, String>) o[1];
                inner.add(new BlockPreview((BlockDefinition) o[0], pre));
                if (firstMatch == null) {
                    firstMatch = (BlockDefinition) o[0];
                    firstPrefill = pre;
                }
            }
            inner.add(Box.createVerticalStrut(6));
        }
        if (inner.getComponentCount() == 0) {
            JLabel none = new JLabel(Msg.t("tb.nomatch", "No blocks match") + " \u201C" + search.getText() + "\u201D");
            none.setForeground(Theme.OVERLAY);
            none.setBorder(new EmptyBorder(12, 4, 0, 0));
            inner.add(none);
        }
        inner.add(Box.createVerticalGlue());
        inner.revalidate();
        inner.repaint();
    }

    /** In Variables, these come once per variable, ready to use. */
    private static final List<String> PER_VARIABLE = java.util.Arrays.asList("var_get", "var_assign", "var_change");

    private static Map<String, String> prefill(BlockDefinition.Param vp, String v,
            BlockDefinition.Param fp, String f) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        if (vp != null && v != null) {
            m.put(vp.name, v);
        }
        if (fp != null && f != null) {
            m.put(fp.name, f);
        }
        return m.isEmpty() ? null : m;
    }

    private final class TrashOverlay extends JComponent {
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            BlockRenderer.setup(g2);
            g2.setColor(Theme.DARK ? new Color(40, 20, 30, 215) : new Color(255, 232, 236, 225));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(Theme.RED);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                    1f, new float[]{6f, 5f}, 0f));
            g2.drawRoundRect(6, 6, getWidth() - 13, getHeight() - 13, 14, 14);
            int cx = getWidth() / 2, cy = getHeight() / 2;
            drawTrashIcon(g2, cx, cy - 18, 36);
            g2.setFont(Theme.UI_BOLD.deriveFont(13f));
            String s = Msg.t("tb.release", "Release to delete");
            g2.drawString(s, cx - g2.getFontMetrics().stringWidth(s) / 2, cy + 34);
            g2.dispose();
        }
    }

    /** Simple trash-can glyph drawn with Java2D (no image files). */
    static void drawTrashIcon(Graphics2D g2, int cx, int cy, int size) {
        float s = size / 30f;
        g2.setStroke(new BasicStroke(2.2f * s, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D can = new Path2D.Float();
        can.moveTo(cx - 9 * s, cy - 8 * s);
        can.lineTo(cx - 7 * s, cy + 13 * s);
        can.lineTo(cx + 7 * s, cy + 13 * s);
        can.lineTo(cx + 9 * s, cy - 8 * s);
        g2.draw(can);
        g2.drawLine(Math.round(cx - 12 * s), Math.round(cy - 9 * s), Math.round(cx + 12 * s), Math.round(cy - 9 * s));
        g2.drawLine(Math.round(cx - 4 * s), Math.round(cy - 13 * s), Math.round(cx + 4 * s), Math.round(cy - 13 * s));
        for (int i = -1; i <= 1; i++) {
            g2.drawLine(Math.round(cx + i * 4 * s), Math.round(cy - 4 * s),
                    Math.round(cx + i * 3.5f * s), Math.round(cy + 9 * s));
        }
    }

    // ── Category header (click to collapse) ──────────────────────────────────
    /** Translated category name ("Arduino I/O" → key cat.arduino_i_o). */
    static String categoryLabel(String cat) {
        return Msg.t("cat." + cat.toLowerCase().replaceAll("[^a-z0-9]+", "_").replaceAll("_$", ""), cat);
    }

    private final class CategoryHeader extends JComponent {
        private final String name;
        private final Color color;
        private final int count;
        private final boolean isCollapsed;
        private boolean hover;

        CategoryHeader(String name, Color color, int count, boolean isCollapsed) {
            this.name = name;
            this.color = color;
            this.count = count;
            this.isCollapsed = isCollapsed;
            setAlignmentX(LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(220, 30));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(isCollapsed ? Msg.t("tb.show", "Show blocks") : Msg.t("tb.hide", "Hide blocks"));
            addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (!collapsed.remove(name)) {
                        collapsed.add(name);
                    }
                    rebuild();
                }
                public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                public void mouseExited(MouseEvent e)  { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            BlockRenderer.setup(g2);
            if (hover) {
                g2.setColor(Theme.SURFACE0);
                g2.fillRoundRect(0, 2, getWidth() - 4, getHeight() - 4, 8, 8);
            }
            int cy = getHeight() / 2;
            g2.setColor(color);
            g2.fillRoundRect(6, cy - 6, 12, 12, 4, 4);
            g2.setFont(Theme.UI_BOLD);
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Theme.TEXT);
            String shownName = categoryLabel(name);
            g2.setFont(Theme.fontFor(g2.getFont(), shownName));
            g2.drawString(shownName, 26, cy + (fm.getAscent() - fm.getDescent()) / 2);
            g2.setFont(Theme.UI_FONT.deriveFont(11f));
            g2.setColor(Theme.OVERLAY);
            String c = String.valueOf(count);
            int cw = g2.getFontMetrics().stringWidth(c);
            g2.drawString(c, getWidth() - 30 - cw, cy + 4);
            // chevron
            int ax = getWidth() - 16;
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Theme.SUBTEXT);
            if (isCollapsed) {
                g2.drawPolyline(new int[]{ax - 2, ax + 2, ax - 2}, new int[]{cy - 4, cy, cy + 4}, 3);
            } else {
                g2.drawPolyline(new int[]{ax - 4, ax, ax + 4}, new int[]{cy - 2, cy + 2, cy - 2}, 3);
            }
            g2.dispose();
        }
    }

    // ── Block preview (drawn with the real renderer) ─────────────────────────
    private final class BlockPreview extends JComponent {
        private final BlockDefinition def;
        private final Map<String, String> prefill;
        private final Block sample;
        private boolean hover;

        BlockPreview(BlockDefinition def, Map<String, String> prefill) {
            this.def = def;
            this.prefill = prefill;
            this.sample = new Block(def, (int) BlockShapes.TW + 2, 2);
            if (prefill != null) {
                sample.paramValues.putAll(prefill);
            }
            sample.layout();
            int w = (int) Math.ceil((sample.x + sample.width + 6) * PREVIEW_SCALE);
            int h = (int) Math.ceil((sample.totalHeight() + 10) * PREVIEW_SCALE);
            setPreferredSize(new Dimension(w, h));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
            setAlignmentX(LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("<html><b>" + esc(sample.getDisplayLabel()) + "</b><br>"
                    + (def.tooltip != null ? esc(def.tooltip) + "<br>" : "")
                    + "<span style='color:#a6adc8'>" + Msg.t("tb.tip", "Click to add (after the selected block) · drag onto the canvas") + "</span></html>");

            MouseAdapter ma = new MouseAdapter() {
                Point press;
                boolean dragging;

                public void mouseEntered(MouseEvent e) {
                    if (e.getModifiersEx() == 0) { hover = true; repaint(); }
                }
                public void mouseExited(MouseEvent e)  { hover = false; repaint(); }

                public void mousePressed(MouseEvent e) {
                    press = SwingUtilities.isLeftMouseButton(e) ? e.getPoint() : null;
                    dragging = false;
                }

                public void mouseDragged(MouseEvent e) {
                    if (press == null) {
                        return;
                    }
                    Point cp = SwingUtilities.convertPoint(BlockPreview.this, e.getPoint(), canvas);
                    if (!dragging && press.distance(e.getPoint()) > 5) {
                        dragging = true;
                        canvas.toolboxDragStart(def, cp, prefill);
                    } else if (dragging) {
                        canvas.toolboxDragMove(cp);
                    }
                }

                public void mouseReleased(MouseEvent e) {
                    if (dragging) {
                        canvas.toolboxDragEnd(SwingUtilities.convertPoint(BlockPreview.this, e.getPoint(), canvas));
                    } else if (press != null && contains(e.getPoint())) {
                        canvas.addBlockAtView(def, prefill);
                    }
                    press = null;
                    dragging = false;
                }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            BlockRenderer.setup(g2);
            g2.scale(PREVIEW_SCALE, PREVIEW_SCALE);
            BlockRenderer.drawStack(g2, sample, hover, null, null);
            if (hover) {
                g2.setColor(new Color(255, 255, 255, 40));
                g2.fill(BlockShapes.build(sample));
            }
            g2.dispose();
        }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ── Demo hooks (for the promo video) ──
    /** The palette entry for a block type, scrolled into view; its bounds on screen, or null. */
    java.awt.Rectangle demoFind(String type) {
        for (java.awt.Component c : inner.getComponents()) {
            if (c instanceof BlockPreview && ((BlockPreview) c).def.type.equals(type)) {
                java.awt.Rectangle r = c.getBounds();
                inner.scrollRectToVisible(new java.awt.Rectangle(r.x, r.y - 40, r.width, r.height + 80));
                java.awt.Point p = c.getLocationOnScreen();
                return new java.awt.Rectangle(p.x, p.y, c.getWidth(), c.getHeight());
            }
        }
        return null;
    }

    /** Types into the search box (empty: show everything again). */
    void demoSearch(String q) {
        search.setText(q);
    }

    java.awt.Rectangle demoSearchBounds() {
        java.awt.Point p = search.getLocationOnScreen();
        return new java.awt.Rectangle(p.x, p.y, search.getWidth(), search.getHeight());
    }
}
