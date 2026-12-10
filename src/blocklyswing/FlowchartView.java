/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Live flowchart of the program. Click a shape to select its block; the
 * selected block's shapes are outlined. Ctrl+wheel zooms, drag pans.
 */
public class FlowchartView extends JComponent {

    private Workspace ws;
    private List<Flowchart.Chart> charts = new ArrayList<>();
    private List<Flowchart.Shape> shapes = new ArrayList<>();
    private double[] size = {200, 200};
    private double scale = 1.0;
    private boolean vertical;
    private int selectedId = -1;
    private IntConsumer onBlockClicked;
    private Point dragFrom;
    private Point viewFrom;

    public FlowchartView(Workspace ws) {
        this.ws = ws;
        setOpaque(true);
        setBackground(Theme.BASE);
        ToolTipManager.sharedInstance().registerComponent(this);
        setFocusable(true);
        MouseAdapter m = new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                int ov = overlayAt(e.getPoint());
                if (ov >= 0 && SwingUtilities.isLeftMouseButton(e)) {
                    if (ov == 0) zoomAt(center(), 1.2);
                    else if (ov == 1) zoomAt(center(), 1 / 1.2);
                    else fit();
                    dragFrom = null;
                    return;
                }
                dragFrom = e.getLocationOnScreen();
                JViewport vp = viewport();
                viewFrom = vp == null ? null : vp.getViewPosition();
            }

            public void mouseDragged(MouseEvent e) {
                JViewport vp = viewport();
                if (vp == null || dragFrom == null || viewFrom == null) {
                    return;
                }
                Point now = e.getLocationOnScreen();
                int nx = viewFrom.x - (now.x - dragFrom.x), ny = viewFrom.y - (now.y - dragFrom.y);
                Dimension ext = vp.getExtentSize(), view = vp.getViewSize();
                nx = Math.max(0, Math.min(nx, view.width - ext.width));
                ny = Math.max(0, Math.min(ny, view.height - ext.height));
                vp.setViewPosition(new Point(nx, ny));
                setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            }

            public void mouseReleased(MouseEvent e) {
                setCursor(Cursor.getDefaultCursor());
                if (dragFrom != null && dragFrom.distance(e.getLocationOnScreen()) < 4
                        && SwingUtilities.isLeftMouseButton(e) && !spaceDown) {
                    Flowchart.Shape s = shapeAt(e.getPoint());
                    if (s != null && onBlockClicked != null) {
                        onBlockClicked.accept(s.blockId);
                    }
                }
                dragFrom = null;
            }

            public void mouseMoved(MouseEvent e) {
                int ov = overlayAt(e.getPoint());
                if (ov != hoverOverlay) {
                    hoverOverlay = ov;
                    repaint();
                }
                setCursor(Cursor.getPredefinedCursor(spaceDown ? Cursor.MOVE_CURSOR
                        : ov >= 0 || shapeAt(e.getPoint()) != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }

            public void mouseExited(MouseEvent e) {
                hoverOverlay = -1;
                repaint();
            }

            public void mouseWheelMoved(MouseWheelEvent e) {
                double rot = e.getPreciseWheelRotation();
                JViewport vp = viewport();
                if (rot == 0 || vp == null) {
                    return;
                }
                if (e.isShiftDown() || e.isControlDown()) { // same as the block canvas
                    Point pos = vp.getViewPosition();
                    Dimension ext = vp.getExtentSize(), view = vp.getViewSize();
                    int d = (int) Math.round(rot * 40);
                    if (e.isShiftDown()) {
                        pos.x = Math.max(0, Math.min(pos.x + d, view.width - ext.width));
                    } else {
                        pos.y = Math.max(0, Math.min(pos.y + d, view.height - ext.height));
                    }
                    vp.setViewPosition(pos);
                    return;
                }
                zoomAt(e.getPoint(), Math.pow(1.12, -rot));
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);

        key("EQUALS", () -> zoomAt(center(), 1.2));
        key("PLUS", () -> zoomAt(center(), 1.2));
        key("ADD", () -> zoomAt(center(), 1.2));
        key("shift EQUALS", () -> zoomAt(center(), 1.2));
        key("MINUS", () -> zoomAt(center(), 1 / 1.2));
        key("SUBTRACT", () -> zoomAt(center(), 1 / 1.2));
        key("0", () -> setScale(1.0));
        key("NUMPAD0", () -> setScale(1.0));
        key("1", this::fit);
        key("NUMPAD1", this::fit);
        key("pressed SPACE", () -> spaceDown = true);
        key("released SPACE", () -> spaceDown = false);
    }

    private boolean spaceDown;
    private int hoverOverlay = -1;

    private void key(String stroke, Runnable r) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(stroke), stroke);
        getActionMap().put(stroke, new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                r.run();
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        JViewport vp = viewport();
        if (vp != null) {
            vp.setScrollMode(JViewport.SIMPLE_SCROLL_MODE); // overlay stays put while scrolling
        }
    }

    private Point center() {
        Rectangle v = getVisibleRect();
        return new Point(v.x + v.width / 2, v.y + v.height / 2);
    }

    /** Zoom keeping the content under {@code p} (component coords) in place. */
    public void zoomAt(Point p, double f) {
        JViewport vp = viewport();
        double old = scale, ns = Math.max(0.25, Math.min(3.0, scale * f));
        if (ns == old) {
            return;
        }
        Point pos = vp == null ? new Point() : vp.getViewPosition();
        double cx = p.x / old, cy = p.y / old;
        int sx = p.x - pos.x, sy = p.y - pos.y;
        scale = ns;
        setSize(getPreferredSize());
        revalidate();
        if (vp != null) {
            Dimension ext = vp.getExtentSize(), view = getPreferredSize();
            int nx = (int) Math.round(cx * ns - sx), ny = (int) Math.round(cy * ns - sy);
            nx = Math.max(0, Math.min(nx, Math.max(0, view.width - ext.width)));
            ny = Math.max(0, Math.min(ny, Math.max(0, view.height - ext.height)));
            vp.setViewPosition(new Point(nx, ny));
        }
        repaint();
    }

    // overlay buttons (bottom-right of the visible area): 0 = +, 1 = -, 2 = fit
    private Rectangle overlayRect(int id) {
        Rectangle v = getVisibleRect();
        int x = v.x + v.width - 50, y = v.y + v.height - 44 - (2 - id) * 38;
        return new Rectangle(x, y, 32, 32);
    }

    private int overlayAt(Point p) {
        for (int i = 0; i < 3; i++) {
            if (overlayRect(i).contains(p)) {
                return i;
            }
        }
        return -1;
    }

    private JViewport viewport() {
        return getParent() instanceof JViewport ? (JViewport) getParent() : null;
    }

    public void setWorkspace(Workspace w) {
        ws = w;
        selectedId = -1;
        rebuild();
    }

    public void setOnBlockClicked(IntConsumer c) {
        onBlockClicked = c;
    }

    /** Rebuild from the workspace (call after every change). */
    public void rebuild() {
        charts = Flowchart.build(ws);
        size = Flowchart.layout(charts, vertical);
        shapes = Flowchart.shapes(charts);
        revalidate();
        repaint();
    }

    public void setSelected(int id) {
        selectedId = id;
        repaint();
        for (Flowchart.Shape s : shapes) {
            if (s.blockId == id) {
                Rectangle r = new Rectangle((int) (s.x * scale) - 40, (int) (s.y * scale) - 40,
                        (int) (s.boxW * scale) + 80, (int) (s.h * scale) + 80);
                scrollRectToVisible(r);
                break;
            }
        }
    }

    public double getScale() {
        return scale;
    }

    public void setScale(double s) {
        zoomAt(center(), Math.max(0.25, Math.min(3.0, s)) / scale);
    }

    /**
     * Fit everything into view (never larger than 100%), choosing side-by-side
     * or stacked charts — whichever can be shown bigger.
     */
    public void fit() {
        JViewport vp = viewport();
        if (vp == null) {
            return;
        }
        double vw = vp.getExtentSize().width - 10, vh = vp.getExtentSize().height - 10;
        List<Flowchart.Chart> c = Flowchart.build(ws);
        double[] h = Flowchart.layout(c, false), v = Flowchart.layout(c, true);
        double sh = Math.min(vw / h[0], vh / h[1]), sv = Math.min(vw / v[0], vh / v[1]);
        // stacked charts scroll vertically nicely, so prefer them when width-limited
        double svWidth = vw / v[0];
        vertical = sv > sh || (svWidth >= 0.8 && svWidth > sh * 1.3);
        rebuild();
        setScale(Math.min(1.0, vertical && sv < 0.8 ? Math.min(1.0, svWidth) : Math.max(sh, sv)));
        vp.setViewPosition(new Point(0, 0));
    }

    public void setVertical(boolean v) {
        vertical = v;
        rebuild();
    }

    public boolean isEmpty() {
        return charts.isEmpty();
    }

    private Flowchart.Shape shapeAt(Point p) {
        double x = p.x / scale, y = p.y / scale;
        for (Flowchart.Shape s : shapes) {
            if (new Rectangle2D.Double(s.x, s.y, s.boxW, s.h).contains(x, y)) {
                return s;
            }
        }
        return null;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        Flowchart.Shape s = shapeAt(e.getPoint());
        if (s == null) {
            return null;
        }
        return s.full.length() > 30 || s.lines.size() > 1 ? s.full : Msg.t("fc.clickTip", "Click to select this block");
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension((int) Math.ceil(size[0] * scale), (int) Math.ceil(size[1] * scale));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        BlockRenderer.setup(g2);
        g2.setColor(Theme.BASE);
        g2.fillRect(0, 0, getWidth(), getHeight());
        if (charts.isEmpty()) {
            g2.setFont(Theme.UI_FONT.deriveFont(13f));
            g2.setColor(Theme.OVERLAY);
            String s = Msg.t("fc.empty", "Add setup() or loop() to see the flowchart");
            g2.drawString(s, 20, 40);
            g2.dispose();
            return;
        }
        Graphics2D gc = (Graphics2D) g2.create();
        gc.scale(scale, scale);
        Flowchart.paint(charts, new Flowchart.G2Pen(gc), Theme.DARK ? Flowchart.Palette.DARK : Flowchart.Palette.LIGHT, selectedId);
        gc.dispose();
        // overlay: zoom buttons + percentage
        String[] icons = {"zoom_in", "zoom_out", "zoom_fit"};
        for (int i = 0; i < 3; i++) {
            Rectangle r = overlayRect(i);
            g2.setColor(hoverOverlay == i ? Theme.SURFACE1 : Theme.alpha(Theme.SURFACE0, 220));
            g2.fillOval(r.x, r.y, r.width, r.height);
            g2.setColor(Theme.SURFACE2);
            g2.drawOval(r.x, r.y, r.width, r.height);
            ImageIcon ic = Icons.get(icons[i]);
            if (ic != null) {
                ic.paintIcon(this, g2, r.x + (r.width - ic.getIconWidth()) / 2, r.y + (r.height - ic.getIconHeight()) / 2);
            }
        }
        Rectangle v = getVisibleRect();
        g2.setColor(Theme.ink(90));
        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.drawString(Math.round(scale * 100) + "%", v.x + v.width - 92, v.y + v.height - 18);
        g2.dispose();
    }
}
