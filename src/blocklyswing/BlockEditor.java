/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultCellEditor;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Icon;
import javax.swing.JTextPane;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/**
 * Tools to make your own blocks: a list of all blocks (built-in ones are
 * locked but can be duplicated), a form for every part of a block (fields,
 * code, slots, growing branches), a live preview of the block and the code
 * it makes, and checks. Your blocks live in the library
 * (data/blocks/library.json, signed) and are copied into the .bsw files that
 * use them.
 */
final class BlockEditor extends JFrame {

    private final MainWindow main;
    private final List<Board> boards;

    // ── list ──
    private final JTextField search = new JTextField();
    private final DefaultListModel<Object> listModel = new DefaultListModel<>();
    private final JList<Object> list = new JList<>(listModel);

    /** One block in the list (a String in the list is a category heading). */
    static final class Entry {
        final String type, label, category;
        final boolean builtin;

        Entry(String type, String label, String category, boolean builtin) {
            this.type = type;
            this.label = label;
            this.category = category;
            this.builtin = builtin;
        }
    }

    // ── form ──
    private final JTextField fType = new JTextField(16), fLabel = new JTextField(24), fTooltip = new JTextField(24),
            fLibraries = new JTextField(24);
    private final JComboBox<String> fCategory = new JComboBox<>();
    private final JComboBox<String> fShape = new JComboBox<>(new String[]{"statement", "expression", "hat", "terminal"});
    private final JComboBox<String> fOutput = new JComboBox<>(new String[]{"", "Number", "Boolean", "String"});
    private final JButton fColour = new JButton();
    private Color ownColour;
    private final JCheckBox fGlobal = new JCheckBox(), fLoop = new JCheckBox(), fFunction = new JCheckBox();
    private final ParamTable fParams = new ParamTable();
    private final DefaultTableModel rowsModel = new DefaultTableModel(new Object[]{"label", "slot"}, 0);
    private final JTable fRows = new JTable(rowsModel);
    private final JComboBox<String> fGrow = new JComboBox<>(new String[]{"", "if", "switch", "branches"});
    private final JTextField gLabel = new JTextField(16), gSlot = new JTextField(8), gAdd = new JTextField(10);
    private final JTextArea gCode = codeArea(3);
    private final JSpinner gStart = new JSpinner(new SpinnerNumberModel(0, 0, 20, 1));
    private final ParamTable gParams = new ParamTable();
    private final JCheckBox gLast = new JCheckBox(), gLastOn = new JCheckBox();
    private final JTextField gLastLabel = new JTextField(10), gLastSlot = new JTextField(8);
    private final JTextArea gLastCode = codeArea(2);
    private final JPanel growCustom = new JPanel(new GridBagLayout());
    private final JTextArea fCode = codeArea(5), fIncludes = codeArea(2), fGlobals = codeArea(2), fHelpers = codeArea(4);

    // ── preview ──
    private final PreviewBlock preview = new PreviewBlock();
    private final JComboBox<String> fBoard = new JComboBox<>();
    private final JTextArea previewCode = codeArea(14);
    private final JTextPane problems = new JTextPane();
    /** Marks the header of your own categories in the list; shown as a drawn star. */
    private static final String YOURS = "\u0001";
    /** Line marks in the problems pane, drawn as icons: a ✓ ✗ ⚠ character would pick a font without Sinhala / Tamil. */
    private static final String OK = "\u0002", BAD = "\u0003", WARN = "\u0004";
    private final JButton testBtn;

    // ── bottom ──
    private final JLabel banner = new JLabel();
    private final JButton saveBtn, revertBtn, dupBtn, delBtn;
    private final List<JComponent> editable = new ArrayList<>();

    private Map<String, Object> saved;      // the block as last saved (null: new, not saved yet)
    private String editingType;             // its id in the library (null: new)
    private boolean readOnly, loading, everLoaded;
    private final Timer previewTimer;
    private BlockCheck lastCheck;

    BlockEditor(MainWindow main, List<Board> boards) {
        super(Msg.t("be.title", "Block Editor"));
        this.main = main;
        this.boards = boards;
        setIconImages(main.getIconImages());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                closeEditor();
            }
        });
        Rectangle scr = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1320, scr.width - 20), Math.min(760, scr.height - 20));
        setLocationRelativeTo(main);
        getContentPane().setBackground(Theme.BASE);
        previewTimer = new Timer(250, e -> updatePreview());
        previewTimer.setRepeats(false);

        // ── list ──
        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.setBackground(Theme.MANTLE);
        left.setBorder(new EmptyBorder(8, 8, 8, 8));
        search.setToolTipText(Msg.t("be.searchTip", "Find a block by name, id or category"));
        onChange(search, this::fillList);
        left.add(labelled(Msg.t("be.search", "Search"), search), BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.CRUST);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                if (v instanceof String) {
                    String head = (String) v;
                    boolean yours = head.startsWith(YOURS);
                    if (yours) {
                        head = head.substring(YOURS.length()); // a drawn star, not the ★ character
                    }
                    JLabel h = new JLabel(head, yours ? SymbolIcon.STAR : null, JLabel.LEADING);
                    h.setIconTextGap(5);
                    h.setFont(Theme.fontFor(Theme.UI_FONT.deriveFont(Font.BOLD), head));
                    h.setForeground(Theme.SUBTEXT);
                    h.setBorder(new EmptyBorder(8, 4, 2, 4));
                    return h;
                }
                Entry e = (Entry) v;
                String text = e.label; // the lock is an icon: an emoji would pick a font without Sinhala / Tamil
                JLabel c = (JLabel) super.getListCellRendererComponent(l, text, i, sel, false);
                c.setFont(Theme.fontFor(Theme.UI_FONT, text));
                c.setIcon(e.builtin ? SymbolIcon.LOCK : null);
                c.setToolTipText(e.type + (e.builtin ? " · " + Msg.t("be.builtinTip", "built-in: read-only, Duplicate to change it") : ""));
                c.setBorder(new EmptyBorder(2, 14, 2, 4));
                if (!sel) {
                    c.setBackground(Theme.CRUST);
                    c.setForeground(e.builtin ? Theme.SUBTEXT : Theme.TEXT);
                } else {
                    c.setBackground(Theme.SEL_BG);
                    c.setForeground(Theme.SEL_FG);
                }
                return c;
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !loading) {
                Object v = list.getSelectedValue();
                if (v instanceof Entry) {
                    open((Entry) v);
                }
            }
        });
        left.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel lb = new JPanel(new GridLayout(3, 2, 4, 4));
        lb.setOpaque(false);
        JButton newBtn = Theme.button(Msg.t("be.new", "New"), null, Msg.t("be.newTip", "A new block of your own"));
        dupBtn = Theme.button(Msg.t("be.duplicate", "Duplicate"), null, Msg.t("be.duplicateTip", "Copy this block (built-in or yours) to change it"));
        delBtn = Theme.button(Msg.t("be.delete", "Delete"), null, Msg.t("be.deleteTip", "Delete this block from your library"));
        JButton impBtn = Theme.button(Msg.t("be.import", "Import…"), null, Msg.t("be.importTip", "Add blocks from a file exported by BlocklySwing"));
        JButton expBtn = Theme.button(Msg.t("be.export", "Export…"), null, Msg.t("be.exportTip", "Save your blocks to a file to share"));
        JButton catBtn = Theme.button(Msg.t("be.categories", "Categories…"), null, Msg.t("be.categoriesTip", "Your categories: names and colours"));
        newBtn.addActionListener(e -> newBlock());
        dupBtn.addActionListener(e -> duplicate());
        delBtn.addActionListener(e -> delete());
        impBtn.addActionListener(e -> importBlocks());
        expBtn.addActionListener(e -> exportBlocks());
        catBtn.addActionListener(e -> editCategories());
        for (JButton b : new JButton[]{newBtn, dupBtn, delBtn, impBtn, expBtn, catBtn}) {
            lb.add(b);
        }
        left.add(lb, BorderLayout.SOUTH);
        left.setPreferredSize(new Dimension(250, 100));

        // ── form ──
        JPanel form = new Tracking();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBackground(Theme.BASE);
        form.setBorder(new EmptyBorder(6, 8, 8, 8));

        JPanel basic = section(Msg.t("be.secBlock", "Block"));
        int r = 0;
        grid(basic, r++, Msg.t("be.id", "Id"), fType, Msg.t("be.idTip", "Its unique name (letters, digits, _), e.g. my_blink. Saved in sketches."));
        grid(basic, r++, Msg.t("be.label", "Label"), fLabel, Msg.t("be.labelTip", "What the block shows; {name} puts a field there, e.g. blink pin {pin}"));
        JPanel catRow = new JPanel(new BorderLayout(4, 0));
        catRow.setOpaque(false);
        catRow.add(fCategory, BorderLayout.CENTER);
        grid(basic, r++, Msg.t("be.category", "Category"), catRow, Msg.t("be.categoryTip", "Which of your categories it's in (Categories… to add or rename)"));
        grid(basic, r++, Msg.t("be.shape", "Shape"), fShape, Msg.t("be.shapeTip",
                "statement: a step · expression: a value that plugs in · hat: on its own, like setup() · terminal: nothing after it, like return"));
        grid(basic, r++, Msg.t("be.output", "Gives"), fOutput, Msg.t("be.outputTip", "For a value block: the kind of value (empty = any)"));
        fColour.addActionListener(e -> pickColour());
        grid(basic, r++, Msg.t("be.colour", "Colour"), fColour, Msg.t("be.colourTip", "Its own colour (click), or its category's colour"));
        grid(basic, r++, Msg.t("be.tooltip", "Tooltip"), fTooltip, Msg.t("be.tooltipTip", "Shown when hovering over the block"));
        form.add(basic);

        JPanel flags = section(Msg.t("be.secOptions", "Options"));
        fGlobal.setText(Msg.t("be.global", "Can be a global declaration (outside setup/loop)"));
        fLoop.setText(Msg.t("be.loop", "It's a loop (break / continue work inside it)"));
        fFunction.setText(Msg.t("be.function", "It's a function (return works inside it)"));
        r = 0;
        for (JCheckBox c : new JCheckBox[]{fGlobal, fLoop, fFunction}) {
            c.setOpaque(false);
            c.setForeground(Theme.TEXT);
            grid(flags, r++, "", c, null);
        }
        form.add(flags);

        JPanel fields = section(Msg.t("be.secFields", "Fields"));
        fields.setLayout(new BorderLayout(0, 4));
        fields.add(note(Msg.t("be.fieldsNote", "Each field is a box on the block. Use {name} in the label and code. Types: number, text, string (in quotes), expression (a socket), dropdown (options: a, b, c), pin, checkbox, colour, variable, function.")),
                BorderLayout.NORTH);
        fields.add(fParams, BorderLayout.CENTER);
        form.add(fields);

        JPanel code = section(Msg.t("be.secCode", "Code"));
        r = 0;
        grid(code, r++, Msg.t("be.code", "Code"), scroll(fCode), Msg.t("be.codeTip",
                "The Arduino code it makes: {field} is a field's value, {children} the blocks inside it"));
        grid(code, r++, Msg.t("be.includes", "#include"), scroll(fIncludes), Msg.t("be.includesTip", "Header files it needs, one per line, e.g. Servo.h"));
        grid(code, r++, Msg.t("be.libraries", "Libraries"), fLibraries, Msg.t("be.librariesTip",
                "Library Manager names of the libraries those headers come from, separated by commas, e.g. AccelStepper. When one isn't installed, BlocklySwing offers to install it."));
        grid(code, r++, Msg.t("be.globals", "Globals"), scroll(fGlobals), Msg.t("be.globalsTip",
                "Lines put at the top of the sketch, once (objects, variables), one per line"));
        grid(code, r++, Msg.t("be.helpers", "Helpers"), scroll(fHelpers), Msg.t("be.helpersTip",
                "Functions it needs, put in the sketch once; separate several with a line ---"));
        form.add(code);

        JPanel rowsSec = section(Msg.t("be.secRows", "Rows with slots (blocks that hold other blocks)"));
        rowsSec.setLayout(new BorderLayout(0, 4));
        rowsSec.add(note(Msg.t("be.rowsNote", "Leave empty for one slot ({children} in the code). For more, one row each: its label and the slot's name, used in the code as {name}, like do {children} while ({cond}).")), BorderLayout.NORTH);
        fRows.setRowHeight(22);
        JScrollPane rsp = new JScrollPane(fRows);
        rsp.setPreferredSize(new Dimension(300, 80));
        rowsSec.add(rsp, BorderLayout.CENTER);
        rowsSec.add(tableButtons(fRows, rowsModel, new Object[]{"", "slot"}), BorderLayout.SOUTH);
        form.add(rowsSec);

        JPanel grow = section(Msg.t("be.secGrow", "Growing (gear adds branches)"));
        grow.setLayout(new BorderLayout(0, 4));
        fGrow.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) {
                String k = String.valueOf(v);
                String t = k.isEmpty() ? Msg.t("be.growNone", "Doesn't grow")
                        : "if".equals(k) ? Msg.t("be.growIf", "Like if: else if … / else")
                        : "switch".equals(k) ? Msg.t("be.growSwitch", "Like switch: case … / default")
                        : Msg.t("be.growCustom", "Own branches (set up below)");
                return super.getListCellRendererComponent(l, t, i, s, f);
            }
        });
        JPanel gTop = new JPanel(new BorderLayout());
        gTop.setOpaque(false);
        gTop.add(fGrow, BorderLayout.WEST);
        grow.add(gTop, BorderLayout.NORTH);
        growCustom.setOpaque(false);
        r = 0;
        grid(growCustom, r++, Msg.t("be.gLabel", "Branch row"), gLabel, Msg.t("be.gLabelTip", "Each branch's row; # is its number: else if {cond#}"));
        grid(growCustom, r++, Msg.t("be.gSlot", "Branch slot"), gSlot, Msg.t("be.gSlotTip", "Slot name under each branch (do → do1, do2…); empty: none"));
        grid(growCustom, r++, Msg.t("be.gCode", "Branch code"), scroll(gCode), Msg.t("be.gCodeTip",
                "Each branch's code, placed at {branches} in the block's code: else if ({cond#}) {\\n{do#}}"));
        grid(growCustom, r++, Msg.t("be.gAdd", "Menu name"), gAdd, Msg.t("be.gAddTip", "How the gear menu calls a branch, e.g. else if"));
        grid(growCustom, r++, Msg.t("be.gStart", "Starts with"), gStart, Msg.t("be.gStartTip", "How many branches a new block has"));
        JPanel gp = new JPanel(new BorderLayout());
        gp.setOpaque(false);
        gp.add(gParams, BorderLayout.CENTER);
        grid(growCustom, r++, Msg.t("be.gParams", "Branch fields"), gp, Msg.t("be.gParamsTip", "Fields each branch adds (cond → cond1, cond2…)"));
        gLast.setText(Msg.t("be.gLast", "A last branch (like else / default)"));
        gLast.setOpaque(false);
        gLast.setForeground(Theme.TEXT);
        grid(growCustom, r++, "", gLast, null);
        grid(growCustom, r++, Msg.t("be.gLastLabel", "Its row"), gLastLabel, null);
        grid(growCustom, r++, Msg.t("be.gLastSlot", "Its slot"), gLastSlot, null);
        grid(growCustom, r++, Msg.t("be.gLastCode", "Its code"), scroll(gLastCode), Msg.t("be.gLastCodeTip", "Placed at {last} in the block's code"));
        gLastOn.setText(Msg.t("be.gLastOn", "On when the block is made"));
        gLastOn.setOpaque(false);
        gLastOn.setForeground(Theme.TEXT);
        grid(growCustom, r++, "", gLastOn, null);
        grow.add(growCustom, BorderLayout.CENTER);
        fGrow.addActionListener(e -> {
            growCustom.setVisible("branches".equals(fGrow.getSelectedItem()));
            changed();
        });
        form.add(grow);
        form.add(Box.createVerticalGlue());

        formScroll = new JScrollPane(form);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);
        formScroll.setBorder(null);

        // ── preview ──
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setBackground(Theme.MANTLE);
        right.setBorder(new EmptyBorder(8, 8, 8, 8));
        JPanel pv = new JPanel(new BorderLayout());
        pv.setBackground(Theme.CRUST);
        pv.setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Theme.SURFACE1),
                Msg.t("be.preview", "Preview"), TitledBorder.LEFT, TitledBorder.TOP, Theme.UI_FONT, Theme.SUBTEXT));
        JScrollPane psp = new JScrollPane(preview);
        psp.setBorder(null);
        psp.setPreferredSize(new Dimension(360, 130));
        pv.add(psp, BorderLayout.CENTER);
        right.add(pv, BorderLayout.NORTH);
        JPanel mid = new JPanel(new BorderLayout(0, 4));
        mid.setOpaque(false);
        JPanel boardRow = new JPanel(new BorderLayout(6, 0));
        boardRow.setOpaque(false);
        JLabel bl = new JLabel(Msg.t("be.codeFor", "Code for"));
        bl.setForeground(Theme.TEXT);
        boardRow.add(bl, BorderLayout.WEST);
        for (Board b : boards) {
            fBoard.addItem(b.name);
        }
        Board cur = main.currentBoard();
        if (cur != null) {
            fBoard.setSelectedItem(cur.name);
        }
        fBoard.addActionListener(e -> changed());
        boardRow.add(fBoard, BorderLayout.CENTER);
        testBtn = Theme.button(Msg.t("be.test", "Test"), null, Msg.t("be.testTip",
                "Check it in a small sketch; with arduino-cli set up, also compile it for this board"));
        testBtn.addActionListener(e -> test());
        boardRow.add(testBtn, BorderLayout.EAST);
        mid.add(boardRow, BorderLayout.NORTH);
        previewCode.setEditable(false);
        mid.add(new JScrollPane(previewCode), BorderLayout.CENTER);
        right.add(mid, BorderLayout.CENTER);
        problems.setEditable(false);
        problems.setBackground(Theme.CRUST);
        JScrollPane prs = new JScrollPane(problems);
        prs.setPreferredSize(new Dimension(360, 140));
        right.add(prs, BorderLayout.SOUTH);
        right.setPreferredSize(new Dimension(390, 100));

        JSplitPane centerRight = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, right);
        centerRight.setResizeWeight(1.0);
        centerRight.setBorder(null);
        JSplitPane all = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, centerRight);
        all.setBorder(null);
        getContentPane().add(all, BorderLayout.CENTER);

        // ── bottom ──
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBackground(Theme.MANTLE);
        bottom.setBorder(new EmptyBorder(6, 10, 6, 10));
        banner.setForeground(Theme.YELLOW);
        banner.setFont(Theme.UI_FONT);
        bottom.add(banner, BorderLayout.CENTER);
        JPanel bb = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        bb.setOpaque(false);
        saveBtn = Theme.button(Msg.t("be.save", "Save"), null, Msg.t("be.saveTip", "Save to your library (Ctrl+S); open sketches update at once"));
        revertBtn = Theme.button(Msg.t("be.revert", "Revert"), null, Msg.t("be.revertTip", "Back to the last saved version"));
        JButton closeBtn = Theme.button(Msg.t("be.close", "Close"), null, null);
        saveBtn.addActionListener(e -> save());
        revertBtn.addActionListener(e -> {
            if (saved != null) {
                load(saved, false);
            }
        });
        closeBtn.addActionListener(e -> closeEditor());
        bb.add(saveBtn);
        bb.add(revertBtn);
        bb.add(closeBtn);
        bottom.add(bb, BorderLayout.EAST);
        getContentPane().add(bottom, BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(e -> save(), javax.swing.KeyStroke.getKeyStroke("ctrl S"), JComponent.WHEN_IN_FOCUSED_WINDOW);

        // edits → preview
        for (JTextField t : new JTextField[]{fType, fLabel, fTooltip, fLibraries, gLabel, gSlot, gAdd, gLastLabel, gLastSlot}) {
            onChange(t, this::changed);
            editable.add(t);
        }
        for (JTextArea t : new JTextArea[]{fCode, fIncludes, fGlobals, fHelpers, gCode, gLastCode}) {
            onChange(t, this::changed);
            editable.add(t);
        }
        for (JComboBox<?> c : Arrays.asList(fCategory, fShape, fOutput, fGrow)) {
            c.addActionListener(e -> changed());
            editable.add(c);
        }
        for (JCheckBox c : new JCheckBox[]{fGlobal, fLoop, fFunction, gLast, gLastOn}) {
            c.addActionListener(e -> changed());
            editable.add(c);
        }
        gStart.addChangeListener(e -> changed());
        rowsModel.addTableModelListener(e -> changed());
        fParams.model.addTableModelListener(e -> changed());
        gParams.model.addTableModelListener(e -> changed());
        editable.addAll(Arrays.asList(fColour, fRows, fParams, gParams, gStart));
        fShape.addActionListener(e -> fOutput.setEnabled(!readOnly && "expression".equals(fShape.getSelectedItem())));

        fillCategories();
        fillList();
        selectFirst();
    }

    // ── list ─────────────────────────────────────────────────────────────────
    void fillList() {
        String q = search.getText().trim().toLowerCase();
        Object keep = list.getSelectedValue();
        String keepType = keep instanceof Entry ? ((Entry) keep).type : null;
        loading = true;
        listModel.clear();
        Map<String, List<Entry>> byCat = new LinkedHashMap<>();
        for (Map<String, Object> b : main.library.blocks) { // yours first
            String cat = MiniJson.str(b, "category", CustomLibrary.DEFAULT_CATEGORY);
            byCat.computeIfAbsent(YOURS + cat, k -> new ArrayList<>()).add(new Entry(MiniJson.str(b, "type", ""),
                    labelOf(MiniJson.str(b, "label", "")), cat, false));
        }
        for (Map.Entry<String, List<BlockDefinition>> e : main.builtinCategories().entrySet()) {
            for (BlockDefinition d : e.getValue()) {
                String l = labelOf(d.label);
                if (d.label.replaceAll("\\{[^}]*\\}", "").trim().isEmpty()) {
                    l += "  (" + d.type + ")"; // a label of fields only: say which block
                }
                byCat.computeIfAbsent(ToolboxPanel.categoryLabel(e.getKey()), k -> new ArrayList<>())
                        .add(new Entry(d.type, l, e.getKey(), true));
            }
        }
        int select = -1;
        for (Map.Entry<String, List<Entry>> e : byCat.entrySet()) {
            boolean header = false;
            for (Entry en : e.getValue()) {
                if (!q.isEmpty() && !(en.label.toLowerCase().contains(q) || en.type.toLowerCase().contains(q)
                        || e.getKey().toLowerCase().contains(q))) {
                    continue;
                }
                if (!header) {
                    listModel.addElement(e.getKey());
                    header = true;
                }
                if (en.type.equals(keepType)) {
                    select = listModel.size();
                }
                listModel.addElement(en);
            }
        }
        if (select >= 0) {
            list.setSelectedIndex(select);
        }
        loading = false;
    }

    private void selectFirst() {
        for (int i = 0; i < listModel.size(); i++) {
            if (listModel.get(i) instanceof Entry) {
                loading = true; // (open it here, not through the list's listener)
                list.setSelectedIndex(i);
                loading = false;
                open((Entry) listModel.get(i));
                return;
            }
        }
        newBlock();
    }

    private void select(String type) {
        for (int i = 0; i < listModel.size(); i++) {
            Object o = listModel.get(i);
            if (o instanceof Entry && ((Entry) o).type.equals(type)) {
                loading = true;
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                loading = false;
                return;
            }
        }
    }

    /** "blink pin {pin}" → "blink pin pin"; a label of fields only ("{a} == {b}") → "a == b". */
    static String labelOf(String label) {
        String s = label.replaceAll("\\{([^}]*)\\}", "$1").replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? label : s;
    }

    private void open(Entry e) {
        if (!confirmDiscard()) {
            select(editingType != null ? editingType : "");
            return;
        }
        if (e.builtin) {
            BlockDefinition d = main.definitions().get(e.type);
            Map<String, Object> j = d != null && d.source != null ? CustomLibrary.copy(d.source) : new LinkedHashMap<>();
            j.put("category", e.category);
            editingType = null;
            saved = j;
            load(j, true);
        } else {
            Map<String, Object> j = main.library.block(e.type);
            editingType = e.type;
            saved = j == null ? null : CustomLibrary.copy(j);
            load(saved == null ? new LinkedHashMap<String, Object>() : saved, false);
        }
    }

    // ── form ↔ JSON ──────────────────────────────────────────────────────────
    private void fillCategories() {
        Object keep = fCategory.getSelectedItem();
        loading = true;
        fCategory.removeAllItems();
        for (String c : main.library.categories.keySet()) {
            fCategory.addItem(c);
        }
        if (keep != null) {
            fCategory.setSelectedItem(keep);
        }
        loading = false;
    }

    /** Show a block; {@code locked}: a built-in one (read-only). */
    private JScrollPane formScroll;

    void load(Map<String, Object> j, boolean locked) {
        if (formScroll != null) {
            // a new block starts at the top of the form
            SwingUtilities.invokeLater(() -> SwingUtilities.invokeLater(() -> formScroll.getVerticalScrollBar().setValue(0)));
        }
        loading = true;
        readOnly = locked;
        fType.setText(MiniJson.str(j, "type", ""));
        fLabel.setText(MiniJson.str(j, "label", ""));
        String cat = MiniJson.str(j, "category", CustomLibrary.DEFAULT_CATEGORY);
        if (locked) {
            fCategory.removeAllItems();
            fCategory.addItem(cat);
        } else {
            fillCategories();
            loading = true;
            if (!main.library.categories.containsKey(cat)) {
                fCategory.addItem(cat);
            }
        }
        fCategory.setSelectedItem(cat);
        fShape.setSelectedItem(MiniJson.str(j, "shape", "statement"));
        fOutput.setSelectedItem(MiniJson.str(j, "output", ""));
        String col = MiniJson.str(j, "color", "");
        ownColour = col.isEmpty() ? null : CustomLibrary.color(col, null);
        updateColourButton();
        fTooltip.setText(MiniJson.str(j, "tooltip", ""));
        fGlobal.setSelected(MiniJson.bool(j, "global", false));
        fLoop.setSelected(MiniJson.bool(j, "loop", false));
        fFunction.setSelected(MiniJson.bool(j, "function", false));
        fParams.set(MiniJson.arr(j.get("params")));
        rowsModel.setRowCount(0);
        for (Object o : MiniJson.arr(j.get("rows"))) {
            Map<String, Object> r = MiniJson.obj(o);
            if (r != null) {
                rowsModel.addRow(new Object[]{MiniJson.str(r, "label", ""), MiniJson.str(r, "statement", "")});
            }
        }
        String mut = MiniJson.str(j, "mutator", "");
        fGrow.setSelectedItem(mut);
        Map<String, Object> br = MiniJson.obj(j.get("branches"));
        gLabel.setText(br == null ? "else if {cond#}" : MiniJson.str(br, "label", ""));
        gSlot.setText(br == null ? "do" : MiniJson.str(br, "statement", ""));
        gCode.setText(br == null ? " else if ({cond#}) {\n{do#}}" : MiniJson.str(br, "code", ""));
        gAdd.setText(br == null ? "" : MiniJson.str(br, "add", ""));
        gStart.setValue(br == null ? 0 : MiniJson.integer(br, "start", 0));
        List<Object> bp = br == null ? null : MiniJson.arr(br.get("params"));
        if (bp == null) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("name", "cond");
            c.put("type", "expression");
            c.put("default", "false");
            bp = new ArrayList<>();
            bp.add(c);
        }
        gParams.set(bp);
        Map<String, Object> last = br == null ? null : MiniJson.obj(br.get("last"));
        gLast.setSelected(br == null || last != null);
        gLastLabel.setText(last == null ? "else" : MiniJson.str(last, "label", ""));
        gLastSlot.setText(last == null ? "other" : MiniJson.str(last, "statement", ""));
        gLastCode.setText(last == null ? " else {\n{other}}" : MiniJson.str(last, "code", ""));
        gLastOn.setSelected(last != null && MiniJson.bool(last, "on", false));
        growCustom.setVisible("branches".equals(mut));
        fCode.setText(MiniJson.str(j, "code", ""));
        fIncludes.setText(lines(j.get("includes"), "\n"));
        fLibraries.setText(lines(j.get("libraries"), ", "));
        fGlobals.setText(lines(j.get("globals"), "\n"));
        fHelpers.setText(lines(j.get("helpers"), "\n---\n"));
        for (JComponent c : editable) {
            if (c instanceof JTextField || c instanceof JTextArea) {
                ((javax.swing.text.JTextComponent) c).setEditable(!locked);
            } else {
                c.setEnabled(!locked);
            }
        }
        fOutput.setEnabled(!locked && "expression".equals(fShape.getSelectedItem()));
        fType.setEditable(!locked && (editingType == null || main.blocksInUse(editingType) == 0));
        fType.setToolTipText(fType.isEditable() ? Msg.t("be.idTip", "Its unique name (letters, digits, _), e.g. my_blink. Saved in sketches.")
                : Msg.t("be.idInUse", "Used in an open sketch: the id can't change now"));
        saveBtn.setEnabled(!locked);
        revertBtn.setEnabled(!locked);
        delBtn.setEnabled(!locked && editingType != null);
        String lockText = locked ? Msg.t("be.lockedBanner", "Built-in block: read-only. Duplicate it to make your own version.") : "";
        banner.setText(lockText);
        banner.setFont(Theme.fontFor(Theme.UI_FONT, lockText));
        banner.setIcon(locked ? SymbolIcon.LOCK : null);
        loading = false;
        everLoaded = true;
        updatePreview();
    }

    private static String lines(Object arr, String sep) {
        List<String> l = new ArrayList<>();
        for (Object o : MiniJson.arr(arr)) {
            l.add(String.valueOf(o));
        }
        return String.join(sep, l);
    }

    private static List<Object> split(String text, String sepRegex) {
        List<Object> l = new ArrayList<>();
        for (String s : text.split(sepRegex)) {
            if (!s.trim().isEmpty()) {
                l.add(sepRegex.contains("---") ? s.replaceAll("^\\n+|\\n+$", "") : s.trim());
            }
        }
        return l;
    }

    /** The block as JSON, from the form. */
    Map<String, Object> toJson() {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("type", fType.getText().trim());
        j.put("label", fLabel.getText().trim());
        j.put("category", fCategory.getSelectedItem() == null ? CustomLibrary.DEFAULT_CATEGORY : String.valueOf(fCategory.getSelectedItem()));
        String shape = String.valueOf(fShape.getSelectedItem());
        j.put("shape", shape);
        if ("expression".equals(shape) && !String.valueOf(fOutput.getSelectedItem()).isEmpty()) {
            j.put("output", fOutput.getSelectedItem());
        }
        if (ownColour != null) {
            j.put("color", CustomLibrary.hex(ownColour));
        }
        if (!fTooltip.getText().trim().isEmpty()) {
            j.put("tooltip", fTooltip.getText().trim());
        }
        if (fGlobal.isSelected()) {
            j.put("global", true);
        }
        if (fLoop.isSelected()) {
            j.put("loop", true);
        }
        if (fFunction.isSelected()) {
            j.put("function", true);
        }
        j.put("params", fParams.get());
        List<Object> rows = new ArrayList<>();
        for (int i = 0; i < rowsModel.getRowCount(); i++) {
            String l = String.valueOf(rowsModel.getValueAt(i, 0)), s = String.valueOf(rowsModel.getValueAt(i, 1)).trim();
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("label", l);
            if (!s.isEmpty()) {
                r.put("statement", s);
            }
            rows.add(r);
        }
        if (!rows.isEmpty()) {
            j.put("rows", rows);
        }
        String mut = String.valueOf(fGrow.getSelectedItem());
        if (!mut.isEmpty()) {
            j.put("mutator", mut);
        }
        if ("branches".equals(mut)) {
            Map<String, Object> br = new LinkedHashMap<>();
            br.put("label", gLabel.getText());
            if (!gSlot.getText().trim().isEmpty()) {
                br.put("statement", gSlot.getText().trim());
            }
            br.put("code", gCode.getText());
            if (!gAdd.getText().trim().isEmpty()) {
                br.put("add", gAdd.getText().trim());
            }
            br.put("start", new java.math.BigDecimal(((Number) gStart.getValue()).intValue()));
            br.put("params", gParams.get());
            if (gLast.isSelected()) {
                Map<String, Object> last = new LinkedHashMap<>();
                last.put("label", gLastLabel.getText());
                if (!gLastSlot.getText().trim().isEmpty()) {
                    last.put("statement", gLastSlot.getText().trim());
                }
                last.put("code", gLastCode.getText());
                last.put("on", gLastOn.isSelected());
                br.put("last", last);
            }
            j.put("branches", br);
        }
        j.put("code", fCode.getText());
        List<Object> inc = split(fIncludes.getText(), "\\n");
        if (!inc.isEmpty()) {
            j.put("includes", inc);
        }
        List<Object> libs = split(fLibraries.getText(), ",");
        if (!libs.isEmpty()) {
            j.put("libraries", libs);
        }
        List<Object> gl = split(fGlobals.getText(), "\\n");
        if (!gl.isEmpty()) {
            j.put("globals", gl);
        }
        List<Object> he = split(fHelpers.getText(), "\\n---\\n");
        if (!he.isEmpty()) {
            j.put("helpers", he);
        }
        return j;
    }

    // ── preview & checks ────────────────────────────────────────────────────
    private void changed() {
        if (!loading) {
            previewTimer.restart();
        }
    }

    private Set<String> takenTypes(String except) {
        Set<String> s = new HashSet<>(main.builtinTypes());
        for (Map<String, Object> b : main.library.blocks) {
            s.add(MiniJson.str(b, "type", ""));
        }
        if (except != null) {
            s.remove(except);
        }
        return s;
    }

    /** The block as a definition (for the preview), or null if it can't be read. */
    private BlockDefinition definition(Map<String, Object> j, List<String> errs) {
        String cat = MiniJson.str(j, "category", CustomLibrary.DEFAULT_CATEGORY);
        Color cc = main.library.categories.getOrDefault(cat, CustomLibrary.DEFAULT_COLOR);
        if (readOnly) {
            BlockDefinition d = main.definitions().get(MiniJson.str(j, "type", ""));
            cc = d != null && d.categoryColor != null ? d.categoryColor : cc;
        }
        try {
            BlockDefinition d = BlockLoader.parseBlock(j, cat, cc, "editor");
            d.custom = !readOnly;
            return d;
        } catch (RuntimeException e) {
            errs.add(String.valueOf(e.getMessage()));
            return null;
        }
    }

    void updatePreview() {
        Map<String, Object> j = toJson();
        BlockCheck c = readOnly ? new BlockCheck() : BlockCheck.of(j, takenTypes(editingType));
        lastCheck = c;
        List<String> errs = new ArrayList<>(c.errors);
        BlockDefinition d = definition(j, errs);
        preview.show(d);
        String code = "";
        if (d != null) {
            try {
                Workspace ws = SampleSketch.build(withThis(d), d);
                code = new CodeGenerator().generate(ws, board(), false).code;
                for (Block b : ws.allBlocks()) {
                    if (b.definition == d) {
                        for (String w : b.warnings) {
                            if (!c.warnings.contains(w)) {
                                c.warnings.add(w);
                            }
                        }
                    }
                }
            } catch (RuntimeException e) {
                errs.add(Msg.f("be.genFailed", "Making code failed: {0}", String.valueOf(e)));
            }
        }
        previewCode.setText(code);
        previewCode.setCaretPosition(0);
        showProblems(errs, c.warnings, null);
        saveBtn.setEnabled(!readOnly && errs.isEmpty());
        setTitle(Msg.t("be.title", "Block Editor") + (dirty() ? " *" : ""));
    }

    /** All definitions, with the one being edited in place of its saved version. */
    private Map<String, BlockDefinition> withThis(BlockDefinition d) {
        Map<String, BlockDefinition> m = new LinkedHashMap<>(main.definitions());
        if (editingType != null) {
            m.remove(editingType);
        }
        m.put(d.type, d);
        return m;
    }

    private Board board() {
        Object sel = fBoard.getSelectedItem();
        for (Board b : boards) {
            if (b.name.equals(sel)) {
                return b;
            }
        }
        return main.currentBoard();
    }

    private void showProblems(List<String> errs, List<String> warns, String extra) {
        StyledDocument doc = problems.getStyledDocument();
        try {
            doc.remove(0, doc.getLength());
            if (errs.isEmpty() && warns.isEmpty() && extra == null) {
                add(doc, OK + Msg.t("be.noProblems", "No problems found."), Theme.GREEN);
            }
            for (String e : errs) {
                add(doc, BAD + e, Theme.RED);
            }
            for (String w : warns) {
                add(doc, WARN + w, Theme.YELLOW);
            }
            if (extra != null) {
                add(doc, extra, Theme.TEXT);
            }
        } catch (BadLocationException ignored) {
        }
        problems.setCaretPosition(0);
    }

    private static void add(StyledDocument doc, String text, Color c) throws BadLocationException {
        for (String line : text.split("\n", -1)) {
            Icon icon = null;
            if (line.startsWith(OK)) {
                icon = SymbolIcon.CHECK;
            } else if (line.startsWith(BAD)) {
                icon = SymbolIcon.CROSS;
            } else if (line.startsWith(WARN)) {
                icon = SymbolIcon.WARNING;
            }
            if (icon != null) {
                line = line.substring(1);
                SimpleAttributeSet ia = new SimpleAttributeSet();
                StyleConstants.setIcon(ia, icon);
                doc.insertString(doc.getLength(), " ", ia);
                line = " " + line;
            }
            SimpleAttributeSet a = new SimpleAttributeSet();
            StyleConstants.setForeground(a, c);
            StyleConstants.setFontFamily(a, Theme.fontFor(Theme.UI_FONT, line).getFamily());
            doc.insertString(doc.getLength(), line + "\n", a);
        }
    }

    /** Checks, the sample sketch, save → open; then a real compile when arduino-cli is set up. */
    void test() {
        updatePreview();
        Map<String, Object> j = toJson();
        List<String> errs = new ArrayList<>(lastCheck.errors);
        List<String> ok = new ArrayList<>();
        BlockDefinition d = definition(j, errs);
        File sketchDir = null;
        if (d != null && errs.isEmpty()) {
            Map<String, BlockDefinition> defs = withThis(d);
            Workspace ws = SampleSketch.build(defs, d);
            String code = new CodeGenerator().generate(ws, board(), false).code;
            if (code.matches("(?s).*\\{[A-Za-z_@][A-Za-z0-9_#]*\\}.*")) {
                errs.add(Msg.t("be.tLeft", "Some {placeholder} is left in the code."));
            } else {
                ok.add(Msg.t("be.tCode", "The code is complete."));
            }
            for (Block b : ws.allBlocks()) {
                if (!b.undeclared.isEmpty() || !b.blockers.isEmpty()) {
                    errs.add(b.definition.type + ": " + String.join("; ", b.warnings));
                }
            }
            String saved1 = WorkspaceIO.toJson(ws, board().name);
            WorkspaceIO.Result r = WorkspaceIO.fromJson(saved1, defs);
            Workspace again = new Workspace();
            again.roots.addAll(r.roots);
            again.variables.putAll(r.variables);
            if (WorkspaceIO.toJson(again, board().name).equals(saved1)) {
                ok.add(Msg.t("be.tSave", "A sketch with it saves and opens unchanged."));
            } else {
                errs.add(Msg.t("be.tSaveBad", "A sketch with it changes when saved and opened again."));
            }
            try {
                sketchDir = new File(new File(AppData.build(), "blocktest"), "blocktest");
                sketchDir.mkdirs();
                Files.write(new File(sketchDir, "blocktest.ino").toPath(), code.getBytes(StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                sketchDir = null;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String s : ok) {
            sb.append(OK).append(s).append('\n');
        }
        ArduinoCli cli = main.cli();
        Board b = board();
        if (!errs.isEmpty() || sketchDir == null) {
            showProblems(errs, lastCheck.warnings, sb.toString().trim());
            return;
        }
        if (cli == null || b.fqbn == null || b.fqbn.isEmpty()) {
            sb.append(Msg.t("be.tNoCli", "(Set up arduino-cli in Sketch → Arduino folders to also compile it.)"));
            showProblems(errs, lastCheck.warnings, sb.toString().trim());
            return;
        }
        if (main.isBusy()) {
            showProblems(errs, lastCheck.warnings, sb.toString() + Msg.t("busy.wait",
                    "Wait until the compile / upload / install has finished (or stop it)."));
            return;
        }
        ArduinoEnv env = ArduinoEnv.current;
        java.util.Set<String> missing = env == null ? new java.util.HashSet<String>() : env.missingLibraries(d, b, null);
        if (!missing.isEmpty()) {
            int r = JOptionPane.showConfirmDialog(this, Msg.f("be.tLibs",
                    "This block needs libraries that aren't installed:\n\n{0}\n\nInstall them with arduino-cli, then compile?",
                    String.join("\n", missing)), getTitle(), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r == JOptionPane.OK_OPTION) {
                main.installLibraries(new ArrayList<>(missing), this::test);
                return;
            }
        }
        sb.append(Msg.f("be.tCompiling", "Compiling for {0}…", b.name));
        showProblems(errs, lastCheck.warnings, sb.toString());
        testBtn.setEnabled(false);
        final StringBuilder out = new StringBuilder();
        final String head = sb.toString().replace(Msg.f("be.tCompiling", "Compiling for {0}…", b.name), "");
        File outDir = new File(new File(AppData.build(), "blocktest"), "out");
        main.setBusyFor(true); // the main window's port / board / compile wait for this
        cli.run(ArduinoCli.compileArgs(b.fqbn, outDir, sketchDir), line -> {
            ToolsPanel.Kind k = ToolsPanel.classify(line);
            if (k == ToolsPanel.Kind.ERROR || line.startsWith("Sketch uses")) {
                synchronized (out) {
                    out.append(line).append('\n');
                }
            }
        }, code -> SwingUtilities.invokeLater(() -> {
            main.setBusyFor(false);
            testBtn.setEnabled(true);
            String res;
            synchronized (out) {
                res = out.toString().trim();
            }
            showProblems(new ArrayList<String>(), lastCheck.warnings, head + (code == 0
                    ? OK + Msg.f("be.tCompiled", "Compiles for {0}.", b.name) + (res.isEmpty() ? "" : "\n" + res)
                    : BAD + Msg.f("be.tCompileFail", "Doesn't compile for {0}:", b.name) + "\n" + res));
        }));
    }

    private boolean dirty() {
        if (readOnly || !everLoaded) {
            return false;
        }
        return saved == null || !MiniJson.write(toJson()).equals(MiniJson.write(saved));
    }

    private boolean confirmDiscard() {
        if (!dirty() || loading) {
            return true;
        }
        Object[] opts = {Msg.t("be.saveIt", "Save"), Msg.t("be.discard", "Discard"), Msg.t("dlg.cancel", "Cancel")};
        int c = JOptionPane.showOptionDialog(this, Msg.t("be.unsaved", "This block has changes that aren't saved."),
                getTitle(), JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
        if (c == 0) {
            return save();
        }
        return c == 1;
    }

    private void closeEditor() {
        if (confirmDiscard()) {
            setVisible(false);
            dispose();
        }
    }

    // ── actions ─────────────────────────────────────────────────────────────
    boolean save() {
        if (readOnly) {
            return false;
        }
        updatePreview();
        if (!lastCheck.ok()) {
            JOptionPane.showMessageDialog(this, Msg.t("be.fixFirst", "Fix the problems marked in red first."), getTitle(), JOptionPane.WARNING_MESSAGE);
            return false;
        }
        Map<String, Object> j = toJson();
        String type = MiniJson.str(j, "type", "");
        Set<String> changedTypes = new HashSet<>();
        changedTypes.add(type);
        if (editingType != null && !editingType.equals(type)) {
            main.library.remove(editingType);
            changedTypes.add(editingType);
        }
        main.library.put(j);
        if (!main.saveLibrary()) {
            return false;
        }
        editingType = type;
        saved = CustomLibrary.copy(j);
        main.applyBlocks(changedTypes);
        fillList();
        select(type);
        updatePreview();
        return true;
    }

    void newBlock() {
        if (!confirmDiscard()) {
            return;
        }
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("type", freeType("my_block"));
        j.put("label", "my block {value}");
        j.put("category", main.library.categories.keySet().iterator().next());
        j.put("shape", "statement");
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("name", "value");
        p.put("type", "number");
        p.put("default", "0");
        List<Object> ps = new ArrayList<>();
        ps.add(p);
        j.put("params", ps);
        j.put("code", "Serial.println({value});");
        editingType = null;
        saved = null;
        loading = true;
        list.clearSelection();
        loading = false;
        load(j, false);
        fLabel.requestFocusInWindow();
    }

    void duplicate() {
        if (!confirmDiscard()) {
            return;
        }
        Map<String, Object> j = toJson();
        String base = MiniJson.str(j, "type", "block");
        j.put("type", freeType(base.startsWith("my_") ? base : "my_" + base));
        String cat = MiniJson.str(j, "category", "");
        if (!main.library.categories.containsKey(cat)) {
            j.put("category", main.library.categories.keySet().iterator().next());
        }
        editingType = null;
        saved = null;
        loading = true;
        list.clearSelection();
        loading = false;
        load(j, false);
        fType.requestFocusInWindow();
        fType.selectAll();
    }

    private String freeType(String base) {
        Set<String> taken = takenTypes(null);
        String t = base;
        for (int i = 2; taken.contains(t); i++) {
            t = base + "_" + i;
        }
        return t;
    }

    void delete() {
        if (readOnly || editingType == null) {
            return;
        }
        int used = main.blocksInUse(editingType);
        if (used > 0) {
            JOptionPane.showMessageDialog(this, Msg.f("be.inUse",
                    "'{0}' is used {1} times in the open sketches: remove those blocks first.", editingType, used),
                    getTitle(), JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (JOptionPane.showConfirmDialog(this, Msg.f("be.confirmDelete", "Delete the block '{0}' from your library?", editingType),
                getTitle(), JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        String gone = editingType;
        main.library.remove(gone);
        if (main.saveLibrary()) {
            Set<String> ch = new HashSet<>();
            ch.add(gone);
            main.applyBlocks(ch);
            saved = null;
            editingType = null;
            fillList();
            selectFirst();
        }
    }

    void exportBlocks() {
        Object[] opts = {Msg.t("be.expThis", "This block"), Msg.t("be.expAll", "All my blocks"), Msg.t("dlg.cancel", "Cancel")};
        int c = main.library.blocks.isEmpty() ? 2 : JOptionPane.showOptionDialog(this, Msg.t("be.expWhat", "Export which blocks?"), getTitle(),
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[1]);
        if (main.library.blocks.isEmpty()) {
            JOptionPane.showMessageDialog(this, Msg.t("be.expNone", "Your library has no blocks yet."));
            return;
        }
        if (c != 0 && c != 1) {
            return;
        }
        CustomLibrary out = new CustomLibrary();
        for (Map<String, Object> b : main.library.blocks) {
            if (c == 1 || MiniJson.str(b, "type", "").equals(editingType)) {
                String cat = MiniJson.str(b, "category", CustomLibrary.DEFAULT_CATEGORY);
                out.categories.putIfAbsent(cat, main.library.categories.getOrDefault(cat, CustomLibrary.DEFAULT_COLOR));
                out.blocks.add(CustomLibrary.copy(b));
            }
        }
        if (out.blocks.isEmpty()) {
            JOptionPane.showMessageDialog(this, Msg.t("be.expSaveFirst", "Save this block first."));
            return;
        }
        JFileChooser fc = new JFileChooser(AppData.dir());
        fc.setFileFilter(new FileNameExtensionFilter(Msg.t("be.ftBlocks", "BlocklySwing blocks (*.json)"), "json"));
        fc.setSelectedFile(new File(c == 0 ? editingType + ".json" : "my-blocks.json"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase().endsWith(".json")) {
            f = new File(f.getPath() + ".json");
        }
        if (f.exists() && JOptionPane.showConfirmDialog(this, Msg.f("dlg.overwrite", "{0} already exists. Replace it?", f.getName()),
                getTitle(), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            out.save(f);
            showProblems(new ArrayList<String>(), new ArrayList<String>(), OK + Msg.f("be.exported", "Exported {0} blocks to {1}", out.blocks.size(), f.getName()));
        } catch (java.io.IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), getTitle(), JOptionPane.ERROR_MESSAGE);
        }
    }

    void importBlocks() {
        JFileChooser fc = new JFileChooser(AppData.dir());
        fc.setFileFilter(new FileNameExtensionFilter(Msg.t("be.ftBlocks", "BlocklySwing blocks (*.json)"), "json"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File f = fc.getSelectedFile();
        try {
            String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (BswSeal.check(json) != BswSeal.Status.OK) {
                JOptionPane.showMessageDialog(this, Msg.f("be.impTampered",
                        "{0} wasn't exported by BlocklySwing, or was changed since: not imported.", f.getName()), getTitle(), JOptionPane.WARNING_MESSAGE);
                return;
            }
            String msg = importInto(main.library, CustomLibrary.fromJson(MiniJson.obj(MiniJson.parse(json))), main.builtinTypes());
            if (main.saveLibrary()) {
                main.applyBlocks(null);
                fillCategories();
                fillList();
                showProblems(new ArrayList<String>(), new ArrayList<String>(), OK + msg);
            }
        } catch (java.io.IOException | RuntimeException e) {
            JOptionPane.showMessageDialog(this, String.valueOf(e.getMessage()), getTitle(), JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Add {@code in}'s blocks to {@code lib}; a name that's taken gets _2, _3… Returns what happened. */
    static String importInto(CustomLibrary lib, CustomLibrary in, Set<String> builtin) {
        int added = 0, renamed = 0;
        for (Map.Entry<String, Color> c : in.categories.entrySet()) {
            lib.categories.putIfAbsent(c.getKey(), c.getValue());
        }
        for (Map<String, Object> b : in.blocks) {
            Map<String, Object> copy = CustomLibrary.copy(b);
            String t = MiniJson.str(copy, "type", "block");
            Map<String, Object> mine = lib.block(t);
            if (mine != null && MiniJson.write(mine).equals(MiniJson.write(copy))) {
                continue; // already there, the same
            }
            if (mine != null || builtin.contains(t)) {
                String nt = t;
                for (int i = 2; lib.block(nt) != null || builtin.contains(nt); i++) {
                    nt = t + "_" + i;
                }
                copy.put("type", nt);
                renamed++;
            }
            lib.blocks.add(copy);
            added++;
        }
        return Msg.f("be.imported", "Imported {0} blocks ({1} renamed because the name was taken).", added, renamed);
    }

    // ── categories ──────────────────────────────────────────────────────────
    void editCategories() {
        CategoryDialog d = new CategoryDialog(this, main.library);
        d.setVisible(true);
        if (d.changed) {
            if (main.saveLibrary()) {
                main.applyBlocks(null);
            }
            String sel = fCategory.getSelectedItem() == null ? null : String.valueOf(fCategory.getSelectedItem());
            fillCategories();
            if (sel != null && d.renamed.containsKey(sel)) {
                fCategory.setSelectedItem(d.renamed.get(sel));
            }
            if (saved != null && editingType != null) {
                saved = CustomLibrary.copy(main.library.block(editingType));
            }
            fillList();
            updatePreview();
        }
    }

    private void pickColour() {
        Color base = ownColour != null ? ownColour : main.library.categories.getOrDefault(
                String.valueOf(fCategory.getSelectedItem()), CustomLibrary.DEFAULT_COLOR);
        Object[] opts = {Msg.t("be.pick", "Pick…"), Msg.t("be.useCategory", "Use the category's colour"), Msg.t("dlg.cancel", "Cancel")};
        int c = JOptionPane.showOptionDialog(this, Msg.t("be.colourQ", "This block's colour:"), getTitle(), JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, opts, opts[0]);
        if (c == 0) {
            Color p = JColorChooser.showDialog(this, Msg.t("be.colour", "Colour"), base);
            if (p != null) {
                ownColour = p;
            }
        } else if (c == 1) {
            ownColour = null;
        }
        updateColourButton();
        changed();
    }

    private void updateColourButton() {
        fColour.setText(ownColour == null ? Msg.t("be.catColour", "Category's colour") : CustomLibrary.hex(ownColour));
        fColour.setIcon(new javax.swing.Icon() {
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Color col = ownColour != null ? ownColour : main.library.categories.getOrDefault(
                        String.valueOf(fCategory.getSelectedItem()), CustomLibrary.DEFAULT_COLOR);
                g.setColor(col);
                g.fillRoundRect(x, y, 14, 14, 4, 4);
            }

            public int getIconWidth() {
                return 14;
            }

            public int getIconHeight() {
                return 14;
            }
        });
    }

    // ── small helpers ───────────────────────────────────────────────────────
    private static JTextArea codeArea(int rows) {
        JTextArea a = new JTextArea(rows, 30);
        a.setFont(Theme.MONO_FONT);
        a.setTabSize(2);
        return a;
    }

    private static JScrollPane scroll(JTextArea a) {
        JScrollPane s = new JScrollPane(a);
        s.setPreferredSize(new Dimension(300, a.getRows() * 18 + 8));
        return s;
    }

    private static void onChange(javax.swing.text.JTextComponent t, Runnable r) {
        t.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                r.run();
            }

            public void removeUpdate(DocumentEvent e) {
                r.run();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
    }

    private static JPanel section(String title) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(Theme.BASE);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Theme.SURFACE1),
                title, TitledBorder.LEFT, TitledBorder.TOP, Theme.fontFor(Theme.UI_FONT.deriveFont(Font.BOLD), title), Theme.TEXT),
                new EmptyBorder(2, 6, 6, 6)));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return p;
    }

    private static void grid(JPanel p, int row, String label, JComponent c, String tip) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = row;
        g.insets = new Insets(2, 2, 2, 6);
        g.anchor = GridBagConstraints.NORTHWEST;
        JLabel l = new JLabel(label);
        l.setForeground(Theme.TEXT);
        l.setFont(Theme.fontFor(Theme.UI_FONT, label));
        p.add(l, g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        if (tip != null) {
            c.setToolTipText(tip);
            l.setToolTipText(tip);
        }
        p.add(c, g);
    }

    private static JComponent labelled(String text, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setOpaque(false);
        JLabel l = new JLabel(text);
        l.setForeground(Theme.TEXT);
        p.add(l, BorderLayout.WEST);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    private static JComponent note(String text) {
        JTextArea l = new JTextArea(text) {
            @Override public Dimension getPreferredSize() {
                // wrap to the column, however wide it is
                Container p = getParent();
                int w = p != null && p.getWidth() > 0 ? p.getWidth() - 8 : 480;
                setSize(w, Short.MAX_VALUE);
                Dimension d = super.getPreferredSize();
                return new Dimension(w, d.height);
            }
        };
        l.setLineWrap(true);
        l.setWrapStyleWord(true);
        ((javax.swing.text.DefaultCaret) l.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        l.setEditable(false);
        l.setFocusable(false);
        l.setOpaque(false);
        l.setBorder(BorderFactory.createEmptyBorder(0, 2, 4, 2));
        l.setForeground(Theme.SUBTEXT);
        l.setFont(Theme.fontFor(Theme.UI_FONT.deriveFont(11f), text));
        return l;
    }

    private static JPanel tableButtons(JTable t, DefaultTableModel m, Object[] blank) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        p.setOpaque(false);
        JButton add = Theme.button("+", null, Msg.t("be.addRow", "Add"));
        JButton rem = Theme.button("−", null, Msg.t("be.removeRow", "Remove"));
        JButton up = Theme.button("▲", null, Msg.t("be.up", "Up"));
        JButton dn = Theme.button("▼", null, Msg.t("be.down", "Down"));
        add.addActionListener(e -> {
            m.addRow(blank.clone());
            t.setRowSelectionInterval(m.getRowCount() - 1, m.getRowCount() - 1);
        });
        rem.addActionListener(e -> {
            if (t.isEditing()) {
                t.getCellEditor().stopCellEditing();
            }
            int i = t.getSelectedRow();
            if (i >= 0) {
                m.removeRow(i);
            }
        });
        up.addActionListener(e -> move(t, m, -1));
        dn.addActionListener(e -> move(t, m, 1));
        for (JButton b : new JButton[]{add, rem, up, dn}) {
            p.add(b);
        }
        return p;
    }

    private static void move(JTable t, DefaultTableModel m, int d) {
        if (t.isEditing()) {
            t.getCellEditor().stopCellEditing();
        }
        int i = t.getSelectedRow();
        int j = i + d;
        if (i >= 0 && j >= 0 && j < m.getRowCount()) {
            m.moveRow(i, i, j);
            t.setRowSelectionInterval(j, j);
        }
    }

    /** A table of fields: name, type, default, label, options, socket type, pins. */
    static final class ParamTable extends JPanel {
        final DefaultTableModel model = new DefaultTableModel(new Object[]{
            Msg.t("be.pName", "name"), Msg.t("be.pType", "type"), Msg.t("be.pDefault", "default"),
            Msg.t("be.pLabel", "label"), Msg.t("be.pOptions", "options (a, b, c)"), Msg.t("be.pCheck", "socket gives"),
            Msg.t("be.pPins", "pins")}, 0);
        final JTable table = new JTable(model);

        ParamTable() {
            super(new BorderLayout(0, 4));
            setOpaque(false);
            table.setRowHeight(22);
            table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            table.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(new JComboBox<>(BlockCheck.PARAM_TYPES.toArray(new String[0]))));
            table.getColumnModel().getColumn(5).setCellEditor(new DefaultCellEditor(new JComboBox<>(new String[]{"", "Number", "Boolean", "String"})));
            table.getColumnModel().getColumn(6).setCellEditor(new DefaultCellEditor(new JComboBox<>(new String[]{"", "digital", "analog", "pwm"})));
            int[] w = {80, 80, 70, 80, 120, 70, 60};
            for (int i = 0; i < w.length; i++) {
                table.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
            }
            JScrollPane sp = new JScrollPane(table);
            sp.setPreferredSize(new Dimension(420, 100));
            add(sp, BorderLayout.CENTER);
            add(tableButtons(table, model, new Object[]{"field", "number", "0", "", "", "", ""}), BorderLayout.SOUTH);
        }

        @Override
        public void setEnabled(boolean on) {
            super.setEnabled(on);
            table.setEnabled(on);
            for (Component c : ((JPanel) getComponent(1)).getComponents()) {
                c.setEnabled(on);
            }
        }

        void set(List<Object> params) {
            model.setRowCount(0);
            for (Object o : params) {
                Map<String, Object> p = MiniJson.obj(o);
                if (p == null) {
                    continue;
                }
                List<String> opts = new ArrayList<>();
                for (Object x : MiniJson.arr(p.get("options"))) {
                    opts.add(x instanceof java.math.BigDecimal ? ((java.math.BigDecimal) x).toPlainString() : String.valueOf(x));
                }
                String name = MiniJson.str(p, "name", "");
                String label = MiniJson.str(p, "label", "");
                model.addRow(new Object[]{name, MiniJson.str(p, "type", "expression"), MiniJson.str(p, "default", ""),
                    label.equals(name) ? "" : label, String.join(", ", opts), MiniJson.str(p, "check", ""), MiniJson.str(p, "pins", "")});
            }
        }

        List<Object> get() {
            if (table.isEditing()) {
                table.getCellEditor().stopCellEditing();
            }
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < model.getRowCount(); i++) {
                Map<String, Object> p = new LinkedHashMap<>();
                String name = cell(i, 0);
                p.put("name", name);
                p.put("type", cell(i, 1).isEmpty() ? "expression" : cell(i, 1));
                p.put("default", cell(i, 2));
                if (!cell(i, 3).isEmpty()) {
                    p.put("label", cell(i, 3));
                }
                if (!cell(i, 4).isEmpty()) {
                    List<Object> opts = new ArrayList<>();
                    for (String o : cell(i, 4).split(",")) {
                        if (!o.trim().isEmpty()) {
                            opts.add(o.trim());
                        }
                    }
                    p.put("options", opts);
                }
                if (!cell(i, 5).isEmpty()) {
                    p.put("check", cell(i, 5));
                }
                if (!cell(i, 6).isEmpty()) {
                    p.put("pins", cell(i, 6));
                }
                out.add(p);
            }
            return out;
        }

        private String cell(int r, int c) {
            Object v = model.getValueAt(r, c);
            return v == null ? "" : v.toString().trim();
        }
    }

    /** A panel as wide as its scroll pane (no sideways scrolling). */
    static final class Tracking extends JPanel implements javax.swing.Scrollable {
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 16;
        }

        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height - 32;
        }

        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** The block drawn exactly as on the canvas. */
    static final class PreviewBlock extends JComponent {
        private Block block;

        void show(BlockDefinition d) {
            block = null;
            if (d != null) {
                try {
                    block = new Block(d, (int) BlockShapes.TW + 8, 8);
                    block.layout();
                    setPreferredSize(new Dimension(block.x + block.width + 20, block.totalHeight() + 20));
                } catch (RuntimeException e) {
                    block = null;
                }
            }
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.CRUST);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (block != null) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                BlockRenderer.drawStack(g2, block, false, null, null);
                g2.dispose();
            }
        }
    }

    /** Your categories: add, rename, recolour, delete (an empty one, or moving its blocks). */
    static final class CategoryDialog extends javax.swing.JDialog {
        boolean changed;
        final Map<String, String> renamed = new LinkedHashMap<>();
        private final CustomLibrary lib;
        private final DefaultListModel<String> model = new DefaultListModel<>();
        private final JList<String> cats = new JList<>(model);

        CategoryDialog(JFrame owner, CustomLibrary lib) {
            super(owner, Msg.t("cd.title", "Your categories"), true);
            this.lib = lib;
            setSize(420, 360);
            setLocationRelativeTo(owner);
            JPanel p = new JPanel(new BorderLayout(8, 8));
            p.setBorder(new EmptyBorder(10, 10, 10, 10));
            p.setBackground(Theme.BASE);
            cats.setCellRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) {
                    String name = String.valueOf(v);
                    JLabel c = (JLabel) super.getListCellRendererComponent(l, name + "   (" + lib.countIn(name) + ")", i, s, f);
                    final Color col = lib.categories.getOrDefault(name, CustomLibrary.DEFAULT_COLOR);
                    c.setIcon(new javax.swing.Icon() {
                        public void paintIcon(Component cc, Graphics g, int x, int y) {
                            g.setColor(col);
                            g.fillRoundRect(x, y, 16, 16, 5, 5);
                        }

                        public int getIconWidth() {
                            return 16;
                        }

                        public int getIconHeight() {
                            return 16;
                        }
                    });
                    c.setFont(Theme.fontFor(Theme.UI_FONT, name));
                    return c;
                }
            });
            fill();
            p.add(new JScrollPane(cats), BorderLayout.CENTER);
            JPanel b = new JPanel(new GridLayout(5, 1, 4, 4));
            b.setOpaque(false);
            JButton add = Theme.button(Msg.t("cd.add", "Add…"), null, null);
            JButton ren = Theme.button(Msg.t("cd.rename", "Rename…"), null, null);
            JButton col = Theme.button(Msg.t("cd.colour", "Colour…"), null, null);
            JButton del = Theme.button(Msg.t("cd.delete", "Delete"), null, null);
            JButton done = Theme.button(Msg.t("cd.done", "Done"), null, null);
            add.addActionListener(e -> add());
            ren.addActionListener(e -> rename());
            col.addActionListener(e -> colour());
            del.addActionListener(e -> delete());
            done.addActionListener(e -> dispose());
            for (JButton x : new JButton[]{add, ren, col, del, done}) {
                b.add(x);
            }
            JPanel east = new JPanel(new BorderLayout());
            east.setOpaque(false);
            east.add(b, BorderLayout.NORTH);
            p.add(east, BorderLayout.EAST);
            JLabel n = new JLabel("<html>" + Msg.t("cd.note", "Your blocks appear in these categories in the palette, after the built-in ones, in their colour.") + "</html>");
            n.setForeground(Theme.SUBTEXT);
            p.add(n, BorderLayout.SOUTH);
            setContentPane(p);
        }

        private void fill() {
            String sel = cats.getSelectedValue();
            model.clear();
            for (String c : lib.categories.keySet()) {
                model.addElement(c);
            }
            cats.setSelectedValue(sel != null ? sel : model.isEmpty() ? null : model.get(0), true);
        }

        private String ask(String q, String start) {
            Object v = JOptionPane.showInputDialog(this, q, getTitle(), JOptionPane.PLAIN_MESSAGE, null, null, start);
            return v == null ? null : v.toString().trim();
        }

        private boolean nameOk(String n) {
            if (n == null || n.isEmpty()) {
                return false;
            }
            if (lib.categories.containsKey(n) || isBuiltinCategory(n)) {
                JOptionPane.showMessageDialog(this, Msg.f("cd.taken", "There is already a category '{0}'.", n));
                return false;
            }
            return true;
        }

        private static boolean isBuiltinCategory(String n) {
            for (String k : new String[]{"Control", "Logic", "Math", "Text", "Variables", "Arrays", "Functions", "Arduino I/O",
                "Timing", "Serial", "Servo", "Bitwise", "Otto", "LCD", "NeoPixel", "Sensors", "EEPROM", "WiFi",
                "Motors", "Steppers", "AccelStepper", "Bluetooth", "ESP32 Bluetooth",
                "LED Matrix 8x8", "LED Matrix 16x8", "OLED", "Buzzer"}) {
                if (k.equalsIgnoreCase(n)) {
                    return true;
                }
            }
            return false;
        }

        void add() {
            String n = ask(Msg.t("cd.newName", "Name of the new category:"), "");
            if (nameOk(n)) {
                Color c = JColorChooser.showDialog(this, Msg.t("cd.colour", "Colour…"), CustomLibrary.DEFAULT_COLOR);
                lib.categories.put(n, c == null ? CustomLibrary.DEFAULT_COLOR : c);
                changed = true;
                fill();
                cats.setSelectedValue(n, true);
            }
        }

        void rename() {
            String old = cats.getSelectedValue();
            if (old == null) {
                return;
            }
            String n = ask(Msg.t("cd.renameTo", "New name:"), old);
            if (n != null && !n.equals(old) && nameOk(n)) {
                lib.renameCategory(old, n);
                renamed.put(old, n);
                changed = true;
                fill();
                cats.setSelectedValue(n, true);
            }
        }

        void colour() {
            String c = cats.getSelectedValue();
            if (c == null) {
                return;
            }
            Color p = JColorChooser.showDialog(this, Msg.t("cd.colour", "Colour…"), lib.categories.get(c));
            if (p != null) {
                lib.categories.put(c, p);
                changed = true;
                fill();
            }
        }

        void delete() {
            String c = cats.getSelectedValue();
            if (c == null) {
                return;
            }
            if (lib.categories.size() == 1) {
                JOptionPane.showMessageDialog(this, Msg.t("cd.keepOne", "Keep at least one category (you can rename it)."));
                return;
            }
            int n = lib.countIn(c);
            if (n > 0) {
                List<String> others = new ArrayList<>(lib.categories.keySet());
                others.remove(c);
                Object to = JOptionPane.showInputDialog(this, Msg.f("cd.moveTo", "'{0}' has {1} blocks. Move them to:", c, n),
                        getTitle(), JOptionPane.QUESTION_MESSAGE, null, others.toArray(), others.get(0));
                if (to == null) {
                    return;
                }
                for (Map<String, Object> b : lib.blocks) {
                    if (c.equals(MiniJson.str(b, "category", CustomLibrary.DEFAULT_CATEGORY))) {
                        b.put("category", to.toString());
                    }
                }
            } else if (JOptionPane.showConfirmDialog(this, Msg.f("cd.confirmDelete", "Delete the category '{0}'?", c),
                    getTitle(), JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
                return;
            }
            lib.categories.remove(c);
            changed = true;
            fill();
        }
    }

    // ── Demo hooks (for the promo video) ──
    void demoNew() {
        newBlock();
    }

    /** label, id, tooltip or code. */
    javax.swing.text.JTextComponent demoField(String which) {
        switch (which) {
            case "label": return fLabel;
            case "id": return fType;
            case "tooltip": return fTooltip;
            default: return fCode;
        }
    }

    JButton demoSaveButton() {
        return saveBtn;
    }

    boolean demoSave() {
        return save();
    }
}
