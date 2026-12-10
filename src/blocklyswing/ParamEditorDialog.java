/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modal editor for all of a block's parameters (double-click a block).
 * Single fields can also be edited in place on the canvas; both paths use
 * {@link #validate}.
 */
public class ParamEditorDialog extends JDialog {

    private boolean confirmed = false;
    private final List<JComponent> editors = new ArrayList<>(); // null = plugged socket

    private final Workspace ws;
    private final Board board;

    public ParamEditorDialog(Window owner, Block block, Workspace ws, Board board) {
        super(owner, Msg.t("dlg.edit", "Edit block"), ModalityType.APPLICATION_MODAL);
        this.ws = ws;
        this.board = board;
        this.editing = block;
        setResizable(false);
        Color accent = block.getColor();

        // ── Header ─────────────────────────────────────────────────────────
        JPanel header = new JPanel(new BorderLayout(10, 2));
        header.setBackground(Theme.DARK ? Theme.blend(accent, Theme.BASE, 0.25f) : Theme.blend(accent, Color.BLACK, 0.12f));
        header.setBorder(new EmptyBorder(12, 16, 12, 16));
        JLabel title = new JLabel(block.getDisplayLabel());
        title.setForeground(Color.WHITE);
        title.setFont(Theme.UI_BOLD.deriveFont(14f));
        JLabel cat = new JLabel(block.definition.category);
        cat.setForeground(new Color(255, 255, 255, 170));
        header.add(title, BorderLayout.CENTER);
        header.add(cat, BorderLayout.EAST);
        if (block.definition.tooltip != null) {
            JLabel tip = new JLabel(block.definition.tooltip);
            tip.setForeground(new Color(255, 255, 255, 190));
            header.add(tip, BorderLayout.SOUTH);
        }

        // ── Rows ───────────────────────────────────────────────────────────
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Theme.BASE);
        form.setBorder(new EmptyBorder(14, 18, 10, 18));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 4, 5, 4);
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.WEST;

        List<BlockDefinition.Param> params = block.params();
        if (params.isEmpty()) {
            JLabel none = new JLabel(Msg.t("dlg.none", "This block has no parameters."));
            none.setForeground(Theme.OVERLAY);
            form.add(none, gc);
        }
        for (int i = 0; i < params.size(); i++) {
            BlockDefinition.Param p = params.get(i);
            gc.gridx = 0;
            gc.gridy = i;
            gc.weightx = 0;
            JLabel lbl = new JLabel(toDisplayLabel(p.label));
            lbl.setForeground(Theme.SUBTEXT);
            lbl.setBorder(new EmptyBorder(0, 0, 0, 12));
            form.add(lbl, gc);

            gc.gridx = 1;
            gc.weightx = 1;
            Block plugged = block.inputs.get(p.name);
            if (plugged != null) {
                JLabel pl = new JLabel(plugged.getDisplayLabel(), SymbolIcon.PLAY, SwingConstants.LEFT);
                pl.setForeground(plugged.getColor().brighter());
                pl.setToolTipText(Msg.t("dlg.plugged", "A block is plugged in here — drag it out on the canvas to type a value"));
                pl.setPreferredSize(new Dimension(220, 28));
                form.add(pl, gc);
                editors.add(null);
            } else {
                JComponent ed = buildEditor(p, block.paramValues.get(p.name));
                ed.setPreferredSize(new Dimension(220, 28));
                form.add(ed, gc);
                editors.add(ed);
            }
            gc.gridx = 2;
            gc.weightx = 0;
            JLabel type = new JLabel(p.type);
            type.setForeground(Theme.SURFACE2);
            type.setFont(Theme.UI_FONT.deriveFont(11f));
            form.add(type, gc);
        }

        // ── Buttons ────────────────────────────────────────────────────────
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        buttons.setBackground(Theme.MANTLE);
        buttons.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.SURFACE0));
        JButton cancel = Theme.button(Msg.t("btn.cancel", "Cancel"), null, null);
        JButton ok = Theme.button(Msg.t("btn.apply", "Apply"), accent, null);
        buttons.add(cancel);
        buttons.add(ok);

        setLayout(new BorderLayout());
        add(header, BorderLayout.NORTH);
        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        pack();
        setMinimumSize(new Dimension(380, getHeight()));
        setLocationRelativeTo(owner);

        ok.addActionListener(e -> {
            if (applyValues(block)) {
                confirmed = true;
                dispose();
            }
        });
        cancel.addActionListener(e -> dispose());
        getRootPane().setDefaultButton(ok);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    // ── Editors ───────────────────────────────────────────────────────────────
    private Block editing;

    private JComponent buildEditor(BlockDefinition.Param p, String current) {
        List<String> choices = null;
        boolean editable = false;
        switch (p.type) {
            case "dropdown":
                choices = p.options;
                break;
            case "variable": {
                choices = ws != null ? new ArrayList<>(ws.variableNames()) : new ArrayList<String>();
                if (editing != null) {
                    for (String v : Workspace.scopeNames(editing)) {
                        if (!choices.contains(v)) {
                            choices.add(v);
                        }
                    }
                }
                break;
            }
            case "function":
                choices = ws != null ? ws.functionNames() : new ArrayList<String>();
                break;
            case "pin":
                if (board != null && !board.pins(p.pinKind).isEmpty()) {
                    choices = board.pins(p.pinKind);
                    editable = true;
                }
                break;
            case "checkbox": {
                JCheckBox cb = new JCheckBox("", "true".equals(current));
                cb.setOpaque(false);
                return cb;
            }
            case "colour": {
                final JTextField tf = new JTextField(current, 10);
                tf.setFont(Theme.MONO_FONT.deriveFont(12f));
                tf.setBackground(BlockRenderer.parseColour(current));
                tf.setForeground(Theme.luminance(tf.getBackground()) > 0.55 ? Color.BLACK : Color.WHITE);
                tf.setEditable(false);
                tf.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                tf.addMouseListener(new java.awt.event.MouseAdapter() {
                    public void mouseClicked(java.awt.event.MouseEvent e) {
                        Color c = JColorChooser.showDialog(tf, Msg.t("colour.pick", "Pick a colour"),
                                BlockRenderer.parseColour(tf.getText()));
                        if (c != null) {
                            tf.setText(String.format("0x%06X", c.getRGB() & 0xFFFFFF));
                            tf.setBackground(c);
                            tf.setForeground(Theme.luminance(c) > 0.55 ? Color.BLACK : Color.WHITE);
                        }
                    }
                });
                return tf;
            }
            default:
                break;
        }
        if (choices != null) {
            JComboBox<String> cb = new JComboBox<>(choices.toArray(new String[0]));
            cb.setEditable(editable);
            boolean found = false;
            for (int j = 0; j < choices.size(); j++) {
                String o = choices.get(j);
                if (BlockDefinition.optionValue(o).equals(current) || o.equals(current)) {
                    cb.setSelectedIndex(j);
                    found = true;
                    break;
                }
            }
            if (!found && current != null && !current.isEmpty()) {
                if (editable) {
                    cb.setSelectedItem(current);
                } else {
                    cb.insertItemAt(current, 0);
                    cb.setSelectedIndex(0);
                }
            }
            return cb;
        }
        JTextField tf = new JTextField(current, 16);
        tf.setFont(Theme.MONO_FONT.deriveFont(12f));
        switch (p.type) {
            case "number":
                filter(tf, "[0-9.\\-]*");
                break;
            case "pin":
            case "text":
                filter(tf, "[a-zA-Z0-9_]*");
                break;
            default:
                break;
        }
        return tf;
    }

    private static void filter(JTextField tf, final String regex) {
        ((AbstractDocument) tf.getDocument()).setDocumentFilter(new DocumentFilter() {
            public void insertString(FilterBypass fb, int off, String s, AttributeSet a)
                    throws BadLocationException {
                if (s == null || s.matches(regex)) {
                    super.insertString(fb, off, s, a);
                }
            }

            public void replace(FilterBypass fb, int off, int len, String s, AttributeSet a)
                    throws BadLocationException {
                if (s == null || s.matches(regex)) {
                    super.replace(fb, off, len, s, a);
                }
            }
        });
    }

    /** @return an error message, or null if {@code v} is valid for {@code p}. */
    public static String validate(BlockDefinition.Param p, String v) {
        String name = toDisplayLabel(p.label);
        if ("dropdown".equals(p.type) || "checkbox".equals(p.type) || "free".equals(p.type)
                || "string".equals(p.type)) {
            return null;
        }
        if ("colour".equals(p.type)) {
            return v != null && v.matches("(?i)0x[0-9a-f]{6}") ? null : name + " " + Msg.t("err.colour", "must look like 0xRRGGBB");
        }
        if ("variable".equals(p.type) || "function".equals(p.type)) {
            return v == null || v.trim().isEmpty() ? name + " " + Msg.t("err.choose", "— choose one") : null;
        }
        if (v == null || v.trim().isEmpty()) {
            return name + " cannot be empty";
        }
        switch (p.type) {
            case "number":
                try {
                    Double.parseDouble(v);
                    return null;
                } catch (NumberFormatException e) {
                    return name + " must be a number";
                }
            case "pin":
                return v.matches("[A-Za-z0-9_]+") ? null : name + ": use 13, A0, LED_BUILTIN…";
            case "text":
                if (!v.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                    return name + " must be a name (letters, digits, _; not starting with a digit)";
                }
                return null;
            default:
                return null;
        }
    }

    private boolean applyValues(Block block) {
        List<BlockDefinition.Param> params = block.params();
        Map<String, String> pending = new LinkedHashMap<>();
        for (int i = 0; i < params.size(); i++) {
            BlockDefinition.Param p = params.get(i);
            JComponent ed = editors.get(i);
            if (ed == null) {
                continue; // plugged socket
            }
            String val;
            if (ed instanceof JComboBox) {
                JComboBox<?> cb = (JComboBox<?>) ed;
                Object s = cb.isEditable() ? cb.getEditor().getItem() : cb.getSelectedItem();
                val = s != null ? BlockDefinition.optionValue(s.toString().trim()) : p.defaultVal;
            } else if (ed instanceof JCheckBox) {
                val = ((JCheckBox) ed).isSelected() ? "true" : "false";
            } else {
                val = ((JTextField) ed).getText();
                if (!"string".equals(p.type) && !"free".equals(p.type)) {
                    val = val.trim();
                }
            }
            String err = validate(p, val);
            if (err != null) {
                JOptionPane.showMessageDialog(this, err + ".", "Invalid value", JOptionPane.WARNING_MESSAGE);
                ed.requestFocusInWindow();
                if (ed instanceof JTextField) {
                    ((JTextField) ed).selectAll();
                }
                return false;
            }
            pending.put(p.name, val);
        }
        block.paramValues.putAll(pending); // only once everything is valid
        return true;
    }

    /** "myVar" → "My Var" */
    static String toDisplayLabel(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(Character.toUpperCase(name.charAt(0)));
        for (int i = 1; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isUpperCase(c) && !Character.isUpperCase(name.charAt(i - 1))) {
                sb.append(' ');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public static boolean show(Window parent, Block block) {
        return show(parent, block, null, null);
    }

    public static boolean show(Window parent, Block block, Workspace ws, Board board) {
        if (block.params().isEmpty()) {
            return false;
        }
        ParamEditorDialog dlg = new ParamEditorDialog(parent, block, ws, board);
        dlg.setVisible(true);
        return dlg.isConfirmed();
    }
}
