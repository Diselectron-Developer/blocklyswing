/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import javax.swing.text.JTextComponent;
import javax.swing.text.Position;
import javax.swing.text.View;

/**
 * A search bar for a read-only text view (the Output log, the Serial
 * Monitor): every match is marked, the current one with a frame, Enter / F3
 * goes to the next, Shift+Enter / Shift+F3 to the previous, Esc closes.
 * Matches are found again as text arrives.
 */
final class FindBar extends JPanel {

    /** More matches than this are counted but not all marked (keeps painting fast). */
    static final int MAX_MARKS = 2000;

    private final JTextComponent target;
    private final JTextField field = new JTextField(18);
    private final JCheckBox matchCase = new JCheckBox(Msg.t("fb.case", "Match case"));
    private final JLabel count = new JLabel();
    private final List<int[]> matches = new ArrayList<>();
    private final List<Object> marks = new ArrayList<>();
    private Object currentMark;
    private int current = -1;
    private final Timer refresh;

    /** Translucent fill (and for the current match a frame): the text keeps its own colour, so it stays readable. */
    static final class Mark extends DefaultHighlighter.DefaultHighlightPainter {
        private final boolean frame;

        Mark(Color c, boolean frame) {
            super(c);
            this.frame = frame;
        }

        @Override
        public Shape paintLayer(Graphics g, int p0, int p1, Shape bounds, JTextComponent c, View view) {
            try {
                Shape s = view.modelToView(p0, Position.Bias.Forward, p1, Position.Bias.Backward, bounds);
                Rectangle r = s instanceof Rectangle ? (Rectangle) s : s.getBounds();
                Graphics2D g2 = (Graphics2D) g;
                Color base = getColor();
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), frame ? 90 : 70));
                g2.fillRect(r.x, r.y, Math.max(r.width, 2), r.height);
                if (frame) {
                    g2.setColor(base);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawRect(r.x, r.y, Math.max(r.width, 2) - 1, r.height - 1);
                }
                return r;
            } catch (BadLocationException e) {
                return null;
            }
        }
    }

    FindBar(JTextComponent target) {
        super(new BorderLayout());
        this.target = target;
        setBackground(Theme.MANTLE);
        setBorder(new EmptyBorder(2, 6, 2, 6));
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row.setOpaque(false);
        JLabel lbl = new JLabel(Msg.t("fb.find", "Find:"));
        lbl.setForeground(Theme.TEXT);
        row.add(lbl);
        row.add(field);
        JButton prev = Theme.button("▲", null, Msg.t("fb.prevTip", "Previous match (Shift+Enter, Shift+F3)"));
        JButton next = Theme.button("▼", null, Msg.t("fb.nextTip", "Next match (Enter, F3)"));
        prev.addActionListener(e -> step(-1));
        next.addActionListener(e -> step(1));
        row.add(prev);
        row.add(next);
        matchCase.setOpaque(false);
        matchCase.setForeground(Theme.TEXT);
        matchCase.addActionListener(e -> search(true));
        row.add(matchCase);
        count.setForeground(Theme.SUBTEXT);
        row.add(count);
        add(row, BorderLayout.CENTER);
        JButton close = Theme.button("×", null, Msg.t("fb.closeTip", "Close (Esc)"));
        close.addActionListener(e -> close());
        JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
        east.setOpaque(false);
        east.add(close);
        add(east, BorderLayout.EAST);

        field.addActionListener(e -> step((e.getModifiers() & java.awt.event.ActionEvent.SHIFT_MASK) != 0 ? -1 : 1));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), () -> step(-1));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::close);
        bind(this, KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), () -> step(1));
        bind(this, KeyStroke.getKeyStroke(KeyEvent.VK_F3, KeyEvent.SHIFT_DOWN_MASK), () -> step(-1));
        field.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                search(true);
            }

            public void removeUpdate(DocumentEvent e) {
                search(true);
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        // new text in the log: find again shortly (batched, so a flood costs little)
        refresh = new Timer(200, e -> search(false));
        refresh.setRepeats(false);
        target.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                later();
            }

            public void removeUpdate(DocumentEvent e) {
                later();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        target.addPropertyChangeListener("document", e -> later()); // setText on a JTextPane may swap documents
        setVisible(false);
    }

    private void later() {
        if (isVisible() && !field.getText().isEmpty()) {
            refresh.restart();
        }
    }

    private static void bind(JComponent c, KeyStroke ks, Runnable r) {
        String id = "fb-" + ks;
        c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(ks, id);
        c.getActionMap().put(id, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                r.run();
            }
        });
    }

    /** Show the bar with the selected text (if any) and focus it. */
    void open() {
        String sel = target.getSelectedText();
        if (sel != null && !sel.isEmpty() && sel.indexOf('\n') < 0) {
            field.setText(sel);
        }
        setVisible(true);
        if (getParent() != null) {
            getParent().revalidate();
        }
        field.requestFocusInWindow();
        field.selectAll();
        search(true);
    }

    void close() {
        clearMarks();
        matches.clear();
        current = -1;
        setVisible(false);
        if (getParent() != null) {
            getParent().revalidate();
        }
        target.requestFocusInWindow();
    }

    /** Find all matches. {@code jump}: go to the first one after the view's top (else keep the current one). */
    void search(boolean jump) {
        int keepAt = current >= 0 && current < matches.size() ? matches.get(current)[0] : -1;
        clearMarks();
        matches.clear();
        current = -1;
        String q = field.getText();
        if (q.isEmpty()) {
            count.setText("");
            return;
        }
        String text;
        try {
            text = target.getDocument().getText(0, target.getDocument().getLength());
        } catch (BadLocationException e) {
            return;
        }
        int n = find(text, q, matchCase.isSelected(), matches);
        Highlighter h = target.getHighlighter();
        Mark all = new Mark(Theme.YELLOW, false);
        for (int i = 0; i < matches.size() && i < MAX_MARKS; i++) {
            try {
                marks.add(h.addHighlight(matches.get(i)[0], matches.get(i)[1], all));
            } catch (BadLocationException ignored) {
            }
        }
        if (matches.isEmpty()) {
            count.setText(Msg.t("fb.none", "No matches"));
            count.setForeground(Theme.RED);
            return;
        }
        count.setForeground(Theme.SUBTEXT);
        // the current match: the one we were on, else the first one at or after the caret
        int from = keepAt >= 0 && !jump ? keepAt : target.getCaretPosition();
        current = 0;
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i)[0] >= from) {
                current = i;
                break;
            }
        }
        showCurrent(jump);
        updateCount(n);
    }

    /**
     * All places {@code q} occurs in {@code text} (case-insensitive unless
     * {@code matchCase}), as [start, end] into {@code out}. Returns how many.
     */
    static int find(String text, String q, boolean matchCase, List<int[]> out) {
        if (q.isEmpty()) {
            return 0;
        }
        String t = matchCase ? text : text.toLowerCase(java.util.Locale.ROOT);
        String s = matchCase ? q : q.toLowerCase(java.util.Locale.ROOT);
        if (t.length() != text.length()) { // (lower-casing changed lengths: search the original)
            t = text;
            s = q;
        }
        int n = 0;
        for (int i = t.indexOf(s); i >= 0; i = t.indexOf(s, i + Math.max(1, s.length()))) {
            out.add(new int[]{i, i + q.length()});
            n++;
        }
        return n;
    }

    private void updateCount(int n) {
        count.setText(Msg.f("fb.count", "{0} of {1}", current + 1, n));
    }

    private void step(int dir) {
        if (matches.isEmpty()) {
            search(true);
            return;
        }
        current = (current + dir + matches.size()) % matches.size();
        showCurrent(true);
        updateCount(matches.size());
    }

    private void showCurrent(boolean scroll) {
        Highlighter h = target.getHighlighter();
        if (currentMark != null) {
            h.removeHighlight(currentMark);
            currentMark = null;
        }
        if (current < 0 || current >= matches.size()) {
            return;
        }
        int[] m = matches.get(current);
        try {
            currentMark = h.addHighlight(m[0], m[1], new Mark(Theme.YELLOW, true));
            if (scroll) {
                target.setCaretPosition(m[0]);
                Rectangle r = target.modelToView(m[0]);
                if (r != null) {
                    r.grow(0, r.height * 2);
                    target.scrollRectToVisible(r);
                }
            }
        } catch (BadLocationException | IllegalArgumentException ignored) {
        }
        target.repaint(); // (scrolling copies pixels: make sure old frames are gone)
    }

    private void clearMarks() {
        Highlighter h = target.getHighlighter();
        for (Object o : marks) {
            h.removeHighlight(o);
        }
        marks.clear();
        if (currentMark != null) {
            h.removeHighlight(currentMark);
            currentMark = null;
        }
    }

    boolean isOpen() {
        return isVisible();
    }
}
