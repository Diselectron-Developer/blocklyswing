/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Rectangle2D;

/**
 * Wraps the canvas with real scroll bars. The canvas pans/zooms itself; the
 * bars mirror its view over the content's bounds (plus some margin), and
 * dragging a bar pans the canvas.
 */
public class CanvasPane extends JPanel {

    private final BlockCanvas canvas;
    private final JScrollBar h = new JScrollBar(JScrollBar.HORIZONTAL);
    private final JScrollBar v = new JScrollBar(JScrollBar.VERTICAL);
    private boolean syncing;

    public CanvasPane(BlockCanvas canvas) {
        super(new BorderLayout());
        this.canvas = canvas;
        setBackground(Theme.BASE);
        add(canvas, BorderLayout.CENTER);
        add(v, BorderLayout.EAST);
        JPanel south = new JPanel(new BorderLayout());
        south.setBackground(Theme.BASE);
        south.add(h, BorderLayout.CENTER);
        JComponent corner = new JComponent() {
            public Dimension getPreferredSize() {
                return new Dimension(v.getPreferredSize().width, 0);
            }
        };
        south.add(corner, BorderLayout.EAST);
        add(south, BorderLayout.SOUTH);
        h.setUnitIncrement(24);
        v.setUnitIncrement(24);
        h.setBlockIncrement(200);
        v.setBlockIncrement(200);

        h.addAdjustmentListener(e -> {
            if (!syncing) {
                canvas.setTranslate(-h.getValue(), canvas.getTranslateY());
            }
        });
        v.addAdjustmentListener(e -> {
            if (!syncing) {
                canvas.setTranslate(canvas.getTranslateX(), -v.getValue());
            }
        });
        canvas.addComponentListener(new ComponentAdapter() {
            public void componentResized(ComponentEvent e) {
                sync();
            }
        });
    }

    /** Update the bars from the canvas view (call on view/content changes). */
    public void sync() {
        int w = canvas.getWidth(), hgt = canvas.getHeight();
        if (w <= 0 || hgt <= 0) {
            return;
        }
        double s = canvas.getScale();
        double tx = canvas.getTranslateX(), ty = canvas.getTranslateY();
        Rectangle2D b = canvas.contentBounds();
        double bx0, by0, bx1, by1;
        if (b == null) {
            bx0 = by0 = 0;
            bx1 = by1 = 0;
        } else {
            bx0 = b.getX() * s;
            by0 = b.getY() * s;
            bx1 = (b.getX() + b.getWidth()) * s;
            by1 = (b.getY() + b.getHeight()) * s;
        }
        int padX = w / 2, padY = hgt / 2;
        int minX = (int) Math.floor(Math.min(bx0 - padX, -tx));
        int maxX = (int) Math.ceil(Math.max(bx1 + padX, -tx + w));
        int minY = (int) Math.floor(Math.min(by0 - padY, -ty));
        int maxY = (int) Math.ceil(Math.max(by1 + padY, -ty + hgt));
        syncing = true;
        h.setValues((int) Math.round(-tx), w, minX, maxX);
        v.setValues((int) Math.round(-ty), hgt, minY, maxY);
        syncing = false;
    }
}
