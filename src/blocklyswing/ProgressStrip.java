/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;

/**
 * A slim themed progress bar with its text inside ("Compiling core… 63%").
 * {@link #set} may be called from any thread; {@link #tick} (UI thread,
 * from a timer) shows the latest value and moves the bar when the percentage
 * isn't known.
 */
final class ProgressStrip extends JComponent {

    static final int HIDDEN = 0, RUNNING = 1, OK = 2, FAILED = 3;

    private volatile String nextText = "";
    private volatile int nextPct;
    private volatile int nextState = HIDDEN;
    private volatile boolean dirty;

    private String text = "";
    private int pct;
    private int state = HIDDEN;
    private int frame;
    private long endedAt;

    ProgressStrip() {
        setFont(Theme.UI_FONT.deriveFont(11f));
        setToolTipText(null);
    }

    void set(String text, int percent, int state) {
        nextText = text == null ? "" : text;
        nextPct = percent;
        nextState = state;
        dirty = true;
    }

    /** Called every ~60 ms on the UI thread. */
    void tick() {
        if (dirty) {
            dirty = false;
            text = nextText;
            pct = nextPct;
            int was = state;
            state = nextState;
            if (state == OK || state == FAILED) {
                endedAt = System.currentTimeMillis();
            }
            if ((state != HIDDEN) != (was != HIDDEN)) {
                setVisible(state != HIDDEN);
                if (getParent() != null) {
                    getParent().revalidate();
                }
            }
            repaint();
        } else if (state == RUNNING && pct < 0) {
            frame++;
            repaint();
        } else if ((state == OK || state == FAILED) && System.currentTimeMillis() - endedAt > (state == OK ? 2500 : 5000)) {
            state = HIDDEN;
            setVisible(false);
        }
    }

    String text() {
        return text + (state == RUNNING && pct >= 0 ? "  " + pct + "%" : "");
    }

    int percent() {
        return pct;
    }

    /** Black or white, whichever reads better on {@code c}. */
    static java.awt.Color onColour(java.awt.Color c) {
        double lum = 0.2126 * c.getRed() + 0.7152 * c.getGreen() + 0.0722 * c.getBlue();
        return lum > 140 ? new java.awt.Color(0x11111b) : java.awt.Color.WHITE;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(260, 18);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight(), r = h;
        g.setColor(Theme.SURFACE0);
        g.fillRoundRect(0, 0, w, h, r, r);
        java.awt.Color fill = state == OK ? Theme.GREEN : state == FAILED ? Theme.RED : Theme.BLUE;
        int fx = 0, fw = 0;
        if (state == RUNNING && pct < 0) { // unknown: a segment sliding back and forth
            int seg = w / 4;
            int span = w - seg;
            int t = (frame * 6) % (2 * span);
            fx = t < span ? t : 2 * span - t;
            fw = seg;
        } else if (pct > 0) {
            fw = Math.max(h, w * Math.min(100, pct) / 100);
        }
        g.setColor(fill);
        if (fw > 0) {
            g.fillRoundRect(fx, 0, fw, h, r, r);
        }
        String s = text();
        g.setFont(Theme.fontFor(getFont(), s));
        FontMetrics fm = g.getFontMetrics();
        int tx = (w - fm.stringWidth(s)) / 2, ty = (h - fm.getHeight()) / 2 + fm.getAscent();
        // text in a colour that reads on the track, and in one that reads on the filled part
        g.setColor(Theme.TEXT);
        g.drawString(s, tx, ty);
        if (fw > 0) {
            Graphics2D f = (Graphics2D) g.create();
            f.clipRect(fx, 0, fw, h);
            f.setColor(onColour(fill));
            f.drawString(s, tx, ty);
            f.dispose();
        }
        g.dispose();
    }
}
