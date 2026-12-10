/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultCaret;
import javax.swing.text.Element;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/**
 * The panel under the editor: "Output" (compile / upload log) and
 * "Serial Monitor" (through arduino-cli monitor, so no serial library).
 */
final class ToolsPanel extends JPanel {

    // ── Compiler output ──────────────────────────────────────────────────────
    /** sketch.ino:12:5: error: 'x' was not declared in this scope */
    static final Pattern DIAG = Pattern.compile(
            "^(.*?\\.ino(?:\\.cpp)?):(\\d+):(?:(\\d+):)?\\s*(fatal error|error|warning|note):\\s*(.*)$");

    enum Kind { NORMAL, DIM, ERROR, WARNING, OK }

    /** Which lines a setting hides: always shown, compile -v only, upload -v only. */
    static final int ALWAYS = 0, VERBOSE_COMPILE = 1, VERBOSE_UPLOAD = 2;

    private static final class Line {
        final String text;
        final Kind kind;
        final int level;

        Line(String text, Kind kind, int level) {
            this.text = text;
            this.kind = kind;
            this.level = level;
        }
    }

    /** Lines from any thread, put into the view in batches by {@link #outTimer} (so a flood can't freeze the window). */
    private final java.util.concurrent.ConcurrentLinkedQueue<Line> incoming = new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** Everything since the last clear (UI thread only), so "Show all" can redraw it. */
    private final java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
    private static final int MAX_LINES = 50_000, MAX_SHOWN_CHARS = 400_000;
    private boolean verboseCompile, verboseUpload;
    private final JCheckBox showAll = new JCheckBox(Msg.t("tp.showAll", "Show all"));
    private final ProgressStrip progress = new ProgressStrip();
    private final Timer outTimer;

    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final JToggleButton outTab, serialTab;
    private boolean wrapOut = true;
    private final JTextPane out = new JTextPane() {
        @Override
        public boolean getScrollableTracksViewportWidth() { // word wrap on/off
            return wrapOut || getParent() == null || getUI().getPreferredSize(this).width <= getParent().getWidth();
        }
    };
    private JScrollPane outScroll;
    private final FindBar outFind = new FindBar(out);
    private final java.util.prefs.Preferences prefs = AppData.prefs();
    private final JCheckBox autoOut = new JCheckBox(Msg.t("sm.autoscroll", "Autoscroll"), true);
    private final JCheckBox wrapBox = new JCheckBox(Msg.t("tp.wrap", "Wrap"), true);
    private final JButton probPrev = Theme.button("▲", null, Msg.t("tp.prevProblemTip", "Previous error or warning (Shift+F8)"));
    private final JButton probNext = Theme.button("▼", null, Msg.t("tp.nextProblemTip", "Next error or warning (F8): also selects its block"));
    private final JLabel probLabel = new JLabel();
    private final JButton copyErrors = Theme.button(Msg.t("tp.copyErrors", "Copy errors"), null,
            Msg.t("tp.copyErrorsTip", "Copy only the errors and warnings, with their code lines (for a forum or chat)"));
    private final JLabel note = new JLabel();
    private final Timer noteTimer = new Timer(3000, e -> setNote(null));
    private int errors, warnings;
    private Object problemMark;
    private int problemAt = -1;
    /** Text size of the Output log and Serial Monitor. */
    static final int FONT_MIN = 9, FONT_MAX = 28;
    private int fontSize;
    private final JButton stop = Theme.button(Msg.t("tp.stop", "Stop"), null, Msg.t("tp.stopTip", "Stop compiling / uploading"));
    private Runnable onStop;
    private IntConsumer onErrorLine;
    private Runnable onClose;

    // ── Serial monitor ───────────────────────────────────────────────────────
    static final int[] BAUDS = {300, 1200, 2400, 4800, 9600, 19200, 38400, 57600, 74880, 115200, 230400, 250000,
        460800, 500000, 921600, 1000000, 2000000};
    private final JTextArea serial = new JTextArea();
    private final FindBar serFind = new FindBar(serial);
    private final JTextField input = new JTextField();
    final JComboBox<String> baud = new JComboBox<>();
    private final JComboBox<String> ending = new JComboBox<>();
    private final JCheckBox autoscroll = new JCheckBox(Msg.t("sm.autoscroll", "Autoscroll"), true);
    private final JCheckBox timestamps = new JCheckBox(Msg.t("sm.timestamp", "Timestamps"), false);
    private final JButton connect = Theme.button("", null, null);
    private final JLabel serialStatus = new JLabel();
    private Process monitor;
    private String monitorPort;
    private final StringBuilder pending = new StringBuilder();
    private boolean atLineStart = true;
    private final Timer flush;
    /** Supplies cli + port when Connect is pressed: returns an error text, or null when started. */
    private java.util.function.Supplier<String> onConnect;

    ToolsPanel() {
        super(new BorderLayout());
        setBackground(Theme.MANTLE);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.SURFACE0));

        // header: tabs + close
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(Theme.MANTLE);
        head.setBorder(new EmptyBorder(3, 8, 3, 8));
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        tabs.setOpaque(false);
        outTab = Theme.toggle(Msg.t("tp.output", "Output"), true, Msg.t("tp.outputTip", "Compile and upload messages"));
        serialTab = Theme.toggle(Msg.t("tp.serial", "Serial Monitor"), false, Msg.t("tp.serialTip", "Talk to the board over USB (Ctrl+Shift+M)"));
        ButtonGroup g = new ButtonGroup();
        g.add(outTab);
        g.add(serialTab);
        outTab.addActionListener(e -> show("out"));
        serialTab.addActionListener(e -> show("serial"));
        tabs.add(outTab);
        tabs.add(serialTab);
        head.add(tabs, BorderLayout.WEST);
        JPanel mid = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        mid.setOpaque(false);
        progress.setVisible(false);
        mid.add(progress);
        head.add(mid, BorderLayout.CENTER);
        JLabel close = new JLabel("×");
        close.setFont(Theme.UI_FONT.deriveFont(16f));
        close.setForeground(Theme.OVERLAY);
        close.setToolTipText(Msg.t("tp.hide", "Hide this panel"));
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (onClose != null) {
                    onClose.run();
                }
            }
        });
        head.add(close, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);

        // Output card
        out.setEditable(false);
        out.setBackground(Theme.CODE_BG);
        out.setForeground(Theme.TEXT);
        out.setFont(Theme.MONO_FONT);
        out.setSelectionColor(Theme.SEL_BG);
        out.setSelectedTextColor(Theme.SEL_FG);
        out.setBorder(new EmptyBorder(6, 8, 6, 8));
        out.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                String line = lineAt(out.viewToModel(e.getPoint()));
                Matcher m = DIAG.matcher(line);
                if (m.matches() && onErrorLine != null) {
                    onErrorLine.accept(Integer.parseInt(m.group(2)));
                }
            }
        });
        out.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                boolean link = DIAG.matcher(lineAt(out.viewToModel(e.getPoint()))).matches();
                out.setCursor(Cursor.getPredefinedCursor(link ? Cursor.HAND_CURSOR : Cursor.TEXT_CURSOR));
            }
        });
        ((DefaultCaret) out.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE); // new text doesn't move a selection
        JPanel outCard = new JPanel(new BorderLayout());
        outScroll = new JScrollPane(out);
        outScroll.setBorder(null);
        JPanel outMid = new JPanel(new BorderLayout());
        outMid.add(outFind, BorderLayout.NORTH);
        outMid.add(outScroll, BorderLayout.CENTER);
        outCard.add(outMid, BorderLayout.CENTER);

        JPanel outBar = new JPanel(new BorderLayout());
        outBar.setBackground(Theme.MANTLE);
        JPanel outLeft = new JPanel();
        outLeft.setLayout(new javax.swing.BoxLayout(outLeft, javax.swing.BoxLayout.X_AXIS)); // never wraps: the note gets "…" instead
        outLeft.setBorder(new EmptyBorder(3, 6, 3, 0));
        outLeft.setOpaque(false);
        probPrev.addActionListener(e -> problem(-1));
        probNext.addActionListener(e -> problem(1));
        probLabel.setForeground(Theme.TEXT);
        copyErrors.addActionListener(e -> copyErrorsOnly());
        note.setForeground(Theme.SUBTEXT);
        noteTimer.setRepeats(false);
        note.setMinimumSize(new java.awt.Dimension(0, 0));
        for (java.awt.Component c : new java.awt.Component[]{probPrev, probLabel, probNext, copyErrors, note}) {
            outLeft.add(c);
            outLeft.add(Box.createHorizontalStrut(6));
        }
        outLeft.add(Box.createHorizontalGlue());
        outBar.add(outLeft, BorderLayout.CENTER);
        JPanel outRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 3));
        outRight.setOpaque(false);
        JButton smaller = Theme.button("A−", null, Msg.t("tp.smallerTip", "Smaller text (Ctrl+−, or Ctrl+mouse wheel)"));
        JButton bigger = Theme.button("A+", null, Msg.t("tp.biggerTip", "Bigger text (Ctrl+=, or Ctrl+mouse wheel)"));
        smaller.addActionListener(e -> setFontSize(fontSize - 1));
        bigger.addActionListener(e -> setFontSize(fontSize + 1));
        outRight.add(smaller);
        outRight.add(bigger);
        wrapBox.setToolTipText(Msg.t("tp.wrapTip", "Wrap long lines (off: scroll sideways)"));
        wrapBox.addActionListener(e -> setWrapOut(wrapBox.isSelected()));
        autoOut.setToolTipText(Msg.t("tp.autoTip", "Keep showing the newest lines (off: stay where you are while a build runs)"));
        autoOut.addActionListener(e -> {
            prefs.putBoolean("outAutoscroll", autoOut.isSelected());
            scrollToEnd();
        });
        showAll.setToolTipText(Msg.t("tp.showAllTip", "Also show the lines verbose output adds (commands, progress), without building again"));
        showAll.addActionListener(e -> redraw());
        for (JCheckBox c : new JCheckBox[]{wrapBox, autoOut, showAll}) {
            c.setOpaque(false);
            c.setForeground(Theme.TEXT);
            outRight.add(c);
        }
        JButton findOut = Theme.button(Msg.t("tp.find", "Find"), null, Msg.t("tp.findTip", "Search the text (Ctrl+F)"));
        findOut.addActionListener(e -> outFind.open());
        JButton copyAll = Theme.button(Msg.t("tp.copyAll", "Copy all"), null, Msg.t("tp.copyAllTip", "Copy everything shown"));
        copyAll.addActionListener(e -> copyAllOut());
        JButton save = Theme.button(Msg.t("tp.save", "Save…"), null, Msg.t("tp.saveTip", "Save the log to a text file"));
        save.addActionListener(e -> saveOutput());
        JButton clearOut = Theme.button(Msg.t("tp.clear", "Clear"), null, Msg.t("tp.clearTip", "Clear (Ctrl+L)"));
        clearOut.addActionListener(e -> clearOutput());
        stop.setEnabled(false);
        stop.addActionListener(e -> {
            if (onStop != null) {
                onStop.run();
            }
        });
        outRight.add(findOut);
        outRight.add(copyAll);
        outRight.add(save);
        outRight.add(stop);
        outRight.add(clearOut);
        outBar.add(outRight, BorderLayout.EAST);
        outCard.add(outBar, BorderLayout.SOUTH);
        out.setComponentPopupMenu(outMenu());
        keys(outCard, outFind, this::clearOutput);
        key(outCard, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0), () -> problem(1));
        key(outCard, KeyStroke.getKeyStroke(KeyEvent.VK_F8, KeyEvent.SHIFT_DOWN_MASK), () -> problem(-1));
        wheelZoom(out, outScroll);
        body.add(outCard, "out");

        // Serial card
        JPanel serCard = new JPanel(new BorderLayout());
        JPanel serBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        serBar.setBackground(Theme.MANTLE);
        connect.addActionListener(e -> toggleConnect());
        serBar.add(connect);
        for (int b : BAUDS) {
            baud.addItem(b + " baud");
        }
        baud.setSelectedItem("9600 baud");
        baud.setToolTipText(Msg.t("sm.baudTip", "Must match Serial.begin() in the sketch"));
        baud.addActionListener(e -> {
            if (isMonitoring()) { // reconnect at the new speed
                String p = monitorPort;
                stopMonitor();
                startMonitorLater(p);
            }
        });
        serBar.add(baud);
        ending.addItem(Msg.t("sm.endNone", "No line ending"));
        ending.addItem(Msg.t("sm.endNL", "New line"));
        ending.addItem(Msg.t("sm.endCR", "Carriage return"));
        ending.addItem(Msg.t("sm.endBoth", "Both NL & CR"));
        ending.setSelectedIndex(1);
        serBar.add(ending);
        for (JCheckBox c : new JCheckBox[]{autoscroll, timestamps}) {
            c.setOpaque(false);
            c.setForeground(Theme.TEXT);
            serBar.add(c);
        }
        autoscroll.addActionListener(e -> ((DefaultCaret) serial.getCaret()).setUpdatePolicy(
                autoscroll.isSelected() ? DefaultCaret.ALWAYS_UPDATE : DefaultCaret.NEVER_UPDATE));
        JButton findSer = Theme.button(Msg.t("tp.find", "Find"), null, Msg.t("tp.findTip", "Search the text (Ctrl+F)"));
        findSer.addActionListener(e -> serFind.open());
        JButton copySer = Theme.button(Msg.t("tp.copyAll", "Copy all"), null, Msg.t("tp.copyAllTip", "Copy everything shown"));
        copySer.addActionListener(e -> copyText(serial.getText(), lineCount(serial.getText())));
        JButton saveSer = Theme.button(Msg.t("tp.save", "Save…"), null, Msg.t("tp.saveTip", "Save the log to a text file"));
        saveSer.addActionListener(e -> saveText(serial.getText(), "serial"));
        JButton clearSer = Theme.button(Msg.t("tp.clear", "Clear"), null, Msg.t("tp.clearTip", "Clear (Ctrl+L)"));
        clearSer.addActionListener(e -> serial.setText(""));
        serBar.add(findSer);
        serBar.add(copySer);
        serBar.add(saveSer);
        serBar.add(clearSer);
        serialStatus.setForeground(Theme.SUBTEXT);
        serBar.add(serialStatus);
        serCard.add(serBar, BorderLayout.NORTH);
        serial.setEditable(false);
        serial.setBackground(Theme.CODE_BG);
        serial.setForeground(Theme.TEXT);
        serial.setFont(Theme.MONO_FONT);
        serial.setSelectionColor(Theme.SEL_BG);
        serial.setSelectedTextColor(Theme.SEL_FG);
        serial.setBorder(new EmptyBorder(6, 8, 6, 8));
        ((DefaultCaret) serial.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
        serial.setLineWrap(prefs.getBoolean("serialWrap", false));
        serial.setWrapStyleWord(true);
        JScrollPane ss = new JScrollPane(serial);
        ss.setBorder(null);
        JPanel serMid = new JPanel(new BorderLayout());
        serMid.add(serFind, BorderLayout.NORTH);
        serMid.add(ss, BorderLayout.CENTER);
        serCard.add(serMid, BorderLayout.CENTER);
        serial.setComponentPopupMenu(serialMenu());
        keys(serCard, serFind, () -> serial.setText(""));
        wheelZoom(serial, ss);
        JPanel send = new JPanel(new BorderLayout(6, 0));
        send.setBackground(Theme.MANTLE);
        send.setBorder(new EmptyBorder(4, 6, 4, 6));
        input.setToolTipText(Msg.t("sm.inputTip", "Text to send — press Enter"));
        input.addActionListener(e -> sendInput());
        JButton sendBtn = Theme.button(Msg.t("sm.send", "Send"), null, null);
        sendBtn.addActionListener(e -> sendInput());
        send.add(input, BorderLayout.CENTER);
        send.add(sendBtn, BorderLayout.EAST);
        serCard.add(send, BorderLayout.SOUTH);
        body.add(serCard, "serial");
        add(body, BorderLayout.CENTER);

        flush = new Timer(40, e -> flushSerial());
        flush.start();
        outTimer = new Timer(60, e -> {
            flushOutput();
            progress.tick();
        });
        outTimer.start();
        updateConnectButton();
        fontSize = Math.max(FONT_MIN, Math.min(FONT_MAX, prefs.getInt("logFontSize", Theme.MONO_FONT.getSize())));
        setFontSize(fontSize);
        wrapBox.setSelected(prefs.getBoolean("outWrap", true));
        setWrapOut(wrapBox.isSelected());
        autoOut.setSelected(prefs.getBoolean("outAutoscroll", true));
        updateProblems();
    }

    void setOnStop(Runnable r) {
        onStop = r;
    }

    void setOnErrorLine(IntConsumer c) {
        onErrorLine = c;
    }

    void setOnClose(Runnable r) {
        onClose = r;
    }

    void setOnConnect(java.util.function.Supplier<String> s) {
        onConnect = s;
    }

    void show(String card) {
        cards.show(body, card);
        ("out".equals(card) ? outTab : serialTab).setSelected(true);
        if ("serial".equals(card)) {
            SwingUtilities.invokeLater(input::requestFocusInWindow);
        }
    }

    boolean isShowingSerial() {
        return serialTab.isSelected();
    }

    // ── Output ───────────────────────────────────────────────────────────────
    void clearOutput() {
        incoming.clear();
        lines.clear();
        out.setText("");
        errors = 0;
        warnings = 0;
        clearProblemMark();
        updateProblems();
    }

    /** Which verbose lines to show (Build settings). Redraws when it changes. */
    void setVerbose(boolean compile, boolean upload) {
        if (compile != verboseCompile || upload != verboseUpload) {
            verboseCompile = compile;
            verboseUpload = upload;
            redraw();
        }
    }

    private boolean visible(Line l) {
        return l.level == ALWAYS || showAll.isSelected()
                || l.level == VERBOSE_COMPILE && verboseCompile || l.level == VERBOSE_UPLOAD && verboseUpload;
    }

    /** Lines kept but not shown at the moment (UI thread). */
    int hiddenCount() {
        flushOutput();
        int n = 0;
        for (Line l : lines) {
            if (!visible(l) && !l.text.trim().isEmpty()) {
                n++;
            }
        }
        return n;
    }

    // ── Log tools: copy, save, find, problems, text size ─────────────────────
    private javax.swing.JPopupMenu outMenu() {
        final javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
        final javax.swing.JMenuItem copy = menuItem(Msg.t("tp.copy", "Copy"), "ctrl C", () -> out.copy());
        final javax.swing.JMenuItem errs = menuItem(Msg.t("tp.copyErrors", "Copy errors"), null, this::copyErrorsOnly);
        final javax.swing.JCheckBoxMenuItem all = new javax.swing.JCheckBoxMenuItem(Msg.t("tp.showAll", "Show all"));
        all.addActionListener(e -> {
            showAll.setSelected(all.isSelected());
            redraw();
        });
        final javax.swing.JCheckBoxMenuItem wrap = new javax.swing.JCheckBoxMenuItem(Msg.t("tp.wrap", "Wrap"));
        wrap.addActionListener(e -> {
            wrapBox.setSelected(wrap.isSelected());
            setWrapOut(wrap.isSelected());
        });
        final javax.swing.JCheckBoxMenuItem auto = new javax.swing.JCheckBoxMenuItem(Msg.t("sm.autoscroll", "Autoscroll"));
        auto.addActionListener(e -> {
            autoOut.setSelected(auto.isSelected());
            prefs.putBoolean("outAutoscroll", auto.isSelected());
            scrollToEnd();
        });
        m.add(copy);
        m.add(menuItem(Msg.t("tp.copyAll", "Copy all"), null, this::copyAllOut));
        m.add(errs);
        m.add(menuItem(Msg.t("tp.selectAll", "Select all"), "ctrl A", () -> {
            out.requestFocusInWindow();
            out.selectAll();
        }));
        m.addSeparator();
        m.add(menuItem(Msg.t("tp.findMenu", "Find…"), "ctrl F", outFind::open));
        m.add(menuItem(Msg.t("tp.nextProblem", "Next error"), "F8", () -> problem(1)));
        m.add(menuItem(Msg.t("tp.prevProblem", "Previous error"), "shift F8", () -> problem(-1)));
        m.add(menuItem(Msg.t("tp.saveMenu", "Save log…"), null, this::saveOutput));
        m.addSeparator();
        m.add(all);
        m.add(wrap);
        m.add(auto);
        m.add(menuItem(Msg.t("tp.bigger", "Bigger text"), "ctrl EQUALS", () -> setFontSize(fontSize + 1)));
        m.add(menuItem(Msg.t("tp.smaller", "Smaller text"), "ctrl MINUS", () -> setFontSize(fontSize - 1)));
        m.add(menuItem(Msg.t("tp.resetSize", "Normal text size"), "ctrl 0", () -> setFontSize(Theme.MONO_FONT.getSize())));
        m.addSeparator();
        m.add(menuItem(Msg.t("tp.clear", "Clear"), "ctrl L", this::clearOutput));
        m.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                copy.setEnabled(out.getSelectionStart() != out.getSelectionEnd());
                errs.setEnabled(errors + warnings > 0 || hasErrorLines());
                all.setSelected(showAll.isSelected());
                wrap.setSelected(wrapOut);
                auto.setSelected(autoOut.isSelected());
            }

            public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
            }

            public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
            }
        });
        return m;
    }

    private javax.swing.JPopupMenu serialMenu() {
        final javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
        final javax.swing.JMenuItem copy = menuItem(Msg.t("tp.copy", "Copy"), "ctrl C", () -> serial.copy());
        final javax.swing.JCheckBoxMenuItem wrap = new javax.swing.JCheckBoxMenuItem(Msg.t("tp.wrap", "Wrap"));
        wrap.addActionListener(e -> {
            serial.setLineWrap(wrap.isSelected());
            prefs.putBoolean("serialWrap", wrap.isSelected());
        });
        m.add(copy);
        m.add(menuItem(Msg.t("tp.copyAll", "Copy all"), null, () -> copyText(serial.getText(), lineCount(serial.getText()))));
        m.add(menuItem(Msg.t("tp.selectAll", "Select all"), "ctrl A", () -> {
            serial.requestFocusInWindow();
            serial.selectAll();
        }));
        m.addSeparator();
        m.add(menuItem(Msg.t("tp.findMenu", "Find…"), "ctrl F", serFind::open));
        m.add(menuItem(Msg.t("tp.saveMenu", "Save log…"), null, () -> saveText(serial.getText(), "serial")));
        m.addSeparator();
        m.add(wrap);
        m.add(menuItem(Msg.t("tp.bigger", "Bigger text"), "ctrl EQUALS", () -> setFontSize(fontSize + 1)));
        m.add(menuItem(Msg.t("tp.smaller", "Smaller text"), "ctrl MINUS", () -> setFontSize(fontSize - 1)));
        m.add(menuItem(Msg.t("tp.resetSize", "Normal text size"), "ctrl 0", () -> setFontSize(Theme.MONO_FONT.getSize())));
        m.addSeparator();
        m.add(menuItem(Msg.t("tp.clear", "Clear"), "ctrl L", () -> serial.setText("")));
        m.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                copy.setEnabled(serial.getSelectionStart() != serial.getSelectionEnd());
                wrap.setSelected(serial.getLineWrap());
            }

            public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
            }

            public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
            }
        });
        return m;
    }

    /** A menu item; {@code keys} is only shown as a hint (the keys are bound on the panel). */
    private static javax.swing.JMenuItem menuItem(String text, String keys, Runnable r) {
        javax.swing.JMenuItem it = new javax.swing.JMenuItem(text);
        if (keys != null) {
            it.setAccelerator(KeyStroke.getKeyStroke(keys));
        }
        it.addActionListener(e -> r.run());
        return it;
    }

    /** Keys while anything in {@code card} has focus (before the window's own shortcuts). */
    private void keys(JPanel card, FindBar find, Runnable clear) {
        key(card, KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK), find::open);
        key(card, KeyStroke.getKeyStroke(KeyEvent.VK_L, KeyEvent.CTRL_DOWN_MASK), clear);
        for (int k : new int[]{KeyEvent.VK_EQUALS, KeyEvent.VK_ADD, KeyEvent.VK_PLUS}) {
            key(card, KeyStroke.getKeyStroke(k, KeyEvent.CTRL_DOWN_MASK), () -> setFontSize(fontSize + 1));
            key(card, KeyStroke.getKeyStroke(k, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK), () -> setFontSize(fontSize + 1));
        }
        for (int k : new int[]{KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT}) {
            key(card, KeyStroke.getKeyStroke(k, KeyEvent.CTRL_DOWN_MASK), () -> setFontSize(fontSize - 1));
        }
        key(card, KeyStroke.getKeyStroke(KeyEvent.VK_0, KeyEvent.CTRL_DOWN_MASK), () -> setFontSize(Theme.MONO_FONT.getSize()));
        key(card, KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, KeyEvent.CTRL_DOWN_MASK), () -> setFontSize(Theme.MONO_FONT.getSize()));
    }

    private static void key(javax.swing.JComponent c, KeyStroke ks, Runnable r) {
        String id = "tp-" + ks;
        c.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(ks, id);
        c.getActionMap().put(id, new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                r.run();
            }
        });
    }

    /** Ctrl+mouse wheel changes the text size; a plain wheel still scrolls. */
    private void wheelZoom(javax.swing.JComponent view, JScrollPane sp) {
        view.addMouseWheelListener(e -> {
            if (e.isControlDown()) {
                setFontSize(fontSize - e.getWheelRotation());
            } else {
                sp.dispatchEvent(SwingUtilities.convertMouseEvent(view, e, sp));
            }
        });
    }

    void setFontSize(int size) {
        fontSize = Math.max(FONT_MIN, Math.min(FONT_MAX, size));
        java.awt.Font f = Theme.MONO_FONT.deriveFont((float) fontSize);
        out.setFont(f);
        serial.setFont(f);
        prefs.putInt("logFontSize", fontSize);
    }

    int fontSize() {
        return fontSize;
    }

    private void setWrapOut(boolean wrap) {
        wrapOut = wrap;
        prefs.putBoolean("outWrap", wrap);
        out.revalidate();
        out.repaint();
    }

    private void setNote(String text) {
        note.setText(text == null ? "" : text);
        note.setFont(Theme.fontFor(Theme.UI_FONT, note.getText()));
        note.setToolTipText(text);
        if (text != null) {
            noteTimer.restart();
        }
    }

    private static int lineCount(String s) {
        if (s.isEmpty()) {
            return 0;
        }
        int n = 1;
        for (int i = 0; i < s.length() - 1; i++) {
            if (s.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    private void copyText(String text, int lineCount) {
        if (text.isEmpty()) {
            setNote(Msg.t("tp.nothing", "Nothing to copy"));
            return;
        }
        try {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
            setNote(Msg.f("tp.copied", "Copied {0} lines", lineCount));
        } catch (IllegalStateException e) { // clipboard busy (another program has it open)
            setNote(Msg.t("tp.clipBusy", "The clipboard is busy: try again"));
        }
    }

    private void copyAllOut() {
        String t = out.getText();
        copyText(t, lineCount(t));
    }

    private boolean hasErrorLines() {
        flushOutput();
        for (Line l : lines) {
            if (l.kind == Kind.ERROR) {
                return true;
            }
        }
        return false;
    }

    private void copyErrorsOnly() {
        flushOutput();
        java.util.List<String> texts = new java.util.ArrayList<>();
        for (Line l : lines) {
            texts.add(l.text);
        }
        String r = errorReport(texts);
        if (r.isEmpty()) {
            setNote(Msg.t("tp.noErrors", "No errors or warnings to copy"));
        } else {
            copyText(r, lineCount(r));
        }
    }

    private static final Pattern IN_WHAT = Pattern.compile("^.*: In [^:]*.*:$");

    /**
     * Just the problems from a build log: error and warning lines, the
     * "In function …" line before a compiler message, the code lines gcc
     * prints under it (indented), and the notes that follow.
     */
    static String errorReport(java.util.List<String> texts) {
        java.util.List<String> keep = new java.util.ArrayList<>();
        boolean inBlock = false;
        for (int i = 0; i < texts.size(); i++) {
            String t = texts.get(i);
            Matcher m = DIAG.matcher(t);
            boolean diag = m.matches();
            Kind k = classify(t);
            if (k == Kind.ERROR || k == Kind.WARNING) {
                if (diag && i > 0 && IN_WHAT.matcher(texts.get(i - 1)).matches()
                        && (keep.isEmpty() || !keep.get(keep.size() - 1).equals(texts.get(i - 1)))) {
                    keep.add(texts.get(i - 1));
                }
                if (keep.isEmpty() || !keep.get(keep.size() - 1).equals(t)) {
                    keep.add(t);
                }
                inBlock = diag;
            } else if (inBlock && diag && m.group(4).equals("note")) {
                keep.add(t);
            } else if (inBlock && !t.trim().isEmpty() && (t.startsWith(" ") || t.startsWith("\t"))) {
                keep.add(t); // the code line and the ^~~~ marker
            } else {
                inBlock = false;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String t : keep) {
            sb.append(t).append('\n');
        }
        return sb.toString();
    }

    /** The log as text: what is shown, or with {@code withHidden} every line kept. */
    String logText(boolean withHidden) {
        flushOutput();
        StringBuilder sb = new StringBuilder();
        for (Line l : lines) {
            if (withHidden || visible(l)) {
                sb.append(l.text).append('\n');
            }
        }
        return sb.toString();
    }

    private void saveOutput() {
        int hidden = hiddenCount();
        javax.swing.JCheckBox withHidden = null;
        if (hidden > 0) {
            withHidden = new javax.swing.JCheckBox("<html>" + Msg.f("tp.saveHidden", "Include the {0} hidden lines", hidden) + "</html>");
        }
        File f = chooseFile("output", withHidden);
        if (f != null) {
            write(f, logText(withHidden != null && withHidden.isSelected()));
        }
    }

    private void saveText(String text, String what) {
        File f = chooseFile(what, null);
        if (f != null) {
            write(f, text);
        }
    }

    private File chooseFile(String what, javax.swing.JComponent extra) {
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser(prefs.get("logDir", AppData.logs().getPath()));
        fc.setDialogTitle(Msg.t("tp.saveMenu", "Save log…"));
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(Msg.t("tp.textFiles", "Text files (*.txt)"), "txt", "log"));
        fc.setSelectedFile(new File(fc.getCurrentDirectory(),
                what + "-" + new SimpleDateFormat("yyyyMMdd-HHmm").format(new Date()) + ".txt"));
        if (extra != null) {
            JPanel acc = new JPanel(new BorderLayout());
            acc.setBorder(new EmptyBorder(0, 10, 0, 0));
            acc.add(extra, BorderLayout.NORTH);
            fc.setAccessory(acc);
        }
        if (fc.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return null;
        }
        File f = fc.getSelectedFile();
        if (!f.getName().contains(".")) {
            f = new File(f.getPath() + ".txt");
        }
        if (f.exists() && javax.swing.JOptionPane.showConfirmDialog(this, Msg.f("tp.replace", "Replace {0}?", f.getName()),
                Msg.t("tp.saveMenu", "Save log…"), javax.swing.JOptionPane.YES_NO_OPTION) != javax.swing.JOptionPane.YES_OPTION) {
            return null;
        }
        prefs.put("logDir", f.getParent() == null ? "" : f.getParent());
        return f;
    }

    private void write(File f, String text) {
        try {
            String nl = System.lineSeparator();
            java.nio.file.Files.write(f.toPath(), (nl.equals("\n") ? text : text.replace("\n", nl)).getBytes(StandardCharsets.UTF_8));
            setNote(Msg.f("tp.saved", "Saved {0}", f.getName()));
        } catch (IOException e) {
            javax.swing.JOptionPane.showMessageDialog(this, Msg.t("err.save", "Could not save:") + "\n" + e.getMessage(),
                    Msg.t("tp.saveMenu", "Save log…"), javax.swing.JOptionPane.ERROR_MESSAGE);
        }
    }

    private void updateProblems() {
        boolean any = errors + warnings > 0;
        probPrev.setVisible(any);
        probNext.setVisible(any);
        probLabel.setVisible(any);
        copyErrors.setVisible(any || hasErrorLinesFast());
        if (any) {
            String e = errors == 1 ? Msg.t("tp.error1", "1 error") : Msg.f("tp.errors", "{0} errors", errors);
            String w = warnings == 1 ? Msg.t("tp.warning1", "1 warning") : Msg.f("tp.warnings", "{0} warnings", warnings);
            probLabel.setText(errors > 0 && warnings > 0 ? e + " · " + w : errors > 0 ? e : w);
            probLabel.setForeground(errors > 0 ? Theme.RED : Theme.YELLOW);
            probLabel.setFont(Theme.fontFor(Theme.UI_FONT, probLabel.getText()));
        }
    }

    /** Any error line among the last few hundred (cheap: for the button's visibility). */
    private boolean hasErrorLinesFast() {
        for (int i = lines.size() - 1; i >= 0 && i >= lines.size() - 400; i--) {
            if (lines.get(i).kind == Kind.ERROR) {
                return true;
            }
        }
        return false;
    }

    private void clearProblemMark() {
        if (problemMark != null) {
            out.getHighlighter().removeHighlight(problemMark);
            problemMark = null;
        }
        problemAt = -1;
    }

    /** Go to the next (1) or previous (-1) compiler error or warning, mark it and select its block. */
    void problem(int dir) {
        flushOutput();
        StyledDocument d = out.getStyledDocument();
        Element root = d.getDefaultRootElement();
        int n = root.getElementCount();
        if (n == 0) {
            return;
        }
        int startIdx = problemAt < 0 ? (dir > 0 ? -1 : n) : root.getElementIndex(Math.min(problemAt, d.getLength()));
        for (int step = 1; step <= n; step++) {
            int idx = Math.floorMod(startIdx + dir * step, n);
            Element el = root.getElement(idx);
            String text;
            try {
                text = d.getText(el.getStartOffset(), el.getEndOffset() - el.getStartOffset()).trim();
            } catch (BadLocationException e) {
                continue;
            }
            Matcher m = DIAG.matcher(text);
            if (m.matches() && (m.group(4).contains("error") || m.group(4).equals("warning"))) {
                clearProblemMark();
                problemAt = el.getStartOffset();
                try {
                    problemMark = out.getHighlighter().addHighlight(el.getStartOffset(), Math.max(el.getStartOffset(), el.getEndOffset() - 1),
                            new FindBar.Mark(m.group(4).contains("error") ? Theme.RED : Theme.YELLOW, true));
                    java.awt.Rectangle r = out.modelToView(el.getStartOffset());
                    if (r != null) {
                        r.grow(0, r.height * 2);
                        out.scrollRectToVisible(r);
                    }
                } catch (BadLocationException ignored) {
                }
                out.repaint(); // (scrolling copies pixels: make sure the old frame is gone)
                if (onErrorLine != null) {
                    onErrorLine.accept(Integer.parseInt(m.group(2)));
                }
                return;
            }
        }
    }

    // ── Progress ─────────────────────────────────────────────────────────────
    /** Show the bar: {@code percent} 0–100, or -1 for a moving bar. Safe from any thread. */
    void progress(String phase, int percent) {
        progress.set(phase, percent, ProgressStrip.RUNNING);
    }

    /** Finish the bar: full green (ok) or red, then hide it after a moment. Safe from any thread. */
    void progressEnd(String text, boolean ok) {
        progress.set(text, 100, ok ? ProgressStrip.OK : ProgressStrip.FAILED);
    }

    void progressHide() {
        progress.set("", 0, ProgressStrip.HIDDEN);
    }

    void setRunning(boolean running) {
        stop.setEnabled(running);
    }

    /** Append a line (safe from any thread). */
    void log(String line, Kind kind) {
        log(line, kind, ALWAYS);
    }

    /** Append a line that shows only with the matching verbose setting (or Show all). Safe from any thread. */
    void log(String line, Kind kind, int level) {
        incoming.add(new Line(line, kind, level));
    }

    /** Move waiting lines into the view: one document change per run of same-looking lines, one scroll. */
    private void flushOutput() {
        if (incoming.isEmpty()) {
            return;
        }
        java.util.List<Line> batch = new java.util.ArrayList<>();
        for (Line l; (l = incoming.poll()) != null;) {
            batch.add(l);
        }
        lines.addAll(batch);
        if (lines.size() > MAX_LINES) {
            lines.subList(0, lines.size() - MAX_LINES).clear();
        }
        append(batch);
    }

    private void redraw() {
        flushOutput();
        out.setText("");
        errors = 0;
        warnings = 0;
        clearProblemMark();
        // the newest lines that fit in the view
        int chars = 0, from = lines.size();
        while (from > 0 && chars < MAX_SHOWN_CHARS - 100_000) {
            Line l = lines.get(from - 1);
            if (visible(l)) {
                chars += l.text.length() + 1;
            }
            from--;
        }
        append(lines.subList(from, lines.size()));
    }

    private void append(java.util.List<Line> batch) {
        StyledDocument d = out.getStyledDocument();
        StringBuilder run = new StringBuilder();
        SimpleAttributeSet runAttr = null;
        try {
            for (Line l : batch) {
                if (!visible(l)) {
                    continue;
                }
                Matcher dm = DIAG.matcher(l.text);
                if (dm.matches()) {
                    if (dm.group(4).contains("error")) {
                        errors++;
                    } else if (dm.group(4).equals("warning")) {
                        warnings++;
                    }
                }
                SimpleAttributeSet a = attrs(l);
                if (runAttr != null && !runAttr.isEqual(a)) {
                    d.insertString(d.getLength(), run.toString(), runAttr);
                    run.setLength(0);
                }
                runAttr = a;
                run.append(l.text).append('\n');
            }
            if (runAttr != null && run.length() > 0) {
                d.insertString(d.getLength(), run.toString(), runAttr);
            }
            if (d.getLength() > MAX_SHOWN_CHARS) {
                Element root = d.getDefaultRootElement();
                int cut = root.getElement(root.getElementIndex(d.getLength() - MAX_SHOWN_CHARS + 100_000)).getEndOffset();
                d.remove(0, Math.min(cut, d.getLength()));
            }
        } catch (BadLocationException ignored) {
        }
        updateProblems();
        scrollToEnd();
    }

    /** With Autoscroll on: show the newest line (without touching a selection). */
    private void scrollToEnd() {
        if (autoOut.isSelected() && outScroll != null) {
            SwingUtilities.invokeLater(() -> {
                javax.swing.JScrollBar b = outScroll.getVerticalScrollBar();
                b.setValue(b.getMaximum());
            });
        }
    }

    private static SimpleAttributeSet attrs(Line l) {
        Kind kind = l.kind;
        String line = l.text;
        {
            SimpleAttributeSet a = new SimpleAttributeSet();
            Color c;
            switch (kind) {
                case DIM: c = Theme.OVERLAY; break;
                case ERROR: c = Theme.RED; break;
                case WARNING: c = Theme.YELLOW; break;
                case OK: c = Theme.GREEN; break;
                default: c = Theme.TEXT; break;
            }
            StyleConstants.setForeground(a, c);
            if (kind == Kind.OK || kind == Kind.ERROR && !DIAG.matcher(line).matches()) {
                StyleConstants.setBold(a, true);
            }
            if (DIAG.matcher(line).matches()) {
                StyleConstants.setUnderline(a, true);
            }
            java.awt.Font ff = Theme.fontFor(Theme.MONO_FONT, line);
            if (ff != Theme.MONO_FONT) { // Sinhala / Tamil messages: a font that has those letters
                StyleConstants.setFontFamily(a, ff.getFamily());
            }
            return a;
        }
    }

    /** Colour for a line arduino-cli printed. */
    static Kind classify(String line) {
        Matcher m = DIAG.matcher(line);
        if (m.matches()) {
            return m.group(4).contains("error") ? Kind.ERROR : m.group(4).equals("warning") ? Kind.WARNING : Kind.DIM;
        }
        String l = line.toLowerCase();
        if (l.startsWith("error") || l.contains("compilation error") || l.startsWith("failed")
                || l.contains("a fatal error occurred") || l.contains("not in sync") || l.contains("can't open device")
                || l.contains("could not open port") || l.contains("no such file or directory")
                || l.contains("not responding") || l.contains("verification error") || l.contains("content mismatch")
                || l.contains("timed out") || l.contains("failed to connect")) {
            return Kind.ERROR;
        }
        if (l.startsWith("warning")) {
            return Kind.WARNING;
        }
        return Kind.NORMAL;
    }

    private String lineAt(int pos) {
        if (pos < 0) {
            return "";
        }
        StyledDocument d = out.getStyledDocument();
        Element root = d.getDefaultRootElement();
        Element el = root.getElement(root.getElementIndex(pos));
        try {
            return d.getText(el.getStartOffset(), el.getEndOffset() - el.getStartOffset()).trim();
        } catch (BadLocationException e) {
            return "";
        }
    }

    // ── Serial monitor ───────────────────────────────────────────────────────
    int baudRate() {
        String s = String.valueOf(baud.getSelectedItem());
        try {
            return Integer.parseInt(s.replaceAll("\\D.*", ""));
        } catch (NumberFormatException e) {
            return 9600;
        }
    }

    void setBaud(int b) {
        String item = b + " baud";
        for (int i = 0; i < baud.getItemCount(); i++) {
            if (baud.getItemAt(i).equals(item)) {
                if (!item.equals(baud.getSelectedItem())) {
                    baud.setSelectedIndex(i);
                }
                return;
            }
        }
    }

    boolean isMonitoring() {
        return monitor != null && monitor.isAlive();
    }

    String monitorPort() {
        return isMonitoring() ? monitorPort : null;
    }

    private void toggleConnect() {
        if (isMonitoring()) {
            stopMonitor();
        } else if (onConnect != null) {
            String err = onConnect.get();
            if (err != null) {
                serialStatus.setText(err);
            }
        }
    }

    /** Open the port through arduino-cli monitor. */
    void startMonitor(ArduinoCli cli, String port) {
        if (monitor != null) { // open again once the old one has let go of the port
            stopMonitor(() -> startMonitor(cli, port));
            return;
        }
        final Process p;
        try {
            p = cli.startMonitor(port, baudRate());
        } catch (IOException e) {
            serialStatus.setText(Msg.f("sm.cantStart", "Could not start the monitor: {0}", e.getMessage()));
            return;
        }
        monitor = p;
        monitorPort = port;
        this.cli = cli;
        serialStatus.setText(Msg.f("sm.connected", "Connected to {0} at {1} baud", port, baudRate()));
        updateConnectButton();
        Thread reader = new Thread(() -> readMonitor(p), "serial-monitor");
        reader.setDaemon(true);
        reader.start();
    }

    private ArduinoCli cli;

    private void startMonitorLater(String port) {
        if (cli != null && port != null) {
            ArduinoCli c = cli;
            Timer t = new Timer(400, e -> startMonitor(c, port));
            t.setRepeats(false);
            t.start();
        }
    }

    /** Close the port. Returns at once; the process is waited for on another thread. */
    void stopMonitor() {
        stopMonitor(null);
    }

    /**
     * Close the port, then run {@code after} on the UI thread once the
     * process has really gone (so an upload can open the port).
     */
    void stopMonitor(Runnable after) {
        final Process p = monitor;
        monitor = null;
        if (p != null) {
            p.destroy();
            serialStatus.setText(Msg.t("sm.disconnected", "Disconnected"));
            Thread t = new Thread(() -> {
                try {
                    if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                        p.destroyForcibly();
                        p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                if (after != null) {
                    SwingUtilities.invokeLater(after);
                }
            }, "serial-monitor-stop");
            t.setDaemon(true);
            t.start();
        } else if (after != null) {
            after.run();
        }
        updateConnectButton();
    }

    private void updateConnectButton() {
        boolean on = isMonitoring();
        connect.setText(on ? Msg.t("sm.disconnect", "Disconnect") : Msg.t("sm.connect", "Connect"));
        connect.setToolTipText(on ? null : Msg.t("sm.connectTip", "Open the port chosen in the toolbar"));
        input.setEnabled(on);
    }

    private void readMonitor(Process p) {
        CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
        ByteBuffer bb = ByteBuffer.allocate(8192);
        CharBuffer cb = CharBuffer.allocate(8192);
        byte[] buf = new byte[4096];
        try (InputStream in = p.getInputStream()) {
            int n;
            while ((n = in.read(buf)) > 0) {
                bb.put(buf, 0, n);
                bb.flip();
                dec.decode(bb, cb, false);
                bb.compact();
                cb.flip();
                String s = cb.toString();
                cb.clear();
                synchronized (pending) {
                    pending.append(s);
                }
            }
        } catch (IOException ignored) {
        }
        int code;
        try {
            code = p.waitFor();
        } catch (InterruptedException e) {
            code = -1;
        }
        final int exit = code;
        SwingUtilities.invokeLater(() -> {
            if (monitor == p) { // ended by itself: unplugged, port busy, …
                monitor = null;
                serialStatus.setText(Msg.f("sm.ended", "Monitor stopped (exit code {0})", exit));
                updateConnectButton();
            }
        });
    }

    private void flushSerial() {
        String s;
        synchronized (pending) {
            if (pending.length() == 0) {
                return;
            }
            s = pending.toString();
            pending.setLength(0);
        }
        s = s.replace("\r\n", "\n").replace('\r', '\n');
        if (timestamps.isSelected()) {
            String ts = new SimpleDateFormat("HH:mm:ss.SSS").format(new Date()) + " -> ";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < s.length(); i++) {
                if (atLineStart) {
                    sb.append(ts);
                }
                char c = s.charAt(i);
                sb.append(c);
                atLineStart = c == '\n';
            }
            s = sb.toString();
        } else if (!s.isEmpty()) {
            atLineStart = s.charAt(s.length() - 1) == '\n';
        }
        serial.append(s);
        int len = serial.getDocument().getLength();
        if (len > 300_000) {
            serial.replaceRange("", 0, len - 200_000);
        }
    }

    private void sendInput() {
        Process p = monitor;
        if (p == null || !p.isAlive()) {
            return;
        }
        String[] endings = {"", "\n", "\r", "\r\n"};
        String text = input.getText() + endings[Math.max(0, ending.getSelectedIndex())];
        try {
            OutputStream os = p.getOutputStream();
            os.write(text.getBytes(StandardCharsets.UTF_8));
            os.flush();
            input.setText("");
        } catch (IOException e) {
            serialStatus.setText(Msg.f("sm.sendFail", "Could not send: {0}", e.getMessage()));
        }
    }
}
