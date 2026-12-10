/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

/**
 * File → Save as Example…: where it goes (folder = the submenu, file name),
 * and its title and description in English, Sinhala and Tamil. Sets
 * {@link #result} to the file to write, or leaves it null when cancelled.
 */
final class ExampleDialog extends JDialog {

    static final String[] LANGS = {"en", "si", "ta"};
    private static final String[] SAMPLE = {"Example", "උදාහරණ", "உதாரணம்"};

    File result;
    final Map<String, String> titles = new LinkedHashMap<>(), descriptions = new LinkedHashMap<>();

    private final File dir;
    private final JComboBox<String> folder = new JComboBox<>();
    private final JTextField name = new JTextField(24);
    private final JTextField[] title = new JTextField[3];
    private final JTextArea[] desc = new JTextArea[3];

    ExampleDialog(Window owner, File dir, String board, Examples.Example from, String fileName) {
        super(owner, Msg.t("ex.dlgTitle", "Save as Example"), ModalityType.APPLICATION_MODAL);
        this.dir = dir;
        folder.setEditable(true);
        for (String f : Examples.load(dir, null).keySet()) {
            folder.addItem(f);
        }
        String myFolder = Msg.t("ex.myFolder", "My examples");
        if (((javax.swing.DefaultComboBoxModel<String>) folder.getModel()).getIndexOf(myFolder) < 0) {
            folder.addItem(myFolder);
        }
        // a built-in example can't be replaced: start from a copy in your own folder
        boolean own = from != null && !from.builtin;
        folder.setSelectedItem(own ? from.folder : myFolder);
        String base = from != null ? from.file.getName().replaceAll("\\.bsw$", "") : fileName.replaceAll("[^A-Za-z0-9_-]+", "_");
        name.setText(from != null && from.builtin ? base + "_mine" : base);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 14, 6, 14));
        int r = 0;
        row(form, r++, Msg.t("ex.folder", "Menu (folder)"), folder,
                Msg.t("ex.folderTip", "The submenu under File → Examples. A number in front (\"05 Motors\") only sets the order."));
        row(form, r++, Msg.t("ex.file", "File name"), name, Msg.t("ex.fileTip", "Letters, numbers, _ and -"));
        JLabel b = new JLabel(board);
        row(form, r++, Msg.t("ex.board", "Board"), b, Msg.t("ex.boardTip", "The example opens with this board, as the sketch is now"));
        String[] langName = {"English", "සිංහල", "தமிழ்"};
        for (int i = 0; i < 3; i++) {
            Font f = Theme.fontFor(Theme.UI_FONT, SAMPLE[i]);
            title[i] = new JTextField(30);
            title[i].setFont(f);
            desc[i] = new JTextArea(2, 30);
            desc[i].setLineWrap(true);
            desc[i].setWrapStyleWord(true);
            desc[i].setFont(f);
            if (from != null) {
                title[i].setText(nz(from.title.get(LANGS[i])));
                desc[i].setText(nz(from.description.get(LANGS[i])));
            }
            JLabel head = new JLabel(langName[i]);
            head.setFont(Theme.fontFor(Theme.UI_BOLD, langName[i]));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = r++;
            c.gridwidth = 2;
            c.anchor = GridBagConstraints.WEST;
            c.insets = new Insets(10, 0, 2, 0);
            form.add(head, c);
            row(form, r++, Msg.t("ex.title", "Title"), title[i], i == 0 ? Msg.t("ex.titleTip", "Shown in the menu") : null);
            JScrollPane sp = new JScrollPane(desc[i]);
            sp.setPreferredSize(new Dimension(360, 48));
            row(form, r++, Msg.t("ex.desc", "Description"), sp, i == 0 ? Msg.t("ex.descTip", "What it does and how to wire it; shown as a tooltip and above the sketch") : null);
        }
        JLabel note = new JLabel(Msg.t("ex.note", "Sinhala and Tamil may be left empty: English is shown instead."));
        note.setForeground(Theme.SUBTEXT);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = r;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(8, 0, 0, 0);
        form.add(note, c);

        JButton ok = Theme.button(Msg.t("ex.save", "Save example"), null, null);
        JButton cancel = Theme.button(Msg.t("dlg.cancel", "Cancel"), null, null);
        ok.addActionListener(e -> ok());
        cancel.addActionListener(e -> dispose());
        JPanel bb = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bb.add(ok);
        bb.add(cancel);
        getContentPane().add(form, BorderLayout.CENTER);
        getContentPane().add(bb, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(ok);
        getRootPane().registerKeyboardAction(e -> dispose(), javax.swing.KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        pack();
        setLocationRelativeTo(owner);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static void row(JPanel p, int r, String label, JComponent field, String tip) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = r;
        c.anchor = GridBagConstraints.NORTHWEST;
        c.insets = new Insets(3, 0, 3, 10);
        JLabel l = new JLabel(label);
        l.setFont(Theme.fontFor(Theme.UI_FONT, label));
        p.add(l, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(3, 0, 3, 0);
        p.add(field, c);
        if (tip != null) {
            field.setToolTipText(tip);
            l.setToolTipText(tip);
        }
    }

    private static final String SAFE = "[^\\\\/:*?\"<>|]+";

    private void ok() {
        String f = String.valueOf(folder.getEditor().getItem()).trim();
        String n = name.getText().trim().replaceAll("\\.bsw$", "");
        if (f.isEmpty() || !f.matches(SAFE) || f.startsWith(".")) {
            JOptionPane.showMessageDialog(this, Msg.t("ex.badFolder", "Give the menu (folder) a name without \\ / : * ? \" < > |."));
            return;
        }
        if (!n.matches("[A-Za-z0-9_-]+")) {
            JOptionPane.showMessageDialog(this, Msg.t("ex.badFile", "Use letters, numbers, _ and - for the file name."));
            return;
        }
        if (title[0].getText().trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, Msg.t("ex.needTitle", "Give it an English title (it's shown when the others are empty)."));
            return;
        }
        for (int i = 0; i < 3; i++) {
            String t = title[i].getText().trim(), d = desc[i].getText().trim();
            if (!t.isEmpty()) {
                titles.put(LANGS[i], t);
            }
            if (!d.isEmpty()) {
                descriptions.put(LANGS[i], d);
            }
        }
        result = new File(new File(dir, f), n + ".bsw");
        dispose();
    }
}
