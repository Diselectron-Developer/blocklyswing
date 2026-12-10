/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

/**
 * Suggests variable names while typing in an expression field: type "te"
 * and "test   int" pops up under the caret. ↑/↓ choose, Enter or Tab
 * puts it in, Esc closes the list (a second Esc leaves the field as usual).
 * The list never takes the focus, so typing carries on normally.
 */
final class NameCompleter {

    private final JTextComponent field;
    private final Supplier<List<String[]>> names;
    private final DefaultListModel<String[]> model = new DefaultListModel<>();
    private final JList<String[]> list = new JList<>(model);
    private final JPopupMenu popup = new JPopupMenu();
    private boolean inserting;

    /** {@code names}: [name, type] pairs usable here, asked for each time (they can change). */
    static NameCompleter attach(JTextComponent field, Supplier<List<String[]>> names) {
        return new NameCompleter(field, names);
    }

    private NameCompleter(JTextComponent field, Supplier<List<String[]>> names) {
        this.field = field;
        this.names = names;
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFocusable(false);
        list.setBackground(Theme.CRUST);
        list.setForeground(Theme.TEXT);
        list.setSelectionBackground(Theme.SEL_BG);
        list.setSelectionForeground(Theme.SEL_FG);
        list.setCellRenderer((l, v, index, sel, focus) -> {
            JLabel lb = new JLabel("<html><b>" + esc(v[0]) + "</b>" + (v[1].isEmpty() ? ""
                    : "&nbsp;&nbsp;<span style='color:#" + hex(sel ? Theme.SEL_FG : Theme.OVERLAY) + "'>" + esc(v[1]) + "</span>") + "</html>");
            lb.setOpaque(true);
            lb.setBorder(new EmptyBorder(2, 6, 2, 10));
            lb.setFont(Theme.MONO_FONT);
            lb.setBackground(sel ? Theme.SEL_BG : Theme.CRUST);
            lb.setForeground(sel ? Theme.SEL_FG : Theme.TEXT);
            return lb;
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i >= 0) {
                    list.setSelectedIndex(i);
                    accept();
                }
            }
        });
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(null);
        sp.setFocusable(false);
        popup.setFocusable(false);
        popup.setBorder(javax.swing.BorderFactory.createLineBorder(Theme.SURFACE2));
        popup.add(sp);

        field.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                later();
            }

            public void removeUpdate(DocumentEvent e) {
                later();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        // before the field's own keys: Enter / Tab / Esc / arrows act on the list while it shows
        field.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (!popup.isVisible()) {
                    if (e.getKeyCode() == KeyEvent.VK_SPACE && e.isControlDown()) { // Ctrl+Space: show all
                        update(true);
                        e.consume();
                    }
                    return;
                }
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN:
                        move(1);
                        e.consume();
                        break;
                    case KeyEvent.VK_UP:
                        move(-1);
                        e.consume();
                        break;
                    case KeyEvent.VK_ENTER:
                    case KeyEvent.VK_TAB:
                        accept();
                        e.consume();
                        break;
                    case KeyEvent.VK_ESCAPE:
                        popup.setVisible(false);
                        e.consume();
                        break;
                    default:
                }
            }
        });
        field.setFocusTraversalKeysEnabled(false); // let Tab reach us
        field.addCaretListener(e -> {
            if (popup.isVisible() && !inserting) {
                later();
            }
        });
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                popup.setVisible(false);
            }
        });
    }

    boolean isShowing() {
        return popup.isVisible();
    }

    private void later() {
        if (!inserting) {
            SwingUtilities.invokeLater(() -> update(false));
        }
    }

    /** Show every name now (e.g. right after the field opens). */
    void showAll() {
        SwingUtilities.invokeLater(() -> update(true));
    }

    /** The name being typed just before the caret: [start, end], or null. A selection counts as the word. */
    private int[] word() {
        String t = field.getText();
        if (field.getSelectionStart() != field.getSelectionEnd()) {
            return new int[]{field.getSelectionStart(), field.getSelectionEnd()};
        }
        int end = Math.min(field.getCaretPosition(), t.length());
        int s = end;
        while (s > 0 && (Character.isLetterOrDigit(t.charAt(s - 1)) || t.charAt(s - 1) == '_')) {
            s--;
        }
        if (s == end && end > 0 && !Character.isWhitespace(t.charAt(end - 1)) && "([,!=<>+-*/%&|^?:~ ".indexOf(t.charAt(end - 1)) < 0) {
            return null;
        }
        if (s < end && Character.isDigit(t.charAt(s))) {
            return null; // a number
        }
        if (s > 0 && t.charAt(s - 1) == '.') {
            return null; // obj.member: not ours
        }
        if (inQuotes(t, s)) {
            return null;
        }
        return new int[]{s, end};
    }

    private static boolean inQuotes(String t, int pos) {
        boolean in = false;
        char q = 0;
        for (int i = 0; i < pos; i++) {
            char c = t.charAt(i);
            if (in) {
                if (c == '\\') {
                    i++;
                } else if (c == q) {
                    in = false;
                }
            } else if (c == '"' || c == '\'') {
                in = true;
                q = c;
            }
        }
        return in;
    }

    /** Show the names starting with what's typed ({@code all}: even with nothing typed). */
    void update(boolean all) {
        if (!field.isShowing()) {
            popup.setVisible(false);
            return;
        }
        int[] w = word();
        boolean selection = field.getSelectionStart() != field.getSelectionEnd();
        String prefix = w == null ? null : selection ? "" : field.getText().substring(w[0], w[1]);
        if (prefix == null || prefix.isEmpty() && !all) {
            popup.setVisible(false);
            return;
        }
        String low = prefix.toLowerCase();
        List<String[]> starts = new ArrayList<>(), contains = new ArrayList<>();
        for (String[] n : names.get()) {
            String nl = n[0].toLowerCase();
            if (n[0].equals(prefix)) {
                continue; // already typed in full
            }
            if (nl.startsWith(low)) {
                starts.add(n);
            } else if (low.length() >= 2 && nl.contains(low)) {
                contains.add(n);
            }
        }
        starts.addAll(contains);
        if (starts.isEmpty()) {
            popup.setVisible(false);
            return;
        }
        model.clear();
        for (int i = 0; i < starts.size() && i < 12; i++) {
            model.addElement(starts.get(i));
        }
        list.setSelectedIndex(0);
        list.setVisibleRowCount(Math.min(8, model.size()));
        try {
            java.awt.Rectangle r = field.modelToView(w[0]);
            Point at = r == null ? new Point(0, field.getHeight()) : new Point(r.x, field.getHeight());
            Dimension d = list.getPreferredScrollableViewportSize();
            popup.setPopupSize(Math.max(140, d.width + 24), d.height + 6);
            popup.show(field, at.x, at.y);
            field.requestFocusInWindow();
        } catch (BadLocationException | java.awt.IllegalComponentStateException ignored) {
        }
    }

    private void move(int d) {
        int n = model.size();
        if (n > 0) {
            int i = (list.getSelectedIndex() + d + n) % n;
            list.setSelectedIndex(i);
            list.ensureIndexIsVisible(i);
        }
    }

    private void accept() {
        String[] v = list.getSelectedValue();
        int[] w = word();
        popup.setVisible(false);
        if (v == null || w == null) {
            return;
        }
        inserting = true;
        try {
            field.getDocument().remove(w[0], w[1] - w[0]);
            field.getDocument().insertString(w[0], v[0], null);
            field.setCaretPosition(w[0] + v[0].length());
        } catch (BadLocationException ignored) {
        } finally {
            inserting = false;
        }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String hex(java.awt.Color c) {
        return String.format("%06x", c.getRGB() & 0xFFFFFF);
    }
}
