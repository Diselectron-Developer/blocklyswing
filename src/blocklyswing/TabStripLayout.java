/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;

/**
 * Sketch tabs in one row: the tabs, then the "+" button, and on the right a
 * "»" button that lists every tab. When the tabs don't all fit, the row shows
 * a run of them that always includes the active one (the others are hidden
 * until you move to them) and the » button appears.
 *
 * <p>The container's children must be: the tabs, then "+", then "»".
 */
final class TabStripLayout implements LayoutManager {

    private static final int GAP = 2;
    /** Index of the active tab (set before each layout). */
    int active;
    /** How many tabs are hidden after the last layout (0 = all fit). */
    int hidden;
    private int first;

    @Override
    public void addLayoutComponent(String name, Component comp) {
    }

    @Override
    public void removeLayoutComponent(Component comp) {
    }

    @Override
    public Dimension preferredLayoutSize(Container parent) {
        int h = 0, w = 0;
        for (Component c : parent.getComponents()) {
            Dimension d = c.getPreferredSize();
            h = Math.max(h, d.height);
            w += d.width + GAP;
        }
        Insets in = parent.getInsets();
        return new Dimension(w + in.left + in.right, h + in.top + in.bottom);
    }

    @Override
    public Dimension minimumLayoutSize(Container parent) {
        Dimension d = preferredLayoutSize(parent);
        return new Dimension(0, d.height);
    }

    @Override
    public void layoutContainer(Container parent) {
        Component[] cs = parent.getComponents();
        int n = cs.length - 2; // tabs
        if (n < 0) {
            return;
        }
        Component plus = cs[n], more = cs[n + 1];
        Insets in = parent.getInsets();
        int h = parent.getHeight() - in.top - in.bottom, x0 = in.left, avail = parent.getWidth() - in.left - in.right;
        int[] w = new int[n];
        int sum = 0;
        for (int i = 0; i < n; i++) {
            w[i] = cs[i].getPreferredSize().width;
            sum += w[i] + GAP;
        }
        int pw = plus.getPreferredSize().width, mw = more.getPreferredSize().width;
        int act = Math.max(0, Math.min(active, n - 1));
        int from = 0, to = n; // [from, to) shown
        if (sum + pw > avail && n > 0) {
            int room = avail - pw - mw - 2 * GAP;
            first = Math.min(Math.max(0, first), n - 1);
            if (act < first) {
                first = act;
            }
            // grow from 'first' while it fits; if the active tab didn't make it, move along
            while (true) {
                int used = 0, k = first;
                while (k < n && used + w[k] + GAP <= room) {
                    used += w[k] + GAP;
                    k++;
                }
                if (k == first) {
                    k = first + 1; // at least one tab, even if it's too wide
                }
                if (act < k || first >= act) {
                    from = first;
                    to = k;
                    break;
                }
                first++;
            }
            // fill any room left at the end with earlier tabs
            int used = 0;
            for (int i = from; i < to; i++) {
                used += w[i] + GAP;
            }
            while (from > 0 && used + w[from - 1] + GAP <= room) {
                from--;
                used += w[from] + GAP;
            }
            first = from;
        }
        int x = x0;
        for (int i = 0; i < n; i++) {
            if (i >= from && i < to) {
                Dimension d = cs[i].getPreferredSize();
                cs[i].setBounds(x, in.top + h - d.height, Math.min(w[i], Math.max(40, avail - pw - mw - 2 * GAP)), d.height);
                x += w[i] + GAP;
                cs[i].setVisible(true);
            } else {
                cs[i].setVisible(false);
            }
        }
        hidden = n - (to - from);
        Dimension pd = plus.getPreferredSize();
        plus.setBounds(x, in.top + (h - pd.height) / 2, pw, pd.height);
        Dimension md = more.getPreferredSize();
        more.setVisible(hidden > 0);
        more.setBounds(x0 + avail - mw, in.top + (h - md.height) / 2, mw, md.height);
    }
}
