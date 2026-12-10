/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

public class MainWindow extends JFrame {

    private static final String APP = "BlocklySwing";
    private static final int[] GRID_SIZES = {8, 12, 16, 24, 32};

    private final Preferences prefs = AppData.prefs();
    /** One open sketch (tab). */
    private static final class Sketch {
        final BlockCanvas canvas;
        final CanvasPane pane;
        File file;
        String savedJson;
        final int number;
        /** Opened from File → Examples: read-only, Save makes a copy. */
        Examples.Example example;

        Sketch(BlockCanvas c, int number) {
            this.canvas = c;
            this.pane = new CanvasPane(c);
            this.number = number;
        }
    }

    private final List<Sketch> sketches = new ArrayList<>();
    private final JLabel exampleBanner = new JLabel();
    private boolean busy;
    /** The tab being compiled / uploaded (errors are shown there). */
    private Sketch busySketch;
    private final List<JMenuItem> lockedWhileBusy = new ArrayList<>();

    private <T extends JMenuItem> T lock(T mi) {
        lockedWhileBusy.add(mi);
        return mi;
    }
    /** File → Examples reads this folder. */
    File examplesDir = Examples.dir(BlockLoader.locateBlocksDir("blocks"));
    private Sketch active;
    /** The lowest number no open tab uses ("Untitled 1" again once the others are closed). */
    private int nextNumber() {
        int n = 1;
        while (true) {
            boolean used = false;
            for (Sketch sk : sketches) {
                used |= sk.number == n;
            }
            if (!used) {
                return n;
            }
            n++;
        }
    }
    private final CardLayout centerCards = new CardLayout();
    private final JPanel centerPanel = new JPanel(centerCards);
    private final TabStripLayout tabLayout = new TabStripLayout();
    private final JPanel tabStrip = new JPanel(tabLayout);
    private BlockCanvas canvas = new BlockCanvas();
    private CanvasPane canvasPane;
    private Map<String, List<BlockDefinition>> categoriesRef;
    private final CodeView codeView = new CodeView();
    private final FlowchartView flowView = new FlowchartView(canvas.getWorkspace());
    private final CardLayout rightCards = new CardLayout();
    private final JPanel rightBody = new JPanel(rightCards);
    private final CardLayout btnCards = new CardLayout();
    private final JPanel rightBtns = new JPanel(btnCards);
    private final JToggleButton tabCode = Theme.toggle(Msg.t("tab.code", "Code"), true, Msg.t("tab.codeTip", "Arduino code (F7 switches)"));
    private final JToggleButton tabFlow = Theme.toggle(Msg.t("tab.flow", "Flowchart"), false, Msg.t("tab.flowTip", "Flowchart of the program (F7 switches)"));
    {
        tabCode.setIcon(Icons.get("code"));
        tabFlow.setIcon(Icons.get("flowchart"));
        tabCode.setIconTextGap(5);
        tabFlow.setIconTextGap(5);
    }
    private boolean flowVisible;
    private boolean flowFitted;
    private final List<FlowchartView> poppedFlows = new ArrayList<>();
    private final ToolboxPanel toolbox;
    private final JLabel statusLabel = new JLabel();
    private final JLabel savedLabel = new JLabel();
    private final JLabel blockCountLabel = new JLabel();
    private final JLabel warnLabel = new JLabel();
    private final JLabel zoomLabel = new JLabel("100%", SwingConstants.CENTER);
    /** Our boards (boards/*.json) merged with every board Arduino has installed. */
    private List<Board> boards;
    private final List<Board> ownBoards;
    private final JButton boardBtn = Theme.button("", null, null);
    /** Widest the board button may get (long names end in "…"; the tooltip has it all). */
    private int boardBtnMax = 200;
    private JLabel logoLabel, boardLabel;
    private Runnable refitToolbar = () -> { };
    /** Right end of the menu bar: the Arduino installation in use. */
    private final JLabel coreLabel = new JLabel();
    /** Installation shown in the label, worked out when the folders or arduino-cli change. */
    private ArduinoFinder.Install shownInstall, shownCli;
    private Object shownFor;
    // ── Compile / upload / serial (all through arduino-cli) ──
    private ArduinoCli cli;
    private final ToolsPanel tools = new ToolsPanel();
    private JSplitPane splitVert;
    private final JComboBox<Object> portCombo = new JComboBox<>();
    private boolean updatingPorts, refreshingPorts;
    private final JButton verifyBtn = Theme.button("", null, null);
    private final JButton uploadBtn = Theme.button("", null, null);
    private final JButton monitorBtn = Theme.button("", null, null);
    private final JButton portRefreshBtn = Theme.button("", null, null);
    private ArduinoCli.Task task;
    /** Code and block ranges of the last compile, to point errors at blocks. */
    private CodeGenerator.Result lastBuild;
    private final JButton optBtn = Theme.button("", null, null);
    private final JComboBox<String> gridSizeCombo = new JComboBox<>();
    private final List<JRadioButtonMenuItem> gridSizeItems = new ArrayList<>();
    private final JToggleButton.ToggleButtonModel showGridModel = new JToggleButton.ToggleButtonModel();
    private final JToggleButton.ToggleButtonModel snapModel = new JToggleButton.ToggleButtonModel();
    private final CodeGenerator codeGen = new CodeGenerator();
    private final Map<String, BlockDefinition> definitions;

    private JMenuItem miUndo, miRedo;
    private JButton tbUndo, tbRedo;
    private boolean syncing;

    public MainWindow(Map<String, List<BlockDefinition>> categories, List<Board> boards) {
        super(APP);
        for (Map.Entry<String, List<BlockDefinition>> e : categories.entrySet()) {
            builtinCategories.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        library = CustomLibrary.load(CustomLibrary.defaultFile());
        BlockLoader.getWarnings().addAll(library.warnings);
        mergeCustom(categories, BlockLoader.getWarnings());
        this.definitions = BlockLoader.byType(categories);
        this.ownBoards = boards;
        this.boards = Board.merge(boards, ArduinoEnv.current, Msg.t("bp.own", "BlocklySwing boards"));
        setIconImages(Icons.appIcons());
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
                if (busy && JOptionPane.showConfirmDialog(MainWindow.this, Msg.t("busy.exit",
                        "A compile, upload or install is still running. Stop it and exit?"), APP,
                        JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) {
                    return;
                }
                if (confirmAll()) {
                    Autosave.clear();
                    tools.stopMonitor();
                    if (task != null) {
                        task.cancel();
                    }
                    savePrefs();
                    dispose();
                    System.exit(0);
                }
            }
        });
        getContentPane().setBackground(Theme.BASE);
        setMinimumSize(new Dimension(800, 560));
        restoreBounds();

        categoriesRef = categories;
        codeView.setOnBlockClicked(id -> {
            canvas.selectAndReveal(id);
            canvas.requestFocusInWindow();
        });
        flowView.setOnBlockClicked(id -> {
            canvas.selectAndReveal(id);
            canvas.requestFocusInWindow();
        });

        // Grid + board settings (remembered between runs)
        showGridModel.setSelected(prefs.getBoolean("showGrid", true));
        snapModel.setSelected(prefs.getBoolean("snapToGrid", false));
        showGridModel.addItemListener(e -> {
            for (Sketch sk : sketches) {
                sk.canvas.setShowGrid(showGridModel.isSelected());
            }
            savePrefs();
        });
        snapModel.addItemListener(e -> {
            for (Sketch sk : sketches) {
                sk.canvas.setSnapToGrid(snapModel.isSelected());
            }
            statusLabel.setText(snapModel.isSelected()
                    ? "  " + Msg.t("st.snapOn", "Snap to grid on — free blocks land on grid points")
                    : "  " + Msg.t("st.snapOff", "Snap to grid off"));
            savePrefs();
        });
        // first sketch
        Sketch first = new Sketch(canvas, nextNumber());
        canvasPane = first.pane;
        sketches.add(first);
        active = first;
        wire(first);
        Board start = findBoard(prefs.get("board", null), prefs.get("boardFqbn", null));
        selectBoard(start != null ? start : this.boards.get(0));

        toolbox = new ToolboxPanel(categories, canvas);
        toolbox.setBoard(canvas.getBoard());
        centerPanel.add(first.pane, "s" + first.number);

        setJMenuBar(buildMenu());
        add(buildToolbar(), BorderLayout.NORTH);

        // ── Right panel: Code | Flowchart ─────────────────────────────────
        ButtonGroup tabs = new ButtonGroup();
        tabs.add(tabCode);
        tabs.add(tabFlow);
        tabCode.addActionListener(e -> showRight(false));
        tabFlow.addActionListener(e -> showRight(true));
        JPanel tabRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        tabRow.setOpaque(false);
        tabRow.add(tabCode);
        tabRow.add(tabFlow);

        JPanel codeBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        codeBtns.setOpaque(false);
        JButton copy = Theme.iconTextButton("copy", Msg.t("code.copy", "Copy"),
                Msg.t("code.copyTip", "Copy the sketch (Ctrl+Shift+C)"));
        copy.addActionListener(e -> copyCode());
        JButton export = Theme.iconTextButton("export", Msg.t("code.export", ".ino"),
                Msg.t("code.exportTip", "Save as an Arduino sketch (Ctrl+E)"));
        export.addActionListener(e -> exportIno());
        codeBtns.add(copy);
        codeBtns.add(export);

        JPanel flowBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        flowBtns.setOpaque(false);
        JButton pop = Theme.iconButton("popout", "Pop", Msg.t("fc.popTip", "Open the flowchart in its own window (it stays live)"));
        pop.addActionListener(e -> popOutFlowchart());
        JButton fit = Theme.iconButton("zoom_fit", "Fit", Msg.t("fc.fit", "Fit flowchart to panel"));
        fit.addActionListener(e -> flowView.fit());
        JButton z100 = Theme.iconButton("reset_view", "100%", Msg.t("fc.actual", "Actual size"));
        z100.addActionListener(e -> flowView.setScale(1.0));
        final JButton exp = Theme.iconTextButton("export", Msg.t("fc.export", "Export…"),
                Msg.t("fc.exportTip", "Save the flowchart as PNG, SVG or PDF"));
        exp.addActionListener(e -> {
            JPopupMenu m = new JPopupMenu();
            JMenuItem pngItem = new JMenuItem(Msg.t("m.exportPng", "Export flowchart as PNG…"));
            pngItem.addActionListener(a2 -> exportFlowchart(false));
            JMenuItem svgItem = new JMenuItem(Msg.t("m.exportSvg", "Export flowchart as SVG…"));
            svgItem.addActionListener(a2 -> exportFlowchart(true));
            JMenuItem pdfItem = new JMenuItem(Msg.t("m.exportPdf", "Export flowchart as PDF…"));
            pdfItem.addActionListener(a2 -> exportFlowchart("pdf"));
            m.add(pngItem);
            m.add(svgItem);
            m.add(pdfItem);
            m.show(exp, 0, exp.getHeight());
        });
        flowBtns.add(pop);
        flowBtns.add(fit);
        flowBtns.add(z100);
        flowBtns.add(exp);

        rightBtns.setOpaque(false);
        rightBtns.add(codeBtns, "code");
        rightBtns.add(flowBtns, "flow");

        JPanel codeHeader = new JPanel(new BorderLayout());
        codeHeader.setBackground(Theme.MANTLE);
        codeHeader.setBorder(new EmptyBorder(5, 8, 5, 8));
        codeHeader.add(tabRow, BorderLayout.WEST);
        codeHeader.add(rightBtns, BorderLayout.EAST);
        // Narrow panel or long labels (Sinhala/Tamil): drop button text, icons stay, nothing overlaps
        final AbstractButton[] squeeze = {exp, export, copy, tabFlow, tabCode};
        final String[] fullText = new String[squeeze.length];
        for (int i = 0; i < squeeze.length; i++) {
            fullText[i] = squeeze[i].getText();
            if (squeeze[i].getToolTipText() == null) {
                squeeze[i].setToolTipText(fullText[i]);
            }
        }
        final Runnable fitHeader = () -> {
            for (int i = 0; i < squeeze.length; i++) {
                squeeze[i].setText(fullText[i]);
            }
            int avail = codeHeader.getWidth() - codeHeader.getInsets().left - codeHeader.getInsets().right;
            for (int i = 0; i < squeeze.length
                    && tabRow.getPreferredSize().width + rightBtns.getPreferredSize().width + 6 > avail; i++) {
                squeeze[i].setText("");
            }
            codeHeader.revalidate();
            codeHeader.repaint();
        };
        codeHeader.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                SwingUtilities.invokeLater(fitHeader);
            }
        });

        JScrollPane flowScroll = new JScrollPane(flowView);
        flowScroll.setBorder(null);
        flowScroll.getViewport().setBackground(Theme.BASE);
        flowScroll.getVerticalScrollBar().setUnitIncrement(24);
        flowScroll.getHorizontalScrollBar().setUnitIncrement(24);
        rightBody.add(codeView, "code");
        rightBody.add(flowScroll, "flow");

        JPanel codePanel = new JPanel(new BorderLayout());
        codePanel.setBackground(Theme.CRUST);
        codePanel.setPreferredSize(new Dimension(420, 0));
        codePanel.add(codeHeader, BorderLayout.NORTH);
        codePanel.add(rightBody, BorderLayout.CENTER);

        tabStrip.setBackground(Theme.MANTLE);
        tabStrip.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.SURFACE0));
        tabStrip.addMouseWheelListener(e -> cycleTab(e.getWheelRotation() > 0 ? 1 : -1)); // wheel over the tabs switches them
        JPanel centerWrap = new JPanel(new BorderLayout());
        JPanel tabsAndBanner = new JPanel(new BorderLayout());
        tabsAndBanner.add(tabStrip, BorderLayout.NORTH);
        exampleBanner.setOpaque(true);
        exampleBanner.setBackground(Theme.MANTLE);
        exampleBanner.setForeground(Theme.YELLOW);
        exampleBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.SURFACE0), BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        exampleBanner.setVisible(false);
        tabsAndBanner.add(exampleBanner, BorderLayout.SOUTH);
        centerWrap.add(tabsAndBanner, BorderLayout.NORTH);
        centerWrap.add(centerPanel, BorderLayout.CENTER);
        refreshTabs();
        final JSplitPane splitRight = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, centerWrap, codePanel);
        Theme.flatten(splitRight);
        splitRight.setResizeWeight(1.0);
        JSplitPane splitMain = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, toolbox, splitRight);
        Theme.flatten(splitMain);
        splitMain.setResizeWeight(0.0);
        splitVert = new JSplitPane(JSplitPane.VERTICAL_SPLIT, splitMain, tools);
        splitVert.setResizeWeight(1.0);
        splitVert.setBorder(null);
        Theme.flatten(splitVert);
        tools.setVisible(false);
        splitVert.setDividerSize(0);
        tools.setOnClose(this::hideTools);
        tools.setOnStop(() -> {
            if (task != null) {
                task.cancel();
            }
        });
        tools.setOnErrorLine(this::jumpToCodeLine);
        tools.setOnConnect(this::connectMonitor);
        tools.setVerbose(prefs.getBoolean("verboseCompile", false), prefs.getBoolean("verboseUpload", false));
        if (AppData.fellBack()) { // e.g. installed under Program Files: say where the files went
            SwingUtilities.invokeLater(() -> statusLabel.setText("  " + Msg.f("st.dataFallback",
                    "Can't write next to the app: settings and builds are kept in {0}", AppData.dir().getPath())));
        }
        add(splitVert, BorderLayout.CENTER);
        cli = findCli();
        updateBoardButtons();
        addWindowFocusListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowGainedFocus(java.awt.event.WindowEvent e) {
                refreshPorts(); // a board may have been plugged in meanwhile
            }
        });
        add(buildStatusBar(), BorderLayout.SOUTH);

        bindGlobalKeys();
        new javax.swing.Timer(60_000, e -> autosaveNow()).start();
        installDropTarget();
        if (prefs.getBoolean("showFlowchart", false)) {
            showRight(true);
        }
        active.savedJson = canvas.toWorkspaceJson();
        refresh();
        SwingUtilities.invokeLater(() -> {
            int codeW = prefs.getInt("codeWidth", 420);
            splitRight.setDividerLocation(Math.max(300, splitRight.getWidth() - codeW));
            splitRight.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e ->
                    prefs.putInt("codeWidth", splitRight.getWidth() - splitRight.getDividerLocation()));
            canvasPane.sync();
        });
    }

    /** Hook a sketch's canvas up to the window. */
    private void wire(final Sketch sk) {
        final BlockCanvas c = sk.canvas;
        c.setDefinitions(definitions);
        c.setOnExportListener(this::exportBlocks);
        c.setOnChangeListener(roots -> {
            if (c == canvas) {
                refresh();
            }
            refreshTabs();
        });
        c.setOnSelectionListener(() -> {
            if (c != canvas) {
                return;
            }
            updateStatus();
            Block b = c.getPrimarySelection();
            codeView.highlightBlock(b == null ? -1 : b.id);
            flowView.setSelected(b == null ? -1 : b.id);
            for (FlowchartView v : poppedFlows) {
                v.setSelected(b == null ? -1 : b.id);
            }
        });
        c.setOnViewListener(() -> {
            if (c != canvas) {
                sk.pane.sync();
                return;
            }
            zoomLabel.setText(Math.round(c.getScale() * 100) + "%");
            sk.pane.sync();
        });
        c.setOnPaletteListener(() -> {
            if (c == canvas && toolbox != null) {
                toolbox.refreshPalette();
            }
        });
        c.setShowGrid(prefs.getBoolean("showGrid", true));
        c.setSnapToGrid(prefs.getBoolean("snapToGrid", false));
        c.setGridSize(prefs.getInt("gridSize", 24));
        c.setGridStyle("LINES".equals(prefs.get("gridStyle", "DOTS"))
                ? BlockCanvas.GridStyle.LINES : BlockCanvas.GridStyle.DOTS);
        c.setShowMinimap(prefs.getBoolean("minimap", true));
        c.setBoard(canvas != null && canvas.getBoard() != null ? canvas.getBoard() : boards.get(0));
        sk.savedJson = c.toWorkspaceJson();
    }

    /** The board saved as name + fqbn: same name and fqbn, else same name, else same fqbn. */
    private Board findBoard(String name, String fqbn) {
        String base = fqbn == null ? null : Board.baseOf(fqbn);
        if (name != null && base != null) {
            for (Board b : boards) {
                if (b.name.equals(name) && b.baseFqbn().equals(base)) {
                    return b;
                }
            }
        }
        if (name != null) {
            for (Board b : boards) {
                if (b.name.equals(name)) {
                    return b;
                }
            }
        }
        if (base != null && !base.isEmpty()) {
            for (Board b : boards) {
                if (b.baseFqbn().equals(base)) {
                    return b;
                }
            }
        }
        return null;
    }

    /** Board of an opened sketch; says so when it isn't available here. */
    private void selectSavedBoard(String name, String fqbn, String fileName) {
        if (name == null && fqbn == null) {
            return;
        }
        Board b = findBoard(name, fqbn);
        if (b == null) {
            statusLabel.setText("  " + Msg.f("bp.missing", "{0} was made for \"{1}\", which isn't installed here — using {2}",
                    fileName, name != null ? name : fqbn, canvas.getBoard().name));
            return;
        }
        selectBoard(b);
    }

    private void selectBoard(Board pick) {
        canvas.setBoard(pick);
        if (toolbox != null) {
            toolbox.setBoard(pick);
        }
        updateBoardButtons();
        refitToolbar.run(); // a longer board name may need room
    }

    /** Board button text, and the Options button for boards with menus. */
    private void updateBoardButtons() {
        Board b = canvas.getBoard();
        boardBtn.setFont(Theme.fontFor(Theme.UI_FONT, b.name));
        boardBtn.setText(ellipsize(b.name, boardBtn.getFontMetrics(boardBtn.getFont()), boardBtnMax - 44));
        String fq = b.fqbnWith(canvas.getBoardOptions());
        boardBtn.setToolTipText("<html>" + esc(b.name) + (fq.isEmpty() ? "" : "<br><span style='color:gray'>" + esc(fq) + "</span>")
                + "<br>" + esc(Msg.t("tt.boardPick", "Click to choose another board")) + "</html>");
        updateCoreLabel(b);
        boolean menus = !b.menus().isEmpty();
        optBtn.setVisible(menus);
        if (menus) {
            StringBuilder sb = new StringBuilder("<html>");
            for (ArduinoEnv.Menu m : b.menus()) {
                String v = b.chosenOption(m, canvas.getBoardOptions());
                sb.append(esc(m.label)).append(": <b>").append(esc(m.options.get(v))).append("</b><br>");
            }
            optBtn.setToolTipText(sb.append("</html>").toString());
        }
    }

    /** Shorten {@code s} with "…" to fit {@code px} pixels. */
    static String ellipsize(String s, java.awt.FontMetrics fm, int px) {
        if (fm.stringWidth(s) <= px) {
            return s;
        }
        String e = "\u2026";
        int n = s.length();
        while (n > 1 && fm.stringWidth(s.substring(0, n).trim() + e) > px) {
            n--;
        }
        return s.substring(0, n).trim() + e;
    }

    /**
     * Make the toolbar fit the window: drop the least important parts one by
     * one (they are all in the menus too); if it still doesn't fit, the layout
     * puts the right-hand group on a second row. Nothing overlaps.
     */
    private void fitToolbar(JPanel bar, JPanel left, JPanel right) {
        int avail = bar.getWidth() - bar.getInsets().left - bar.getInsets().right;
        if (avail <= 0) {
            return;
        }
        // everything back to full size
        logoLabel.setText(APP);
        boardLabel.setVisible(true);
        zoomLabel.setVisible(true);
        gridSizeCombo.setVisible(true);
        portCombo.setPreferredSize(new Dimension(150, 28));
        boardBtnMax = 200;
        updateBoardButtons();
        Runnable[] steps = {
            () -> logoLabel.setText(null),
            () -> boardLabel.setVisible(false),
            () -> zoomLabel.setVisible(false),
            () -> gridSizeCombo.setVisible(false),
            () -> {
                boardBtnMax = 150;
                updateBoardButtons();
            },
            () -> portCombo.setPreferredSize(new Dimension(112, 28)),
            () -> {
                boardBtnMax = 120;
                updateBoardButtons();
            }};
        for (Runnable step : steps) {
            if (left.getPreferredSize().width + right.getPreferredSize().width + TwoSideLayout.GAP <= avail) {
                break;
            }
            step.run();
        }
        left.revalidate();
        right.revalidate();
        bar.revalidate();
        bar.repaint();
    }

    /** Left group at the left, right group at the right; a second row when both don't fit. */
    static final class TwoSideLayout implements java.awt.LayoutManager {
        static final int GAP = 12;

        private boolean fits(java.awt.Container p) {
            Component l = p.getComponent(0), r = p.getComponent(1);
            Insets in = p.getInsets();
            int w = p.getWidth() - in.left - in.right;
            return w <= 0 || l.getPreferredSize().width + r.getPreferredSize().width + GAP <= w;
        }

        public Dimension preferredLayoutSize(java.awt.Container p) {
            Component l = p.getComponent(0), r = p.getComponent(1);
            Insets in = p.getInsets();
            Dimension lp = l.getPreferredSize(), rp = r.getPreferredSize();
            int h = fits(p) ? Math.max(lp.height, rp.height) : lp.height + rp.height + 4;
            return new Dimension(lp.width + rp.width + GAP + in.left + in.right, h + in.top + in.bottom);
        }

        public Dimension minimumLayoutSize(java.awt.Container p) {
            return new Dimension(0, preferredLayoutSize(p).height);
        }

        public void layoutContainer(java.awt.Container p) {
            Component l = p.getComponent(0), r = p.getComponent(1);
            Insets in = p.getInsets();
            Dimension lp = l.getPreferredSize(), rp = r.getPreferredSize();
            int w = p.getWidth() - in.left - in.right;
            if (fits(p)) {
                int h = Math.max(lp.height, rp.height);
                l.setBounds(in.left, in.top + (h - lp.height) / 2, lp.width, lp.height);
                r.setBounds(p.getWidth() - in.right - rp.width, in.top + (h - rp.height) / 2, rp.width, rp.height);
            } else {
                l.setBounds(in.left, in.top, Math.min(lp.width, w), lp.height);
                int rw = Math.min(rp.width, w);
                r.setBounds(p.getWidth() - in.right - rw, in.top + lp.height + 4, rw, rp.height);
            }
        }

        public void addLayoutComponent(String name, Component c) {
        }

        public void removeLayoutComponent(Component c) {
        }
    }

    /**
     * "Arduino: Arduino IDE 2.3.4" — the installation in use (a portable IDE
     * 1.x when its folders are used, else the one arduino-cli comes from,
     * else the IDE 1.x folder). The tooltip has its folders and this board's core.
     */
    private void updateCoreLabel(Board b) {
        final ArduinoEnv env = ArduinoEnv.current;
        Object key = java.util.Arrays.asList(env, cli);
        if (!key.equals(shownFor)) { // folders or arduino-cli changed: work out the installation again
            shownFor = key;
            shownInstall = null;
            shownCli = cli == null ? null : ArduinoFinder.forCli(cli.exe);
            // where the board cores come from: a portable or installed IDE 1.x, or IDE 2's folders
            if (env != null && env.ideDir != null) {
                shownInstall = ArduinoFinder.identify(env.ideDir);
            }
            if (shownInstall == null && env != null && env.dataDir != null) {
                if (shownCli != null && shownCli.kind == ArduinoFinder.Kind.IDE2) {
                    shownInstall = shownCli;
                } else if (ArduinoFinder.quickIfDone() == null) {
                    shownFor = null; // look again once the background search (started in main) is done
                } else {
                    for (ArduinoFinder.Install in : ArduinoFinder.quickIfDone()) {
                        if (in.kind == ArduinoFinder.Kind.IDE2) {
                            shownInstall = in; // IDE 2 keeps its cores in this Arduino15 folder
                            break;
                        }
                    }
                }
            }
            final ArduinoFinder.Install sc = shownCli;
            final ArduinoCli c = cli;
            if (sc != null && sc.kind == ArduinoFinder.Kind.CLI && sc.version.isEmpty() && c != null) {
                new Thread(() -> { // arduino-cli's version needs a run of it: not on the UI thread
                    String v = c.version();
                    SwingUtilities.invokeLater(() -> {
                        sc.version = v;
                        updateCoreLabel(canvas.getBoard());
                    });
                }, "cli-version").start();
            }
        }
        StringBuilder tip = new StringBuilder("<html>");
        String main = shownInstall != null ? ArduinoFinder.shortName(shownInstall)
                : env != null && env.found() && env.dataDir != null ? env.dataDir.getName() : null;
        boolean sameAsCli = shownInstall != null && shownCli != null && shownInstall.folder.equals(shownCli.folder);
        String cliPart = shownCli == null || sameAsCli ? null : ArduinoFinder.shortName(shownCli);
        if (main != null) {
            coreLabel.setText(Msg.f("inst.label", "Arduino: {0}", main + (cliPart != null ? "  ·  " + cliPart : "")));
        } else if (cliPart != null) {
            coreLabel.setText(Msg.f("inst.noBoards", "{0} · no board cores found", cliPart));
        } else {
            coreLabel.setText(Msg.t("core.noArduino", "Arduino not found"));
        }
        if (shownInstall != null) {
            tip.append("<b>").append(esc(ArduinoFinder.shortName(shownInstall))).append("</b> ")
                    .append(esc(shownInstall.folder.getPath())).append("<br>");
        }
        boolean ok = env != null && env.found();
        coreLabel.setForeground(ok && cli != null ? Theme.SUBTEXT : Theme.YELLOW);
        if (env != null && env.dataDir != null) {
            tip.append(esc(Msg.f("inst.data", "Boards: {0} ({1} cores, {2} boards)", env.dataDir.getPath(),
                    env.platforms.size(), env.boardCount()))).append("<br>");
        }
        if (env != null && env.sketchbookDir != null) {
            tip.append(esc(Msg.f("inst.sketchbook", "Libraries: {0}", new File(env.sketchbookDir, "libraries").getPath()))).append("<br>");
        }
        if (env != null && env.ideDir != null) {
            tip.append(esc(Msg.f("inst.ide", "IDE 1.x folder: {0}", env.ideDir.getPath()))).append("<br>");
        }
        tip.append("arduino-cli: ").append(esc(cli != null ? cli.exe.getPath() : Msg.t("sm.noCli", "arduino-cli not found"))).append("<br>");
        if (b.installed != null) {
            ArduinoEnv.Platform p = b.installed.platform;
            tip.append(esc(Msg.f("inst.core", "This board's core: {0}", p.vendor + ":" + p.arch
                    + (p.version.isEmpty() ? "" : " " + p.version))));
        } else if (ok) {
            tip.append("<span style='color:#d08000'>").append(esc(Msg.t("core.missingTip",
                    "This board's core isn't installed: add it with the Arduino IDE's Boards Manager."))).append("</span>");
        } else {
            tip.append(esc(Msg.t("core.noArduinoTip", "Click to find your Arduino installation.")));
        }
        tip.append("<br><span style='color:gray'>").append(esc(Msg.t("core.click", "Click to change the Arduino folders"))).append("</span></html>");
        coreLabel.setToolTipText(tip.toString());
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The board picker (search, favourites, every installed board). */
    private void chooseBoard() {
        if (refuseWhileBusy()) {
            return;
        }
        BoardPicker.Result r = BoardPicker.show(this, boards, canvas.getBoard(), prefs, this::arduinoFolders);
        if (r.board != null && r.board != canvas.getBoard()) {
            selectBoard(r.board);
            canvas.setBoardOptions(new java.util.LinkedHashMap<String, String>()); // defaults of the new board
            savePrefs();
            refresh();
        }
        updateBoardButtons();
    }

    /** Pop-up with one sub-menu per board option (Flash Size, CPU Frequency…). */
    private void showBoardOptions() {
        if (refuseWhileBusy()) {
            return;
        }
        final Board b = canvas.getBoard();
        JPopupMenu pm = new JPopupMenu();
        for (final ArduinoEnv.Menu m : b.menus()) {
            String cur = b.chosenOption(m, canvas.getBoardOptions());
            JMenu sub = new JMenu(m.label + ":  " + m.options.get(cur));
            for (final Map.Entry<String, String> o : m.options.entrySet()) {
                JMenuItem it = new JMenuItem(o.getValue(), o.getKey().equals(cur) ? SymbolIcon.CHECK : SymbolIcon.BLANK);
                it.addActionListener(e -> {
                    java.util.Map<String, String> opts = new java.util.LinkedHashMap<>(canvas.getBoardOptions());
                    opts.put(m.id, o.getKey());
                    canvas.setBoardOptions(opts);
                    updateBoardButtons();
                    refresh();
                });
                sub.add(it);
            }
            pm.add(sub);
        }
        pm.addSeparator();
        JMenuItem reset = new JMenuItem(Msg.t("bo.reset", "Reset to Arduino's defaults"));
        reset.addActionListener(e -> {
            canvas.setBoardOptions(new java.util.LinkedHashMap<String, String>());
            updateBoardButtons();
            refresh();
        });
        pm.add(reset);
        pm.show(optBtn, 0, optBtn.getHeight());
    }

    /**
     * Arduino folders dialog (blank = find automatically), then scan again.
     * Returns the new board list, or null when cancelled.
     */
    private List<Board> arduinoFolders() {
        if (refuseWhileBusy()) {
            return null;
        }
        String[][] rows = {
            {"arduinoData", Msg.t("af.data", "Arduino data folder (Arduino15, has packages/)")},
            {"arduinoSketchbook", Msg.t("af.sketchbook", "Sketchbook folder (has libraries/)")},
            {"arduinoIde", Msg.t("af.ide", "Arduino IDE 1.x install folder (optional)")},
            {"arduinoCli", Msg.t("af.cli", "arduino-cli program (for compile, upload, serial monitor)")}};
        final Object[] got;
        try {
            got = inBackground(Msg.t("st.readingArduino", "Reading the Arduino folders…"), () -> {
                File c = ArduinoCli.locate(null);
                if (c == null) {
                    for (ArduinoFinder.Install in : ArduinoFinder.quick()) {
                        if (in.cli != null) {
                            c = in.cli;
                            break;
                        }
                    }
                }
                return new Object[]{scanArduino("", "", ""), c};
            });
        } catch (Exception e) {
            error(e.toString());
            return null;
        }
        ArduinoEnv auto = (ArduinoEnv) got[0];
        File autoCli = (File) got[1];
        File[] found = {auto.dataDir, auto.sketchbookDir, auto.ideDir, autoCli};
        JPanel p = new JPanel(new java.awt.GridBagLayout());
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.gridx = 0;
        c.fill = java.awt.GridBagConstraints.HORIZONTAL;
        c.insets = new java.awt.Insets(2, 0, 2, 0);
        final JTextField[] fields = new JTextField[rows.length];
        for (int i = 0; i < rows.length; i++) {
            c.gridy = i * 3;
            c.gridwidth = 2;
            c.insets = new java.awt.Insets(i == 0 ? 0 : 10, 0, 2, 0);
            p.add(new JLabel(rows[i][1]), c);
            c.insets = new java.awt.Insets(2, 0, 2, 0);
            c.gridwidth = 1;
            c.gridy = i * 3 + 1;
            c.weightx = 1;
            fields[i] = new JTextField(prefs.get(rows[i][0], ""), 40);
            p.add(fields[i], c);
            c.gridx = 1;
            c.weightx = 0;
            JButton browse = new JButton(Msg.t("af.browse", "Browse…"));
            final JTextField tf = fields[i];
            browse.addActionListener(e -> {
                JFileChooser fc = new JFileChooser(tf.getText().isEmpty() ? null : tf.getText());
                fc.setFileSelectionMode(tf == fields[3] ? JFileChooser.FILES_ONLY : JFileChooser.DIRECTORIES_ONLY);
                if (fc.showOpenDialog(p) == JFileChooser.APPROVE_OPTION) {
                    tf.setText(fc.getSelectedFile().getPath());
                }
            });
            p.add(browse, c);
            c.gridx = 0;
            c.gridy = i * 3 + 2;
            c.gridwidth = 2;
            JLabel hint = new JLabel(found[i] != null ? Msg.f("af.auto", "Leave blank to use: {0}", found[i].getPath())
                    : Msg.t("af.none", "Not found automatically"));
            hint.setForeground(Theme.SUBTEXT);
            p.add(hint, c);
        }
        // "Find installations…": search this computer and fill the fields from one
        JPanel outer = new JPanel(new BorderLayout(0, 12));
        JPanel findRow = new JPanel(new BorderLayout(10, 0));
        JButton findBtn = new JButton(Msg.t("af.find", "Find installations…"));
        JLabel findHint = new JLabel(Msg.t("af.findHint", "Search for Arduino IDE 2, IDE 1.x (also portable) and arduino-cli"));
        findHint.setForeground(Theme.SUBTEXT);
        findRow.add(findBtn, BorderLayout.WEST);
        findRow.add(findHint, BorderLayout.CENTER);
        findBtn.addActionListener(e -> {
            findBtn.setEnabled(false);
            findHint.setText(Msg.t("af.searching", "Searching…"));
            p.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            new Thread(() -> {
                final List<ArduinoFinder.Install> all = ArduinoFinder.findAll(true);
                SwingUtilities.invokeLater(() -> {
                    p.setCursor(Cursor.getDefaultCursor());
                    findBtn.setEnabled(true);
                    findHint.setText(Msg.f("af.foundN", "{0} found", all.size()));
                    ArduinoFinder.Install in = pickInstall(p, all);
                    if (in != null) {
                        fields[0].setText(path(in.dataDir));
                        fields[1].setText(path(in.sketchbook));
                        fields[2].setText(path(in.ideDir));
                        fields[3].setText(path(in.cli));
                    }
                });
            }, "find-arduino").start();
        });
        outer.add(findRow, BorderLayout.NORTH);
        outer.add(p, BorderLayout.CENTER);
        int ok = JOptionPane.showConfirmDialog(this, outer, Msg.t("af.title", "Arduino folders"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) {
            return null;
        }
        for (int i = 0; i < rows.length; i++) {
            prefs.put(rows[i][0], fields[i].getText().trim());
        }
        cli = findCli();
        rescanArduino();
        refreshPorts();
        return boards;
    }

    /** Let the user choose one of the installations found (null: cancelled or none). */
    private ArduinoFinder.Install pickInstall(Component parent, List<ArduinoFinder.Install> all) {
        if (all.isEmpty()) {
            JOptionPane.showMessageDialog(parent, Msg.t("af.noneFound",
                    "No Arduino installation was found.\nInstall Arduino IDE 2 from arduino.cc, or point the fields to your folders."),
                    APP, JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        final JList<ArduinoFinder.Install> list = new JList<>(all.toArray(new ArduinoFinder.Install[0]));
        list.setSelectedIndex(0);
        list.setCellRenderer((l, in, idx, sel, focus) -> {
            JLabel lb = new JLabel("<html><b>" + esc(ArduinoFinder.shortName(in)) + "</b>"
                    + "&nbsp;&nbsp;<span style='color:gray'>" + esc(in.folder.getPath()) + "</span><br>"
                    + esc(Msg.f("af.detail", "{0} board cores · arduino-cli: {1}", in.cores(),
                            in.cli != null ? Msg.t("af.yes", "yes") : Msg.t("af.no", "no")))
                    + (in.dataDir != null ? "&nbsp;·&nbsp;" + esc(in.dataDir.getPath()) : "") + "</html>");
            lb.setBorder(new EmptyBorder(5, 8, 5, 8));
            lb.setOpaque(true);
            lb.setBackground(sel ? Theme.SEL_BG : Theme.MANTLE);
            lb.setForeground(sel ? Theme.SEL_FG : Theme.TEXT);
            return lb;
        });
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(620, Math.min(320, 60 + all.size() * 46)));
        int ok = JOptionPane.showConfirmDialog(parent, sp, Msg.t("af.pick", "Use which installation?"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return ok == JOptionPane.OK_OPTION ? list.getSelectedValue() : null;
    }

    /** Read Arduino's folders again and rebuild the board list (keeps each tab's board). */
    /**
     * Run {@code work} on a background thread and wait for it while the
     * window keeps repainting (a secondary event loop), so slow disks or many
     * cores don't freeze it. For work whose result is needed right away.
     */
    private <T> T inBackground(String status, java.util.concurrent.Callable<T> work) throws Exception {
        final java.awt.SecondaryLoop loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        final Object[] result = new Object[1];
        final Exception[] failed = new Exception[1];
        String oldStatus = statusLabel.getText();
        statusLabel.setText("  " + status);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        Thread t = new Thread(() -> {
            try {
                result[0] = work.call();
            } catch (Exception e) {
                failed[0] = e;
            } finally {
                loop.exit();
            }
        }, "background-work");
        t.setDaemon(true);
        t.start();
        if (!loop.enter()) { // (exit came first: already finished)
            t.join();
        }
        setCursor(Cursor.getDefaultCursor());
        statusLabel.setText(oldStatus);
        if (failed[0] != null) {
            throw failed[0];
        }
        @SuppressWarnings("unchecked")
        T r = (T) result[0];
        return r;
    }

    private void rescanArduino() {
        try {
            ArduinoEnv.current = inBackground(Msg.t("st.readingArduino", "Reading the Arduino folders…"), () -> scanArduino(prefs));
        } catch (Exception e) {
            error(e.toString());
            return;
        }
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try {
            boards = Board.merge(ownBoards, ArduinoEnv.current, Msg.t("bp.own", "BlocklySwing boards"));
            for (Sketch sk : sketches) {
                Board old = sk.canvas.getBoard();
                Board now = findBoard(old.name, old.fqbn);
                sk.canvas.setBoard(now != null ? now : boards.get(0));
                sk.canvas.refreshChecks();
            }
            selectBoard(canvas.getBoard());
            refresh();
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    static ArduinoEnv scanArduino(java.util.prefs.Preferences p) {
        return scanArduino(p.get("arduinoData", ""), p.get("arduinoSketchbook", ""), p.get("arduinoIde", ""));
    }

    /** Arduino's folders: the given ones, or (all blank) found automatically. */
    static ArduinoEnv scanArduino(String d, String s, String i) {
        ArduinoEnv env = ArduinoEnv.scan(d, s, i);
        if (!env.found() && d.isEmpty() && s.isEmpty() && i.isEmpty()) {
            // not in the usual places: ask the finder (installed programs, portable copies…)
            for (ArduinoFinder.Install in : ArduinoFinder.quick()) {
                if (in.cores() > 0) {
                    ArduinoEnv e2 = ArduinoEnv.scan(path(in.dataDir), path(in.sketchbook), path(in.ideDir));
                    if (e2.found()) {
                        return e2;
                    }
                }
            }
        }
        return env;
    }

    private static String path(File f) {
        return f == null ? "" : f.getPath();
    }

    /** arduino-cli from the setting, the usual places, or any installation the finder sees. */
    private ArduinoCli findCli() {
        String set = prefs.get("arduinoCli", "");
        ArduinoCli c = ArduinoCli.find(set);
        if (c == null && set.isEmpty()) {
            for (ArduinoFinder.Install in : ArduinoFinder.quick()) {
                if (in.cli != null) {
                    return ArduinoCli.find(in.cli.getPath());
                }
            }
        }
        return c;
    }

    // ── Menus ────────────────────────────────────────────────────────────────
    // ══ Compile · upload · serial monitor (arduino-cli) ══════════════════════
    private JMenu buildSketchMenu() {
        JMenu m = menu(Msg.t("m.sketch", "Sketch"), KeyEvent.VK_S);
        m.add(lock(item(Msg.t("m.verify", "Verify / Compile"), null, "ctrl R", () -> build(false))));
        m.add(lock(item(Msg.t("m.upload", "Upload"), null, "ctrl U", () -> build(true))));
        m.addSeparator();
        final JMenu ports = new JMenu(Msg.t("m.port", "Port"));
        ports.addMenuListener(new javax.swing.event.MenuListener() {
            public void menuSelected(javax.swing.event.MenuEvent e) {
                ports.removeAll();
                String cur = selectedPort();
                for (int i = 0; i < portCombo.getItemCount(); i++) {
                    final Object o = portCombo.getItemAt(i);
                    if (o instanceof ArduinoCli.Port) {
                        JMenuItem it = new JMenuItem(o.toString(),
                                ((ArduinoCli.Port) o).address.equals(cur) ? SymbolIcon.CHECK : SymbolIcon.BLANK);
                        it.addActionListener(a -> portCombo.setSelectedItem(o));
                        ports.add(it);
                    }
                }
                if (ports.getItemCount() == 0) {
                    JMenuItem none = new JMenuItem(Msg.t("port.none", "No port"));
                    none.setEnabled(false);
                    ports.add(none);
                }
                ports.addSeparator();
                JMenuItem rf = new JMenuItem(Msg.t("m.refreshPorts", "Refresh ports"));
                rf.setAccelerator(KeyStroke.getKeyStroke("F5"));
                rf.addActionListener(a -> refreshPortsNow());
                ports.add(rf);
            }
            public void menuDeselected(javax.swing.event.MenuEvent e) { }
            public void menuCanceled(javax.swing.event.MenuEvent e) { }
        });
        m.add(lock(ports));
        m.add(lock(item(Msg.t("m.serial", "Serial Monitor"), null, "ctrl shift M", this::openSerialMonitor)));
        m.add(item(Msg.t("m.output", "Show output"), null, null, () -> showTools("out")));
        m.addSeparator();
        final JCheckBoxMenuItem ask = new JCheckBoxMenuItem(Msg.t("m.askUpload",
                "Ask me to put the board in upload mode first"), prefs.getBoolean("askUploadMode", false));
        ask.setToolTipText(Msg.t("m.askUploadTip", "For boards without auto-reset, e.g. ESP-01 programmers (hold FLASH while plugging in)"));
        ask.addActionListener(e -> prefs.putBoolean("askUploadMode", ask.isSelected()));
        m.add(lock(ask));
        m.add(lock(item(Msg.t("m.buildSettings", "Build settings…"), null, null, this::buildSettings)));
        m.add(lock(item(Msg.t("m.installLibs", "Install missing libraries…"), null, null, this::installMissingLibraries)));
        m.add(lock(item(Msg.t("bp.folders", "Arduino folders…"), null, null, () -> arduinoFolders())));
        return m;
    }

    /** arduino-cli, or a message saying how to get it. */
    private boolean needCli() {
        if (cli == null) {
            cli = findCli();
        }
        if (cli == null) {
            JOptionPane.showMessageDialog(this, Msg.t("cli.missing",
                    "arduino-cli wasn't found.\n\nInstall Arduino IDE 2 (it includes arduino-cli), or arduino-cli itself,\nthen set its location in Sketch > Arduino folders… if it isn't found by itself."),
                    APP, JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    private void showTools(String card) {
        if (!tools.isVisible()) {
            tools.setVisible(true);
            splitVert.setDividerSize(6);
            int h = prefs.getInt("toolsHeight", 230);
            splitVert.setDividerLocation(Math.max(150, splitVert.getHeight() - h));
        }
        tools.show(card);
    }

    private void hideTools() {
        if (tools.isVisible()) {
            prefs.putInt("toolsHeight", splitVert.getHeight() - splitVert.getDividerLocation());
            tools.setVisible(false);
            splitVert.setDividerSize(0);
        }
    }

    /**
     * While compiling, uploading or installing: lock everything that could change
     * what that task works on (port, board and its options, Arduino folders, build
     * settings, libraries, the Serial Monitor, another compile).
     */
    private void setBusy(boolean busy) {
        this.busy = busy;
        busySketch = busy ? active : null;
        for (JComponent c : new JComponent[]{verifyBtn, uploadBtn, monitorBtn, portCombo, portRefreshBtn, boardBtn, optBtn}) {
            if (c instanceof AbstractButton && ((AbstractButton) c).getIcon() != null) {
                ((AbstractButton) c).setDisabledIcon(faded(((AbstractButton) c).getIcon()));
            }
            c.setEnabled(!busy);
        }
        for (JMenuItem mi : lockedWhileBusy) {
            mi.setEnabled(!busy);
        }
        String why = Msg.t("busy.tip", "Locked while compiling, uploading or installing");
        portCombo.setToolTipText(busy ? why : Msg.t("tt.port", "Serial port of the board (USB)"));
        tools.setRunning(busy);
    }

    /** An icon drawn at a third of its strength (our symbol icons don't grey out by themselves). */
    private static javax.swing.Icon faded(final javax.swing.Icon i) {
        return new javax.swing.Icon() {
            public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.35f));
                i.paintIcon(c, g2, x, y);
                g2.dispose();
            }
            public int getIconWidth() { return i.getIconWidth(); }
            public int getIconHeight() { return i.getIconHeight(); }
        };
    }

    /** True while a compile, upload or library install runs (the Block Editor asks too). */
    boolean isBusy() {
        return busy;
    }

    /** The Block Editor's Test compile takes the same lock. */
    void setBusyFor(boolean b) {
        setBusy(b);
        tools.setRunning(false); // its Stop button is for the main window's own tasks
    }

    /** Refuse (with a status message) when a task is running. */
    private boolean refuseWhileBusy() {
        if (busy) {
            statusLabel.setText("  " + Msg.t("busy.wait", "Wait until the compile / upload / install has finished (or stop it)."));
            Toolkit.getDefaultToolkit().beep();
        }
        return busy;
    }

    /** A folder name arduino-cli accepts (letters, digits, _; not starting with a digit). */
    static String sketchName(String tab) {
        String n = tab.replaceAll("[^A-Za-z0-9_]", "_").replaceAll("_+", "_").replaceAll("^_|_$", "");
        if (n.isEmpty() || !Character.isLetter(n.charAt(0))) {
            n = "sketch_" + n;
        }
        return n;
    }

    /** Compile (then upload, when asked) the active sketch. */
    private void build(final boolean thenUpload) {
        if (task != null && task.isRunning() || refuseWhileBusy()) {
            return;
        }
        // names nobody declared: say so first (no arduino-cli or port needed for that)
        if (refuseUndeclared(codeGen.generate(canvas.getWorkspace(), canvas.getBoard(), true), sketchName(tabName(active)))) {
            return;
        }
        if (!needCli()) {
            return;
        }
        if (!offerLibraries(thenUpload)) {
            return;
        }
        final Board b = canvas.getBoard();
        final String fqbn = b.fqbnWith(canvas.getBoardOptions());
        if (fqbn.isEmpty()) {
            error(Msg.f("cli.noFqbn", "\"{0}\" has no fqbn, so arduino-cli can't build for it.", b.name));
            return;
        }
        final String port = selectedPort();
        if (thenUpload && port == null) {
            refreshPorts();
            JOptionPane.showMessageDialog(this, Msg.t("cli.noPort",
                    "No port is chosen.\nPlug in the board, then pick its port in the toolbar."), APP,
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        final CodeGenerator.Result r = codeGen.generate(canvas.getWorkspace(), b, true);
        String name = sketchName(tabName(active));
        File base = AppData.build();
        final File sketchDir = new File(new File(base, "sketches"), name);
        final File buildDir = new File(new File(base, "out"), name);
        try {
            Files.createDirectories(sketchDir.toPath());
            Files.createDirectories(buildDir.toPath());
            Files.write(new File(sketchDir, name + ".ino").toPath(), r.code.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            error(Msg.t("err.save", "Could not save:") + "\n" + ex.getMessage());
            return;
        }
        lastBuild = r;
        showTools("out");
        tools.clearOutput();
        ArduinoEnv env = ArduinoEnv.current;
        if (env != null && env.found() && b.installed == null) {
            tools.log(Msg.f("cli.noCore", "Note: Arduino has no core installed for {0} ({1}). Install it with the Boards Manager if compiling fails.",
                    b.name, Board.baseOf(fqbn)), ToolsPanel.Kind.WARNING);
        }
        // always -v: its stage lines drive the progress bar; the Output panel hides
        // them unless verbose output is on (or Show all is ticked)
        List<String> args = ArduinoCli.compileArgs(fqbn, buildDir, sketchDir, warningsLevel(), true);
        tools.log("> arduino-cli " + String.join(" ", args), ToolsPanel.Kind.DIM);
        statusLabel.setText("  " + Msg.f("st.compiling", "Compiling for {0}…", b.name));
        setBusy(true);
        final CliProgress prog = new CliProgress(CliProgress.Mode.COMPILE);
        tools.progress(prog.phase(), prog.percent());
        final int[] firstError = {-1};
        final StringBuilder sizes = new StringBuilder();
        final boolean[] missingCore = {false};
        task = cli.run(args, line -> {
            ToolsPanel.Kind k = ToolsPanel.classify(line);
            tools.log(line, k, CliProgress.compileVerboseOnly(line) && k != ToolsPanel.Kind.ERROR
                    ? ToolsPanel.VERBOSE_COMPILE : ToolsPanel.ALWAYS);
            if (prog.line(line)) {
                tools.progress(prog.phase(), prog.percent());
            }
            java.util.regex.Matcher m = ToolsPanel.DIAG.matcher(line);
            if (firstError[0] < 0 && m.matches() && m.group(4).contains("error")) {
                firstError[0] = Integer.parseInt(m.group(2));
            }
            if (line.startsWith("Sketch uses") || line.startsWith("Global variables use")) {
                sizes.append(sizes.length() == 0 ? "" : "  ·  ").append(shortSize(line));
            }
            if (line.contains("Platform '") && line.contains("not found") || line.contains("platform not installed")) {
                missingCore[0] = true;
            }
        }, code -> SwingUtilities.invokeLater(() -> {
            if (code == 0) {
                tools.log(Msg.t("cli.compiled", "Done compiling."), ToolsPanel.Kind.OK);
                statusLabel.setText("  " + Msg.t("cli.compiled", "Done compiling.") + "  " + sizes);
                if (thenUpload) {
                    uploadNow(fqbn, port, sketchDir, buildDir);
                    return;
                }
                tools.progressEnd(Msg.t("cli.compiled", "Done compiling."), true);
            } else if (code == -1) {
                tools.log(Msg.t("cli.stopped", "Stopped."), ToolsPanel.Kind.WARNING);
                statusLabel.setText("  " + Msg.t("cli.stopped", "Stopped."));
                tools.progressHide();
            } else {
                tools.log(Msg.t("cli.compileFail", "Compilation failed."), ToolsPanel.Kind.ERROR);
                tools.progressEnd(Msg.t("cli.compileFail", "Compilation failed."), false);
                hiddenHint();
                if (missingCore[0]) {
                    tools.log(Msg.f("cli.installCore", "Install the board's core in the Arduino IDE (Boards Manager), or run: arduino-cli core install {0}",
                            fqbn.split(":")[0] + ":" + fqbn.split(":")[1]), ToolsPanel.Kind.WARNING);
                }
                if (busySketch != null && busySketch != active && sketches.contains(busySketch)) {
                    activate(busySketch); // the errors belong to the sketch that was compiled
                }
                if (firstError[0] > 0 && sketches.contains(busySketch)) {
                    jumpToCodeLine(firstError[0]); // (changes the status text, so first)
                }
                statusLabel.setText("  " + Msg.t("cli.compileFail", "Compilation failed.")
                        + (firstError[0] > 0 ? "  " + Msg.t("cli.clickError", "Click an underlined error to find its block.") : ""));
            }
            setBusy(false);
        }));
    }

    /**
     * Names nobody declared stop the build: list them in the Output panel as
     * clickable errors (F8, Copy errors work too) and select the first block.
     */
    private boolean refuseUndeclared(CodeGenerator.Result r, String sketch) {
        Workspace ws = canvas.getWorkspace();
        ws.validate();
        List<Block> bad = new ArrayList<>();
        for (Block x : ws.allBlocks()) {
            if ((!x.undeclared.isEmpty() || !x.blockers.isEmpty()) && !x.isEffectivelyDisabled()) {
                bad.add(x);
            }
        }
        if (bad.isEmpty()) {
            return false;
        }
        lastBuild = r;
        showTools("out");
        tools.clearOutput();
        tools.log(Msg.t("nc.title2", "Not compiled: some blocks need fixing first."), ToolsPanel.Kind.ERROR);
        for (Block x : bad) {
            int line = 1;
            int[] rg = r.ranges.get(x.id);
            if (rg != null) {
                for (int i = 0; i < rg[0] && i < r.code.length(); i++) {
                    if (r.code.charAt(i) == '\n') {
                        line++;
                    }
                }
            }
            for (String n : x.undeclared) {
                tools.log(sketch + ".ino:" + line + ":1: error: " + (n.isEmpty()
                        ? Msg.t("nc.noVar", "no variable is chosen in this block")
                        : Msg.f("nc.line", "'{0}' isn't declared: right-click the block to declare it or pick another name", n)),
                        ToolsPanel.Kind.ERROR);
            }
            for (String msg : x.blockers) {
                tools.log(sketch + ".ino:" + line + ":1: error: " + msg, ToolsPanel.Kind.ERROR);
            }
        }
        tools.log(Msg.t("nc.hint", "Click a line (or press F8) to go to its block. Fix them, then Verify again."), ToolsPanel.Kind.DIM);
        tools.progressEnd(Msg.t("nc.bar2", "Not compiled: blocks need fixing"), false);
        statusLabel.setText("  " + Msg.t("nc.title2", "Not compiled: some blocks need fixing first."));
        canvas.selectAndReveal(bad.get(0).id);
        refresh();
        return true;
    }

    /** After a failure: say how many lines the verbose settings hide, if any. */
    private void hiddenHint() {
        int n = tools.hiddenCount();
        if (n > 0) {
            tools.log(Msg.f("cli.hidden", "{0} more lines are hidden: tick Show all (below) to see them.", n), ToolsPanel.Kind.DIM);
        }
    }

    private String warningsLevel() {
        String w = prefs.get("warnings", "default");
        return java.util.Arrays.asList("none", "default", "more", "all").contains(w) ? w : "default";
    }

    /** Sketch → Build settings…: verbose output, compiler warnings, verify, build cache. */
    private void buildSettings() {
        if (refuseWhileBusy()) {
            return;
        }
        JCheckBox vc = new JCheckBox(Msg.t("bs.verboseCompile", "compiling"), prefs.getBoolean("verboseCompile", false));
        JCheckBox vu = new JCheckBox(Msg.t("bs.verboseUpload", "uploading"), prefs.getBoolean("verboseUpload", false));
        vu.setToolTipText(Msg.t("bs.verboseUploadTip", "ESP8266 boards then print every byte sent (--trace): very long"));
        String[] levels = {"none", "default", "more", "all"};
        String[] names = {Msg.t("bs.wNone", "None"), Msg.t("bs.wDefault", "Default"), Msg.t("bs.wMore", "More"), Msg.t("bs.wAll", "All")};
        JComboBox<String> warn = new JComboBox<>(names);
        warn.setSelectedIndex(java.util.Arrays.asList(levels).indexOf(warningsLevel()));
        JCheckBox verify = new JCheckBox(Msg.t("bs.verify", "Verify the code after uploading"), prefs.getBoolean("verifyUpload", true));
        verify.setToolTipText(Msg.t("bs.verifyTip", "Read the flash back and compare (slower, catches bad uploads)"));
        JButton clean = new JButton(Msg.t("bs.clean", "Delete compiled files"));
        clean.setToolTipText(Msg.t("bs.cleanTip", "The next compile starts from scratch (slower once). Try this if a build behaves oddly."));
        final File out = new File(AppData.build(), "out");
        clean.setEnabled(task == null || !task.isRunning());
        clean.addActionListener(e -> {
            clean.setEnabled(false);
            clean.setText(Msg.t("bs.cleaning", "Deleting…"));
            Thread t = new Thread(() -> {
                deleteTree(out);
                SwingUtilities.invokeLater(() -> clean.setText(Msg.t("bs.cleaned", "Deleted")));
            }, "clean-build");
            t.setDaemon(true);
            t.start();
        });

        JPanel p = new JPanel(new java.awt.GridBagLayout());
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.anchor = java.awt.GridBagConstraints.WEST;
        c.insets = new java.awt.Insets(4, 0, 4, 12);
        c.gridx = 0;
        c.gridy = 0;
        p.add(new JLabel(Msg.t("bs.verbose", "Show verbose output while:")), c);
        c.gridx = 1;
        JPanel vp = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        vp.add(vc);
        vp.add(Box.createHorizontalStrut(12));
        vp.add(vu);
        p.add(vp, c);
        c.gridx = 0;
        c.gridy++;
        p.add(new JLabel(Msg.t("bs.warnings", "Compiler warnings:")), c);
        c.gridx = 1;
        p.add(warn, c);
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        p.add(verify, c);
        c.gridy++;
        c.insets = new java.awt.Insets(12, 0, 4, 0);
        p.add(clean, c);
        c.gridy++;
        c.insets = new java.awt.Insets(10, 0, 0, 0);
        JLabel note = new JLabel("<html><div style='width:360px'>" + esc(Msg.t("bs.note",
                "Progress is shown either way. Lines hidden by these settings are kept: tick Show all in the Output panel to see them."))
                + "</div></html>");
        note.setForeground(Theme.SUBTEXT);
        p.add(note, c);
        if (JOptionPane.showConfirmDialog(this, p, Msg.t("bs.title", "Build settings"), JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        prefs.putBoolean("verboseCompile", vc.isSelected());
        prefs.putBoolean("verboseUpload", vu.isSelected());
        prefs.put("warnings", levels[Math.max(0, warn.getSelectedIndex())]);
        prefs.putBoolean("verifyUpload", verify.isSelected());
        tools.setVerbose(vc.isSelected(), vu.isSelected());
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (!java.nio.file.Files.isSymbolicLink(k.toPath())) {
                    deleteTree(k);
                } else {
                    k.delete();
                }
            }
        }
        f.delete();
    }

    /** "Sketch uses 924 bytes (2%) of program storage space…" → "924 bytes (2%) flash". */
    private static String shortSize(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("use[s]? (\\d+) bytes \\((\\d+)%\\)").matcher(line);
        if (!m.find()) {
            return line;
        }
        return m.group(1) + " bytes (" + m.group(2) + "%) " + (line.startsWith("Sketch") ? "flash" : "RAM");
    }

    private void uploadNow(String fqbn, final String port, File sketchDir, File buildDir) {
        final boolean resume = port.equals(tools.monitorPort());
        if (resume) { // the port can only be open once: upload when the monitor has let go of it
            tools.progress(Msg.t("pr.closingMonitor", "Closing the Serial Monitor"), -1);
            tools.stopMonitor(() -> uploadNow2(fqbn, port, sketchDir, buildDir, true));
        } else {
            uploadNow2(fqbn, port, sketchDir, buildDir, false);
        }
    }

    private void uploadNow2(String fqbn, final String port, File sketchDir, File buildDir, final boolean resume) {
        if (prefs.getBoolean("askUploadMode", false)) {
            int ok = JOptionPane.showConfirmDialog(this, Msg.t("cli.askMode",
                    "Put the board in upload mode now\n(e.g. hold FLASH / GPIO0 low while plugging in the USB, or while pressing reset),\nthen click OK."),
                    APP, JOptionPane.OK_CANCEL_OPTION, JOptionPane.INFORMATION_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) {
                setBusy(false);
                tools.progressHide();
                if (resume) {
                    tools.startMonitor(cli, port);
                }
                return;
            }
        }
        final boolean verbose = prefs.getBoolean("verboseUpload", false);
        // avrdude only draws its progress bar with -v: add it, and hide the extra lines unless verbose is on
        final boolean forced = !verbose && CliProgress.needsVerboseForProgress(fqbn);
        List<String> args = ArduinoCli.uploadArgs(fqbn, port, buildDir, sketchDir, verbose || forced,
                prefs.getBoolean("verifyUpload", true));
        tools.log("> arduino-cli " + String.join(" ", args), ToolsPanel.Kind.DIM);
        statusLabel.setText("  " + Msg.f("st.uploading", "Uploading to {0}…", port));
        final CliProgress prog = new CliProgress(CliProgress.Mode.UPLOAD);
        final String up = Msg.t("pr.upload", "Upload: {0}");
        tools.progress(Msg.f("pr.upload", up, prog.phase()), prog.percent());
        final boolean[] busyPort = {false};
        task = cli.run(args, line -> {
            ToolsPanel.Kind k = ToolsPanel.classify(line);
            boolean extra = verbose ? false : forced ? !CliProgress.forcedVerboseWorthShowing(line)
                    : CliProgress.uploadProgressLine(line);
            tools.log(line, k, extra ? ToolsPanel.VERBOSE_UPLOAD : ToolsPanel.ALWAYS);
            if (prog.line(line)) {
                tools.progress(Msg.f("pr.upload", up, prog.phase()), prog.percent());
            }
            String l = line.toLowerCase();
            if (l.contains("access is denied") || l.contains("resource busy") || l.contains("permission denied")) {
                busyPort[0] = true;
            }
        }, part -> {
            if (prog.partial(part)) {
                tools.progress(Msg.f("pr.upload", up, prog.phase()), prog.percent());
            }
        }, code -> SwingUtilities.invokeLater(() -> {
            if (code == 0) {
                tools.log(Msg.t("cli.uploaded", "Upload done."), ToolsPanel.Kind.OK);
                statusLabel.setText("  " + Msg.f("st.uploaded", "Uploaded to {0}", port));
                tools.progressEnd(Msg.t("cli.uploaded", "Upload done."), true);
            } else if (code == -1) {
                tools.log(Msg.t("cli.stopped", "Stopped."), ToolsPanel.Kind.WARNING);
                tools.progressHide();
            } else {
                tools.log(Msg.t("cli.uploadFail", "Upload failed."), ToolsPanel.Kind.ERROR);
                tools.progressEnd(Msg.t("cli.uploadFail", "Upload failed."), false);
                hiddenHint();
                if (busyPort[0]) {
                    tools.log(Msg.t("cli.portBusy", "The port is in use: close other serial monitors (Arduino IDE, PuTTY…) and try again."),
                            ToolsPanel.Kind.WARNING);
                }
                statusLabel.setText("  " + Msg.t("cli.uploadFail", "Upload failed."));
            }
            setBusy(false);
            if (resume) {
                javax.swing.Timer t = new javax.swing.Timer(800, e -> tools.startMonitor(cli, port));
                t.setRepeats(false);
                t.start();
            }
        }));
    }

    /** Select the block that produced line {@code line} of the last compiled code. */
    private void jumpToCodeLine(int line) {
        if (lastBuild == null || line < 1) {
            return;
        }
        String code = lastBuild.code;
        int start = 0;
        for (int i = 1; i < line; i++) {
            int nl = code.indexOf('\n', start);
            if (nl < 0) {
                return;
            }
            start = nl + 1;
        }
        int end = code.indexOf('\n', start);
        if (end < 0) {
            end = code.length();
        }
        int best = -1, bestLen = Integer.MAX_VALUE;
        for (Map.Entry<Integer, int[]> e : lastBuild.ranges.entrySet()) {
            int[] rg = e.getValue();
            if (rg[0] < end && rg[1] > start && rg[1] - rg[0] < bestLen) {
                best = e.getKey();
                bestLen = rg[1] - rg[0];
            }
        }
        if (best >= 0) {
            canvas.selectAndReveal(best);
        }
    }

    // ── Ports ────────────────────────────────────────────────────────────────
    private String selectedPort() {
        Object o = portCombo.getSelectedItem();
        return o instanceof ArduinoCli.Port ? ((ArduinoCli.Port) o).address : null;
    }

    /** Ask arduino-cli for the ports, in the background. */
    /** Refresh button / F5: look again and say what was found. */
    private void refreshPortsNow() {
        if (refuseWhileBusy()) {
            return;
        }
        if (cli == null) {
            cli = findCli();
        }
        if (cli == null) {
            statusLabel.setText("  " + Msg.t("port.listFailed", "Couldn't list the ports (is arduino-cli set up?)"));
            return;
        }
        statusLabel.setText("  " + Msg.t("port.looking", "Looking for boards…"));
        portsReport = true;
        refreshPorts();
    }

    private boolean portsReport;

    private void refreshPorts() {
        if (busy) {
            return; // the port in use stays as it is
        }
        if (cli == null) {
            cli = findCli();
        }
        if (cli == null || refreshingPorts) {
            return;
        }
        refreshingPorts = true;
        final ArduinoCli c = cli;
        Thread t = new Thread(() -> {
            List<ArduinoCli.Port> ps = null;
            try {
                ps = c.listPorts();
            } catch (IOException | RuntimeException ignored) {
            }
            final List<ArduinoCli.Port> found = ps;
            SwingUtilities.invokeLater(() -> {
                refreshingPorts = false;
                if (found != null) {
                    setPorts(found);
                }
                if (portsReport) {
                    portsReport = false;
                    statusLabel.setText("  " + (found == null ? Msg.t("port.listFailed", "Couldn't list the ports (is arduino-cli set up?)")
                            : found.isEmpty() ? Msg.t("port.noneFound", "No boards found: check the USB cable and driver")
                            : Msg.f("port.found", "{0} port(s) found", found.size())));
                }
            });
        }, "port-list");
        t.setDaemon(true);
        t.start();
    }

    private void setPorts(List<ArduinoCli.Port> ps) {
        String keep = selectedPort();
        if (keep == null) {
            keep = prefs.get("port", null);
        }
        boolean open = portCombo.isPopupVisible();
        updatingPorts = true;
        portCombo.removeAllItems();
        Object pick = null;
        for (ArduinoCli.Port p : ps) {
            portCombo.addItem(p);
            if (pick == null || p.address.equals(keep)) {
                pick = p; // the port used last time, else the first one
            }
        }
        if (ps.isEmpty()) {
            portCombo.addItem(Msg.t("port.none", "No port"));
        } else {
            portCombo.setSelectedItem(pick);
        }
        updatingPorts = false;
        if (pick instanceof ArduinoCli.Port) {
            prefs.put("port", ((ArduinoCli.Port) pick).address);
            ArduinoCli.Port p = (ArduinoCli.Port) pick;
            portCombo.setToolTipText(p.label + (p.boardName != null ? " — " + p.boardName : "")
                    + (p.protocolLabel.isEmpty() ? "" : " · " + p.protocolLabel));
        }
        if (open) { // keep the list open with the new items
            portCombo.hidePopup();
            portCombo.showPopup();
        }
    }

    // ── Serial monitor ───────────────────────────────────────────────────────
    private void openSerialMonitor() {
        showTools("serial");
        if (!tools.isMonitoring()) {
            String err = connectMonitor();
            if (err != null) {
                tools.log(err, ToolsPanel.Kind.WARNING);
            }
        }
    }

    /** Connect the monitor to the toolbar's port; returns why it couldn't, or null. */
    private String connectMonitor() {
        if (busy) {
            return Msg.t("busy.wait", "Wait until the compile / upload / install has finished (or stop it).");
        }
        if (!needCli()) {
            return Msg.t("sm.noCli", "arduino-cli not found");
        }
        String port = selectedPort();
        if (port == null) {
            refreshPorts();
            return Msg.t("sm.noPort", "Choose the board's port in the toolbar first");
        }
        // start at the speed the sketch uses, if it says
        for (Block bl : canvas.allBlocks()) {
            if ("serial_begin".equals(bl.definition.type) && !bl.isEffectivelyDisabled()) {
                try {
                    tools.setBaud(Integer.parseInt(bl.paramValues.get("baud").trim()));
                } catch (RuntimeException ignored) {
                }
                break;
            }
        }
        tools.startMonitor(cli, port);
        return null;
    }

    // ── Libraries ────────────────────────────────────────────────────────────
    /** Libraries the open sketch needs that aren't installed (Library Manager names). */
    private List<String> missingLibraries() {
        ArduinoEnv env = ArduinoEnv.current;
        java.util.Set<String> libs = new java.util.LinkedHashSet<>();
        if (env == null || !env.found()) {
            return new ArrayList<>(libs);
        }
        Board b = canvas.getBoard();
        for (Block bl : canvas.allBlocks()) {
            if (!bl.isEffectivelyDisabled()) {
                libs.addAll(env.missingLibraries(bl.definition, b, null));
            }
        }
        return new ArrayList<>(libs);
    }

    private void installMissingLibraries() {
        if (refuseWhileBusy() || !needCli()) {
            return;
        }
        List<String> libs = missingLibraries();
        if (libs.isEmpty()) {
            JOptionPane.showMessageDialog(this, Msg.t("lib.allThere", "Every library this sketch needs is installed."),
                    APP, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int ok = JOptionPane.showConfirmDialog(this, Msg.f("lib.ask", "Install these libraries with arduino-cli?\n\n{0}",
                String.join("\n", libs)), APP, JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (ok == JOptionPane.OK_OPTION) {
            showTools("out");
            tools.clearOutput();
            setBusy(true);
            installLibs(libs, 0, null);
        }
    }

    /** Before Verify / Upload: missing libraries? Offer to install them first. False = stop here. */
    private boolean offerLibraries(final boolean thenUpload) {
        List<String> libs = missingLibraries();
        if (libs.isEmpty()) {
            return true;
        }
        Object[] opts = {Msg.t("lib.installBuild", "Install, then continue"), Msg.t("lib.buildAnyway", "Continue without"),
            Msg.t("dlg.cancel", "Cancel")};
        int r = JOptionPane.showOptionDialog(this, Msg.f("lib.needed",
                "This sketch needs libraries that aren't installed:\n\n{0}\n\nInstall them with arduino-cli now?",
                String.join("\n", libs)), APP, JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
        if (r == 0) {
            showTools("out");
            tools.clearOutput();
            setBusy(true);
            installLibs(libs, 0, () -> build(thenUpload));
            return false;
        }
        return r == 1;
    }

    /** Install these libraries (output in the Output panel), then run {@code then} if all went well. */
    void installLibraries(List<String> libs, Runnable then) {
        if (!needCli()) {
            return;
        }
        showTools("out");
        tools.clearOutput();
        setBusy(true);
        installLibs(libs, 0, then);
    }

    private void installLibs(final List<String> libs, final int i, final Runnable then) {
        if (i >= libs.size()) {
            rescanArduino(); // pick up the new headers, clear the warnings
            tools.log(Msg.t("lib.done", "Libraries installed."), ToolsPanel.Kind.OK);
            setBusy(false);
            if (then != null) {
                then.run();
            }
            return;
        }
        List<String> args = ArduinoCli.libInstallArgs(libs.get(i));
        tools.log("> arduino-cli " + String.join(" ", args), ToolsPanel.Kind.DIM);
        task = cli.run(args, line -> tools.log(line, ToolsPanel.classify(line)),
                code -> SwingUtilities.invokeLater(() -> {
                    if (code != 0) {
                        tools.log(Msg.f("lib.fail", "Could not install {0}.", libs.get(i)), ToolsPanel.Kind.ERROR);
                        setBusy(false);
                        rescanArduino();
                    } else {
                        installLibs(libs, i + 1, then);
                    }
                }));
    }

    private JMenuBar buildMenu() {
        JMenuBar bar = new JMenuBar();

        JMenu file = menu(Msg.t("m.file", "File"), KeyEvent.VK_F);
        file.add(item(Msg.t("m.new", "New"), "new", "ctrl N", this::newWorkspace));
        file.add(item(Msg.t("m.open", "Open…"), "open", "ctrl O", this::openWorkspace));
        final JMenu recent = new JMenu(Msg.t("m.recent", "Open recent"));
        recent.addMenuListener(new javax.swing.event.MenuListener() {
            public void menuSelected(javax.swing.event.MenuEvent e) { fillRecentMenu(recent); }
            public void menuDeselected(javax.swing.event.MenuEvent e) { }
            public void menuCanceled(javax.swing.event.MenuEvent e) { }
        });
        file.add(recent);
        final JMenu examples = new JMenu(Msg.t("m.examples", "Examples"));
        examples.addMenuListener(new javax.swing.event.MenuListener() {
            public void menuSelected(javax.swing.event.MenuEvent e) { fillExamplesMenu(examples); }
            public void menuDeselected(javax.swing.event.MenuEvent e) { }
            public void menuCanceled(javax.swing.event.MenuEvent e) { }
        });
        file.add(examples);
        file.add(item(Msg.t("m.close", "Close tab"), null, "ctrl W", () -> closeSketch(active)));
        file.addSeparator();
        file.add(item(Msg.t("m.save", "Save"), "save", "ctrl S", () -> save(false)));
        file.add(item(Msg.t("m.saveAs", "Save As…"), null, "ctrl shift S", () -> save(true)));
        file.add(item(Msg.t("m.saveExample", "Save as Example…"), null, null, this::saveAsExample));
        file.addSeparator();
        file.add(item(Msg.t("m.export", "Export Arduino sketch (.ino)…"), "export", "ctrl E", this::exportIno));
        file.add(item(Msg.t("m.copyCode", "Copy code"), "copy", "ctrl shift C", this::copyCode));
        file.add(item(Msg.t("m.exportPng", "Export flowchart as PNG…"), null, null, () -> exportFlowchart(false)));
        file.add(item(Msg.t("m.exportSvg", "Export flowchart as SVG…"), null, null, () -> exportFlowchart(true)));
        file.add(item(Msg.t("m.exportPdf", "Export flowchart as PDF…"), null, null, () -> exportFlowchart("pdf")));
        file.add(item(Msg.t("m.exportBlocks", "Export blocks as picture / PDF…"), "export", "ctrl shift E", this::exportBlocks));
        file.addSeparator();
        file.add(item(Msg.t("m.exit", "Exit"), null, "ctrl Q",
                () -> dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING))));
        bar.add(file);

        JMenu edit = menu(Msg.t("m.edit", "Edit"), KeyEvent.VK_E);
        miUndo = item(Msg.t("m.undo", "Undo"), "undo", "ctrl Z", () -> canvas.undo());
        miRedo = item(Msg.t("m.redo", "Redo"), "redo", "ctrl Y", () -> canvas.redo());
        edit.add(miUndo);
        edit.add(miRedo);
        edit.addSeparator();
        // These act on the canvas only (so they don't steal Ctrl+C etc. from text fields)
        edit.add(hinted(item(Msg.t("m.cut", "Cut"), null, null, () -> canvas.cutSelection()), "Ctrl+X"));
        edit.add(hinted(item(Msg.t("m.copy", "Copy"), "copy", null, () -> canvas.copySelection()), "Ctrl+C"));
        edit.add(hinted(item(Msg.t("m.paste", "Paste"), null, null, () -> canvas.paste()), "Ctrl+V"));
        edit.add(hinted(item(Msg.t("m.duplicate", "Duplicate"), "duplicate", null, () -> canvas.duplicateSelected()), "Ctrl+D"));
        edit.add(hinted(item(Msg.t("m.delete", "Delete"), "delete", null, () -> canvas.deleteSelected()), "Del"));
        edit.add(hinted(item(Msg.t("m.selectAll", "Select all"), null, null, () -> canvas.selectAll()), "Ctrl+A"));
        edit.addSeparator();
        edit.add(hinted(item(Msg.t("m.disable", "Disable / enable block"), null, null,
                () -> canvas.toggleDisableSelected()), "Ctrl+/"));
        edit.add(hinted(item(Msg.t("m.editBlock", "Edit block…"), "edit", null, () -> canvas.editSelected()), "Enter"));
        edit.add(item(Msg.t("m.addComment", "Add / edit comment…"), null, "ctrl alt M", () -> {
            Block b = canvas.getPrimarySelection();
            if (b != null) {
                canvas.editComment(b);
            }
        }));
        edit.add(item(Msg.t("m.addNote", "Add note"), null, "ctrl shift N",
                () -> canvas.addNote(canvas.getWidth() / 3, canvas.getHeight() / 3)));
        edit.addSeparator();
        edit.add(item(Msg.t("m.newVar", "Create variable…"), null, "ctrl shift V", () -> canvas.createVariableDialog()));
        edit.add(item(Msg.t("m.find", "Find block…"), null, "ctrl F", toolbox::focusSearch));
        edit.add(item(Msg.t("m.blockEditor", "Block Editor…"), null, "ctrl shift B", this::openBlockEditor));
        edit.addSeparator();
        edit.add(item(Msg.t("m.cleanup", "Clean up blocks"), "cleanup", "ctrl shift L", () -> canvas.cleanUp()));
        edit.add(item(Msg.t("m.collapseAll", "Collapse all"), null, null, () -> canvas.setAllCollapsed(true)));
        edit.add(item(Msg.t("m.expandAll", "Expand all"), null, null, () -> canvas.setAllCollapsed(false)));
        edit.add(item(Msg.t("m.clear", "Clear all…"), "clear", null, this::clearAll));
        bar.add(edit);
        bar.add(buildSketchMenu());

        JMenu view = menu(Msg.t("m.view", "View"), KeyEvent.VK_V);
        view.add(item(Msg.t("view.toggleRight", "Switch Code / Flowchart"), null, "F7", () -> showRight(!flowVisible)));
        view.addSeparator();
        view.add(item(Msg.t("view.zoomIn", "Zoom in"), "zoom_in", "ctrl EQUALS", () -> canvas.zoomIn()));
        view.add(item(Msg.t("view.zoomOut", "Zoom out"), "zoom_out", "ctrl MINUS", () -> canvas.zoomOut()));
        view.add(item(Msg.t("view.fit", "Zoom to fit"), "zoom_fit", "ctrl 1", () -> canvas.zoomToFit()));
        view.add(item(Msg.t("view.reset", "Reset view (100%)"), "reset_view", "ctrl 0", () -> canvas.resetView()));
        view.addSeparator();
        JCheckBoxMenuItem showGrid = new JCheckBoxMenuItem(Msg.t("view.showGrid", "Show grid"), Icons.get("grid"));
        showGrid.setModel(showGridModel);
        showGrid.setAccelerator(KeyStroke.getKeyStroke("ctrl G"));
        view.add(showGrid);
        JCheckBoxMenuItem snap = new JCheckBoxMenuItem(Msg.t("view.snap", "Snap to grid"), Icons.get("snap"));
        snap.setModel(snapModel);
        snap.setAccelerator(KeyStroke.getKeyStroke("ctrl shift G"));
        view.add(snap);
        JMenu size = new JMenu(Msg.t("view.gridSize", "Grid size"));
        ButtonGroup sg = new ButtonGroup();
        for (final int s : GRID_SIZES) {
            JRadioButtonMenuItem mi = new JRadioButtonMenuItem(s + " px", s == canvas.getGridSize());
            mi.addActionListener(e -> setGridSize(s));
            sg.add(mi);
            size.add(mi);
            gridSizeItems.add(mi);
        }
        view.add(size);
        JMenu style = new JMenu(Msg.t("view.gridStyle", "Grid style"));
        ButtonGroup stg = new ButtonGroup();
        JRadioButtonMenuItem dots = new JRadioButtonMenuItem(Msg.t("view.dots", "Dots"),
                canvas.getGridStyle() == BlockCanvas.GridStyle.DOTS);
        JRadioButtonMenuItem lines = new JRadioButtonMenuItem(Msg.t("view.lines", "Lines"),
                canvas.getGridStyle() == BlockCanvas.GridStyle.LINES);
        dots.addActionListener(e -> { canvas.setGridStyle(BlockCanvas.GridStyle.DOTS); savePrefs(); });
        lines.addActionListener(e -> { canvas.setGridStyle(BlockCanvas.GridStyle.LINES); savePrefs(); });
        stg.add(dots);
        stg.add(lines);
        style.add(dots);
        style.add(lines);
        view.add(style);
        view.add(item(Msg.t("view.align", "Align all blocks to grid"), null, null, () -> canvas.alignAllToGrid()));
        final JCheckBoxMenuItem mini = new JCheckBoxMenuItem(Msg.t("view.minimap", "Minimap"), prefs.getBoolean("minimap", true));
        mini.setAccelerator(KeyStroke.getKeyStroke("ctrl M"));
        mini.addActionListener(e -> {
            prefs.putBoolean("minimap", mini.isSelected());
            for (Sketch sk : sketches) {
                sk.canvas.setShowMinimap(mini.isSelected());
            }
        });
        view.add(mini);
        view.addSeparator();
        JMenu theme = new JMenu(Msg.t("view.theme", "Theme"));
        ButtonGroup tg = new ButtonGroup();
        for (final boolean dark : new boolean[]{true, false}) {
            JRadioButtonMenuItem mi = new JRadioButtonMenuItem(dark ? Msg.t("view.dark", "Dark") : Msg.t("view.light", "Light"),
                    dark == Theme.DARK);
            mi.addActionListener(e -> {
                prefs.putBoolean("darkTheme", dark);
                JOptionPane.showMessageDialog(this, Msg.t("theme.restart", "The theme changes the next time you start BlocklySwing."));
            });
            tg.add(mi);
            theme.add(mi);
        }
        view.add(theme);
        JMenu lang = new JMenu(Msg.t("view.language", "Language"));
        ButtonGroup lg = new ButtonGroup();
        for (final String code : Msg.available()) {
            String label = Msg.languageName(code);
            JRadioButtonMenuItem mi = new JRadioButtonMenuItem(label, code.equals(Msg.language()));
            mi.setFont(Theme.fontFor(Theme.UI_FONT, label));
            mi.addActionListener(e -> {
                prefs.put("language", code);
                JOptionPane.showMessageDialog(this, Msg.t("lang.restart", "The language changes the next time you start BlocklySwing."));
            });
            lg.add(mi);
            lang.add(mi);
        }
        view.add(lang);
        bar.add(view);

        JMenu help = menu(Msg.t("m.help", "Help"), KeyEvent.VK_H);
        help.add(item(Msg.t("m.shortcuts", "Keyboard & mouse…"), "help", "F1", this::showHelp));
        help.addSeparator();
        help.add(item(Msg.f("m.about", "About {0}…", AppInfo.NAME), null, null, () -> new AboutDialog(this).setVisible(true)));
        help.add(item(Msg.t("m.nextWarning", "Go to next warning"), null, "F8", this::nextWarning));
        if (!BlockLoader.getWarnings().isEmpty()) {
            help.add(item(Msg.t("m.loadWarnings", "Block loading warnings…"), null, null, this::showWarnings));
        }
        bar.add(help);
        bar.add(Box.createHorizontalGlue());
        coreLabel.setFont(Theme.UI_FONT.deriveFont(11.5f));
        coreLabel.setBorder(new EmptyBorder(0, 10, 0, 12));
        coreLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        coreLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                arduinoFolders();
            }
        });
        bar.add(coreLabel);
        return bar;
    }

    private static JMenu menu(String text, int mnemonic) {
        JMenu m = new JMenu(text);
        m.setMnemonic(mnemonic);
        return m;
    }

    /** Extra global keys that menus can't carry. */
    private void bindGlobalKeys() {
        JRootPane rp = getRootPane();
        InputMap im = rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        im.put(KeyStroke.getKeyStroke("ctrl shift Z"), "redo");
        rp.getActionMap().put("redo", action(() -> canvas.redo()));
        im.put(KeyStroke.getKeyStroke("ctrl PAGE_DOWN"), "nextTab");
        im.put(KeyStroke.getKeyStroke("ctrl TAB"), "nextTab");
        im.put(KeyStroke.getKeyStroke("ctrl PAGE_UP"), "prevTab");
        im.put(KeyStroke.getKeyStroke("ctrl shift TAB"), "prevTab");
        rp.getActionMap().put("nextTab", action(() -> cycleTab(1)));
        rp.getActionMap().put("prevTab", action(() -> cycleTab(-1)));
        setFocusTraversalKeysEnabled(false);
    }

    // ── Toolbar ──────────────────────────────────────────────────────────────
    private JComponent buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.CRUST);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.SURFACE0), new EmptyBorder(5, 10, 5, 10)));

        JPanel left = row();
        JLabel logo = new JLabel(APP);
        logoLabel = logo;
        List<Image> ai = Icons.appIcons();
        if (ai.size() > 3) {
            logo.setIcon(new ImageIcon(ai.get(3).getScaledInstance(22, 22, Image.SCALE_SMOOTH)));
            logo.setIconTextGap(8);
        }
        logo.setForeground(Theme.ACCENT);
        logo.setFont(Theme.UI_BOLD.deriveFont(15f));
        logo.setBorder(new EmptyBorder(0, 0, 0, 14));
        left.add(logo);
        left.add(tb("new", "New", Msg.t("tt.new", "New sketch in a new tab (Ctrl+N)"), this::newWorkspace));
        left.add(tb("open", "Open", Msg.t("tt.open", "Open… (Ctrl+O)"), this::openWorkspace));
        left.add(tb("save", "Save", Msg.t("tt.save", "Save (Ctrl+S)"), () -> save(false)));
        left.add(sep());
        tbUndo = tb("undo", "Undo", Msg.t("tt.undo", "Undo (Ctrl+Z)"), () -> canvas.undo());
        tbRedo = tb("redo", "Redo", Msg.t("tt.redo", "Redo (Ctrl+Y)"), () -> canvas.redo());
        left.add(tbUndo);
        left.add(tbRedo);
        left.add(sep());
        left.add(tb("duplicate", "Dup", Msg.t("tt.dup", "Duplicate (Ctrl+D)"), () -> canvas.duplicateSelected()));
        left.add(tb("delete", "Del", Msg.t("tt.del", "Delete (Del)"), () -> canvas.deleteSelected()));
        left.add(sep());
        left.add(tb("zoom_out", "-", Msg.t("tt.zoomOut", "Zoom out (Ctrl+-)"), () -> canvas.zoomOut()));
        zoomLabel.setForeground(Theme.SUBTEXT);
        zoomLabel.setFont(Theme.UI_FONT.deriveFont(11f));
        zoomLabel.setPreferredSize(new Dimension(42, 20));
        zoomLabel.setToolTipText(Msg.t("tt.zoomReset", "Click to reset to 100% (Ctrl+0)"));
        zoomLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        zoomLabel.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { canvas.resetView(); }
        });
        left.add(zoomLabel);
        left.add(tb("zoom_in", "+", Msg.t("tt.zoomIn", "Zoom in (Ctrl+=)"), () -> canvas.zoomIn()));
        left.add(tb("zoom_fit", "Fit", Msg.t("tt.fit", "Zoom to fit (Ctrl+1)"), () -> canvas.zoomToFit()));
        left.add(sep());
        JToggleButton gridBtn = Theme.iconToggle("grid", "Grid", Msg.t("tt.grid", "Show grid (Ctrl+G)"));
        gridBtn.setModel(showGridModel);
        JToggleButton snapBtn = Theme.iconToggle("snap", "Snap", Msg.t("tt.snap", "Snap to grid (Ctrl+Shift+G)"));
        snapBtn.setModel(snapModel);
        left.add(gridBtn);
        left.add(snapBtn);
        for (int s : GRID_SIZES) {
            gridSizeCombo.addItem(s + " px");
        }
        gridSizeCombo.setSelectedItem(canvas.getGridSize() + " px");
        gridSizeCombo.setToolTipText(Msg.t("tt.gridSize", "Grid size"));
        gridSizeCombo.setPreferredSize(new Dimension(74, 28));
        gridSizeCombo.setFocusable(false);
        gridSizeCombo.addActionListener(e -> {
            if (!syncing) {
                setGridSize(Integer.parseInt(((String) gridSizeCombo.getSelectedItem()).replace(" px", "")));
            }
        });
        left.add(gridSizeCombo);
        left.add(sep());
        left.add(tb("cleanup", "Clean up", Msg.t("tt.cleanup", "Arrange all stacks (Ctrl+Shift+L)"), () -> canvas.cleanUp()));
        left.add(tb("clear", "Clear", Msg.t("tt.clear", "Remove all blocks"), this::clearAll));
        bar.setLayout(new TwoSideLayout());
        bar.add(left);

        JPanel right = row();
        verifyBtn.setIcon(SymbolIcon.VERIFY);
        verifyBtn.setToolTipText(Msg.t("tt.verify", "Verify / compile (Ctrl+R)"));
        verifyBtn.setBorder(new EmptyBorder(6, 7, 6, 7));
        verifyBtn.addActionListener(e -> build(false));
        uploadBtn.setIcon(SymbolIcon.UPLOAD);
        uploadBtn.setToolTipText(Msg.t("tt.upload", "Upload to the board (Ctrl+U)"));
        uploadBtn.setBorder(new EmptyBorder(6, 7, 6, 7));
        uploadBtn.addActionListener(e -> build(true));
        portCombo.setPreferredSize(new Dimension(150, 28));
        portCombo.setFocusable(false);
        portCombo.addItem(Msg.t("port.none", "No port"));
        portCombo.setToolTipText(Msg.t("tt.port", "Serial port of the board (USB)"));
        portCombo.addActionListener(e -> {
            if (!updatingPorts && portCombo.getSelectedItem() instanceof ArduinoCli.Port) {
                prefs.put("port", ((ArduinoCli.Port) portCombo.getSelectedItem()).address);
            }
        });
        portCombo.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) { refreshPorts(); }
            public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) { }
            public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) { }
        });
        monitorBtn.setIcon(SymbolIcon.MONITOR);
        monitorBtn.setToolTipText(Msg.t("tt.monitor", "Serial Monitor (Ctrl+Shift+M)"));
        monitorBtn.setBorder(new EmptyBorder(6, 7, 6, 7));
        monitorBtn.addActionListener(e -> openSerialMonitor());
        right.add(verifyBtn);
        right.add(uploadBtn);
        portRefreshBtn.setIcon(SymbolIcon.REFRESH);
        portRefreshBtn.setToolTipText(Msg.t("tt.refreshPorts", "Look for boards again (F5): after plugging one in"));
        portRefreshBtn.setBorder(new EmptyBorder(6, 5, 6, 5));
        portRefreshBtn.addActionListener(e -> refreshPortsNow());
        right.add(portCombo);
        right.add(portRefreshBtn);
        right.add(monitorBtn);
        getRootPane().registerKeyboardAction(e -> refreshPortsNow(), KeyStroke.getKeyStroke("F5"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        right.add(sep());
        JLabel boardLbl = new JLabel(Msg.t("tb.board", "Board"));
        boardLabel = boardLbl;
        boardLbl.setForeground(Theme.SUBTEXT);
        right.add(boardLbl);
        boardBtn.setIcon(SymbolIcon.CHEVRON);
        boardBtn.setHorizontalTextPosition(SwingConstants.LEFT);
        boardBtn.setFocusable(false);
        boardBtn.addActionListener(e -> chooseBoard());
        boardBtn.setBorder(new EmptyBorder(5, 10, 5, 8));
        boardBtn.setIconTextGap(6);
        right.add(boardBtn);
        optBtn.setText(Msg.t("bo.options", "Options"));
        optBtn.setIcon(SymbolIcon.CHEVRON);
        optBtn.setHorizontalTextPosition(SwingConstants.LEFT);
        optBtn.setFocusable(false);
        optBtn.addActionListener(e -> showBoardOptions());
        optBtn.setBorder(new EmptyBorder(5, 10, 5, 8));
        optBtn.setIconTextGap(6);
        right.add(optBtn);
        updateBoardButtons();
        bar.add(right);
        final JPanel leftF = left, rightF = right;
        refitToolbar = () -> SwingUtilities.invokeLater(() -> fitToolbar(bar, leftF, rightF));
        bar.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                SwingUtilities.invokeLater(() -> fitToolbar(bar, leftF, rightF));
            }
        });
        return bar;
    }

    private JComponent buildStatusBar() {
        JPanel s = new JPanel(new BorderLayout());
        s.setBackground(Theme.CRUST);
        s.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.SURFACE0), new EmptyBorder(4, 6, 4, 10)));
        statusLabel.setForeground(Theme.OVERLAY);
        statusLabel.setFont(Theme.UI_FONT.deriveFont(11f));
        s.add(statusLabel, BorderLayout.CENTER);
        JPanel r = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        r.setOpaque(false);
        warnLabel.setFont(Theme.UI_FONT.deriveFont(11f));
        warnLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        warnLabel.setToolTipText(Msg.t("tt.warn", "Click (or F8) to jump to the next block with a warning"));
        warnLabel.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { nextWarning(); }
        });
        blockCountLabel.setForeground(Theme.GREEN);
        blockCountLabel.setFont(Theme.UI_FONT.deriveFont(11f));
        savedLabel.setFont(Theme.UI_FONT.deriveFont(11f));
        r.add(warnLabel);
        r.add(blockCountLabel);
        r.add(savedLabel);
        JLabel sponsor = new JLabel(AppInfo.SPONSOR); // the credit the licence's NOTICE asks to keep
        sponsor.setFont(Theme.UI_FONT.deriveFont(11f));
        sponsor.setForeground(Theme.OVERLAY);
        sponsor.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sponsor.setToolTipText(Msg.f("m.about", "About {0}…", AppInfo.NAME));
        sponsor.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { new AboutDialog(MainWindow.this).setVisible(true); }
        });
        r.add(sponsor);
        s.add(r, BorderLayout.EAST);
        return s;
    }

    private static JPanel row() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        p.setOpaque(false);
        return p;
    }

    private static JComponent sep() {
        JComponent c = new JComponent() {
            protected void paintComponent(Graphics g) {
                g.setColor(Theme.SURFACE0);
                g.fillRect(getWidth() / 2, 4, 1, getHeight() - 8);
            }
        };
        c.setPreferredSize(new Dimension(13, 28));
        return c;
    }

    private static JButton tb(String icon, String text, String tip, Runnable r) {
        JButton b = Theme.iconButton(icon, text, tip);
        b.addActionListener(e -> r.run());
        return b;
    }

    private void setGridSize(int s) {
        canvas.setGridSize(s);
        syncing = true;
        gridSizeCombo.setSelectedItem(s + " px");
        for (JRadioButtonMenuItem mi : gridSizeItems) {
            mi.setSelected(mi.getText().equals(s + " px"));
        }
        syncing = false;
        savePrefs();
    }

    // ── State refresh ────────────────────────────────────────────────────────
    private void refresh() {
        CodeGenerator.Result r = codeGen.generate(canvas.getWorkspace(), canvas.getBoard(), true);
        codeView.setCode(r.code, r.ranges);
        if (flowVisible) {
            flowView.rebuild();
        }
        for (FlowchartView v : poppedFlows) {
            v.rebuild();
        }
        blockCountLabel.setText(Msg.f("st.blocks", "{0} blocks", canvas.allBlocks().size()));
        warnLabel.setText(r.warnings == 0 ? "" : Msg.f("st.warnings", "{0} warnings", r.warnings));
        warnLabel.setIcon(r.warnings == 0 ? null : SymbolIcon.WARNING);
        warnLabel.setForeground(Theme.YELLOW);
        miUndo.setEnabled(canvas.canUndo());
        miRedo.setEnabled(canvas.canRedo());
        if (tbUndo != null) {
            tbUndo.setEnabled(canvas.canUndo());
            tbRedo.setEnabled(canvas.canRedo());
        }
        updateTitle();
        updateStatus();
        canvasPane.sync();
    }

    private void updateStatus() {
        int n = canvas.getSelectionCount();
        statusLabel.setText(n > 0
                ? "  " + Msg.f("st.selected", "{0} selected", n) + "  ·  "
                + Msg.t("st.selHelp", "Del delete · Ctrl+C/V copy/paste · Ctrl+/ disable · arrows move · Alt+arrows navigate")
                : "  " + Msg.t("st.help", "Click a field to edit · drop round blocks into sockets · Shift+drag moves one block · Space+drag pans · F1 shortcuts"));
    }

    private void showRight(boolean flow) {
        flowVisible = flow;
        tabCode.setSelected(!flow);
        tabFlow.setSelected(flow);
        rightCards.show(rightBody, flow ? "flow" : "code");
        btnCards.show(rightBtns, flow ? "flow" : "code");
        prefs.putBoolean("showFlowchart", flow);
        if (flow) {
            flowView.rebuild();
            Block b = canvas.getPrimarySelection();
            flowView.setSelected(b == null ? -1 : b.id);
            if (!flowFitted) {
                flowFitted = true;
                SwingUtilities.invokeLater(flowView::fit);
            }
        }
    }

    /** Separate, resizable flowchart window that follows every change. */
    private void popOutFlowchart() {
        final FlowchartView v = new FlowchartView(canvas.getWorkspace());
        v.setOnBlockClicked(id -> canvas.selectAndReveal(id));
        v.rebuild();
        poppedFlows.add(v);
        JScrollPane sp = new JScrollPane(v);
        sp.setBorder(null);
        sp.getViewport().setBackground(Theme.BASE);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getHorizontalScrollBar().setUnitIncrement(24);
        final JFrame f = new JFrame(Msg.t("tab.flow", "Flowchart") + " \u2014 " + APP);
        f.setIconImages(Icons.appIcons());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.setBackground(Theme.MANTLE);
        JButton fit = Theme.iconButton("zoom_fit", "Fit", Msg.t("fc.fit", "Fit flowchart to panel"));
        fit.addActionListener(e -> v.fit());
        JButton z100 = Theme.iconButton("reset_view", "100%", Msg.t("fc.actual", "Actual size"));
        z100.addActionListener(e -> v.setScale(1.0));
        JLabel hint = new JLabel(Msg.t("fc.hint", "Click a shape to select its block · drag to pan · wheel to zoom"));
        hint.setForeground(Theme.OVERLAY);
        top.add(fit);
        top.add(z100);
        top.add(hint);
        f.add(top, BorderLayout.NORTH);
        f.add(sp, BorderLayout.CENTER);
        f.setSize(1000, 760);
        f.setLocationRelativeTo(this);
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        f.addWindowListener(new WindowAdapter() {
            public void windowClosed(WindowEvent e) {
                poppedFlows.remove(v);
            }
        });
        f.setVisible(true);
        SwingUtilities.invokeLater(v::fit);
    }

    private void exportFlowchart(boolean svg) {
        exportFlowchart(svg ? "svg" : "png");
    }

    /** Flowchart → PNG (2×), SVG or PDF (vector). */
    private void exportFlowchart(String fmt) {
        if (Flowchart.build(canvas.getWorkspace()).isEmpty()) {
            error(Msg.t("fc.empty", "Add setup() or loop() to see the flowchart"));
            return;
        }
        JComboBox<String> style = new JComboBox<>(new String[]{Msg.t("fc.light", "Light (for printing)"), Msg.t("fc.dark", "Dark")});
        JComboBox<String> page = new JComboBox<>(new String[]{Msg.t("pdf.a4", "Fit on one A4 page"), Msg.t("pdf.actual", "Actual size")});
        JPanel p = new JPanel(new GridLayout(0, 2, 8, 8));
        p.add(new JLabel(Msg.t("exp.style", "Colours")));
        p.add(style);
        if ("pdf".equals(fmt)) {
            p.add(new JLabel(Msg.t("exp.page", "Page")));
            p.add(page);
        }
        if (JOptionPane.showConfirmDialog(this, p, Msg.t("fc.exportTitle", "Export flowchart") + " (" + fmt.toUpperCase() + ")",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        Flowchart.Palette pal = style.getSelectedIndex() == 0 ? Flowchart.Palette.LIGHT : Flowchart.Palette.DARK;
        File f = askExportFile(fmt, "_flowchart");
        if (f == null) {
            return;
        }
        try {
            switch (fmt) {
                case "svg":
                    Files.write(f.toPath(), Flowchart.toSvg(canvas.getWorkspace(), pal).getBytes(StandardCharsets.UTF_8));
                    break;
                case "pdf":
                    Files.write(f.toPath(), Flowchart.toPdf(canvas.getWorkspace(), pal, page.getSelectedIndex() == 0));
                    break;
                default:
                    javax.imageio.ImageIO.write(Flowchart.toImage(canvas.getWorkspace(), pal, 2.0), "png", f);
            }
            statusLabel.setText("  " + Msg.t("st.exported", "Exported") + " " + f.getAbsolutePath());
        } catch (IOException ex) {
            error(Msg.t("err.export", "Could not export:") + "\n" + ex.getMessage());
        }
    }

    /** Blocks → PNG or PDF (all blocks or just the selected stacks). */
    private void exportBlocks() {
        if (canvas.getRoots().isEmpty()) {
            error(Msg.t("exp.noBlocks", "There are no blocks to export."));
            return;
        }
        JComboBox<String> scope = new JComboBox<>(new String[]{Msg.t("exp.all", "All blocks"), Msg.t("exp.sel", "Selected blocks")});
        scope.setEnabled(canvas.hasBlockSelection());
        JComboBox<String> fmt = new JComboBox<>(new String[]{"PNG", "PDF"});
        final JComboBox<String> bg = new JComboBox<>(new String[]{Msg.t("exp.transparent", "Transparent"),
                Msg.t("exp.dark", "Dark"), Msg.t("exp.white", "White")});
        final JComboBox<String> size = new JComboBox<>(new String[]{"1×", "2×", "3×"});
        size.setSelectedIndex(1);
        final JComboBox<String> page = new JComboBox<>(new String[]{Msg.t("pdf.a4", "Fit on one A4 page"), Msg.t("pdf.actual", "Actual size")});
        final JLabel sizeL = new JLabel(Msg.t("exp.size", "Size"));
        final JLabel pageL = new JLabel(Msg.t("exp.page", "Page"));
        JPanel p = new JPanel(new GridLayout(0, 2, 8, 8));
        p.add(new JLabel(Msg.t("exp.what", "Export")));
        p.add(scope);
        p.add(new JLabel(Msg.t("exp.format", "Format")));
        p.add(fmt);
        p.add(new JLabel(Msg.t("exp.bg", "Background")));
        p.add(bg);
        p.add(sizeL);
        p.add(size);
        p.add(pageL);
        p.add(page);
        Runnable sync = () -> {
            boolean pdf = fmt.getSelectedIndex() == 1;
            sizeL.setVisible(!pdf);
            size.setVisible(!pdf);
            pageL.setVisible(pdf);
            page.setVisible(pdf);
            if (pdf && bg.getSelectedIndex() == 0) {
                bg.setSelectedIndex(2);
            }
        };
        fmt.addActionListener(e -> sync.run());
        sync.run();
        if (JOptionPane.showConfirmDialog(this, p, Msg.t("exp.blocksTitle", "Export blocks"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        boolean pdf = fmt.getSelectedIndex() == 1;
        Color bgc = bg.getSelectedIndex() == 0 ? null : bg.getSelectedIndex() == 1 ? Theme.BASE : Color.WHITE;
        boolean sel = scope.isEnabled() && scope.getSelectedIndex() == 1;
        File f = askExportFile(pdf ? "pdf" : "png", "_blocks");
        if (f == null) {
            return;
        }
        try {
            if (pdf) {
                // vector PDF: sharp at any zoom, text stays selectable
                Files.write(f.toPath(), canvas.renderPdf(bgc == Color.WHITE ? null : bgc, page.getSelectedIndex() == 0, sel));
            } else {
                javax.imageio.ImageIO.write(canvas.renderImage(size.getSelectedIndex() + 1, bgc, sel), "png", f);
            }
            statusLabel.setText("  " + Msg.t("st.exported", "Exported") + " " + f.getAbsolutePath());
        } catch (IOException ex) {
            error(Msg.t("err.export", "Could not export:") + "\n" + ex.getMessage());
        }
    }

    private File askExportFile(String ext, String suffix) {
        JFileChooser fc = chooser(ext.toUpperCase() + " (*." + ext + ")", ext);
        String base = active.file == null ? suggestName(fc.getCurrentDirectory(), ext) : active.file.getName().replaceAll("\\.bsw$", "");
        fc.setSelectedFile(new File(fc.getCurrentDirectory(), base + suffix + "." + ext));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        File f = withExt(fc.getSelectedFile(), ext);
        return f.exists() && !confirmOverwrite(f) ? null : f;
    }

    private void nextWarning() {
        List<Block> all = canvas.allBlocks();
        Block cur = canvas.getPrimarySelection();
        int start = cur == null ? -1 : all.indexOf(cur);
        for (int i = 1; i <= all.size(); i++) {
            Block b = all.get((start + i + all.size()) % all.size());
            if (!b.warnings.isEmpty()) {
                canvas.selectAndReveal(b.id);
                statusLabel.setText("  " + Msg.t("warn.title", "Warning") + ": " + b.warnings.get(0));
                return;
            }
        }
    }

    private boolean isDirty() {
        return active.savedJson != null && !active.savedJson.equals(canvas.toWorkspaceJson());
    }

    private void updateTitle() {
        boolean dirty = isDirty();
        String name = tabName(active);
        setTitle((dirty ? "• " : "") + name + "  —  " + APP);
        savedLabel.setText(dirty ? Msg.t("st.unsaved", "Unsaved changes") : (active.file == null ? "" : Msg.t("st.saved", "Saved")));
        savedLabel.setForeground(dirty ? Theme.YELLOW : Theme.OVERLAY);
    }

    // ── Preferences ──────────────────────────────────────────────────────────
    private void savePrefs() {
        prefs.putBoolean("showGrid", canvas.isShowGrid());
        prefs.putBoolean("snapToGrid", canvas.isSnapToGrid());
        prefs.putInt("gridSize", canvas.getGridSize());
        prefs.put("gridStyle", canvas.getGridStyle().name());
        prefs.put("board", canvas.getBoard().name);
        prefs.put("boardFqbn", canvas.getBoard().fqbn);
        if ((getExtendedState() & MAXIMIZED_BOTH) == 0 && isShowing()) {
            Rectangle b = getBounds();
            prefs.put("bounds", b.x + "," + b.y + "," + b.width + "," + b.height);
        }
        prefs.putBoolean("maximized", (getExtendedState() & MAXIMIZED_BOTH) != 0);
    }

    private void restoreBounds() {
        String b = prefs.get("bounds", null);
        boolean placed = false;
        if (b != null) {
            try {
                String[] p = b.split(",");
                Rectangle r = new Rectangle(Integer.parseInt(p[0]), Integer.parseInt(p[1]),
                        Integer.parseInt(p[2]), Integer.parseInt(p[3]));
                if (GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().intersects(r)) {
                    setBounds(r);
                    placed = true;
                }
            } catch (RuntimeException ignored) {
            }
        }
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        boolean maximize = prefs.getBoolean("maximized", false);
        if (!placed) {
            if (screen.width < 1400 || screen.height < 860) {
                maximize = true; // small screen (e.g. 1366 × 768): use all of it
                setBounds(screen);
            } else {
                setSize(1400, 860);
                setLocationRelativeTo(null);
            }
        } else {
            // never larger than the usable screen (taskbar excluded), never off it
            Rectangle r = getBounds().intersection(screen);
            if (r.width < 400 || r.height < 300) {
                r = screen;
            }
            setBounds(r);
        }
        if (maximize) {
            setExtendedState(MAXIMIZED_BOTH);
        }
    }

    // ── File actions ─────────────────────────────────────────────────────────
    private boolean confirmDiscard() {
        if (!isDirty()) {
            return true;
        }
        int r = JOptionPane.showConfirmDialog(this, Msg.f("dlg.saveChanges", "Save changes to {0}?",
                active.example != null ? tabName(active) : active.file == null ? Msg.t("untitled", "Untitled") : active.file.getName()),
                APP, JOptionPane.YES_NO_CANCEL_OPTION);
        if (r == JOptionPane.YES_OPTION) {
            return save(false);
        }
        return r == JOptionPane.NO_OPTION;
    }

    // ── Sketch tabs ──────────────────────────────────────────────────────────
    private void newWorkspace() {
        addSketch();
    }

    private Sketch addSketch() {
        Sketch sk = new Sketch(new BlockCanvas(), nextNumber());
        sketches.add(sk);
        wire(sk);
        centerPanel.add(sk.pane, "s" + sk.number);
        if (dropHandler != null) {
            sk.canvas.setTransferHandler(dropHandler);
        }
        activate(sk);
        return sk;
    }

    private void activate(Sketch sk) {
        active = sk;
        canvas = sk.canvas;
        canvasPane = sk.pane;
        centerCards.show(centerPanel, "s" + sk.number);
        toolbox.setCanvas(canvas);
        toolbox.setBoard(canvas.getBoard());
        updateBoardButtons();
        flowView.setWorkspace(canvas.getWorkspace());
        for (FlowchartView v : poppedFlows) {
            v.setWorkspace(canvas.getWorkspace());
        }
        refresh();
        refreshTabs();
        showExampleBanner();
        zoomLabel.setText(Math.round(canvas.getScale() * 100) + "%");
        SwingUtilities.invokeLater(() -> {
            sk.pane.sync();
            canvas.requestFocusInWindow();
        });
    }

    private boolean isDirty(Sketch sk) {
        return sk.savedJson != null && !sk.savedJson.equals(sk.canvas.toWorkspaceJson());
    }

    private String tabName(Sketch sk) {
        if (sk.example != null) {
            return Msg.f("ex.tab", "{0} (example)", sk.example.title());
        }
        return sk.file != null ? sk.file.getName().replaceAll("\\.bsw$", "")
                : Msg.t("untitled", "Untitled") + " " + sk.number;
    }

    private boolean isBlank(Sketch sk) {
        return sk.file == null && sk.example == null && sk.canvas.getRoots().isEmpty() && !isDirty(sk);
    }

    /** Close a tab (asks to save if needed). The last tab is replaced by an empty one. */
    private boolean closeSketch(Sketch sk) {
        if (sketches.size() == 1 && isBlank(sk)) {
            return true; // the last, empty tab: nothing to close
        }
        if (isDirty(sk)) {
            if (sk != active) {
                activate(sk);
            }
            if (!confirmDiscard()) {
                return false;
            }
        }
        int idx = sketches.indexOf(sk);
        Autosave.remove(sk.number);
        sketches.remove(sk);
        centerPanel.remove(sk.pane);
        if (sketches.isEmpty()) {
            addSketch();
        } else if (sk == active) {
            activate(sketches.get(Math.max(0, idx - 1)));
        } else {
            refreshTabs();
        }
        return true;
    }

    private void cycleTab(int dir) {
        int i = sketches.indexOf(active);
        activate(sketches.get(((i + dir) % sketches.size() + sketches.size()) % sketches.size()));
    }

    /** Rebuild the tab strip (names, dirty dots, close buttons). */
    private void refreshTabs() {
        tabStrip.removeAll();
        for (final Sketch sk : sketches) {
            final boolean on = sk == active;
            final boolean dirty = isDirty(sk);
            final JPanel tab = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4)) {
                @Override
                protected void paintComponent(java.awt.Graphics g) {
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(on ? Theme.BASE : Theme.MANTLE);
                    g2.fillRoundRect(0, 2, getWidth(), getHeight() + 8, 10, 10);
                    if (on) {
                        g2.setColor(Theme.ACCENT);
                        g2.fillRect(6, 2, getWidth() - 12, 2);
                    }
                    g2.dispose();
                }
            };
            tab.setOpaque(false);
            String full = (dirty ? "\u2022 " : "") + tabName(sk);
            JLabel name = new JLabel(ellipsize(full, getFontMetrics(on ? Theme.UI_BOLD : Theme.UI_FONT), 240));
            name.setForeground(on ? Theme.TEXT : Theme.SUBTEXT);
            name.setFont(on ? Theme.UI_BOLD : Theme.UI_FONT);
            tab.setToolTipText(sk.example != null ? sk.example.description()
                    : sk.file != null ? sk.file.getAbsolutePath() : Msg.t("tab.unsaved", "Not saved yet"));
            JLabel close = new JLabel("\u00D7");
            close.setFont(Theme.UI_FONT.deriveFont(15f));
            close.setForeground(Theme.OVERLAY);
            close.setToolTipText(Msg.t("tab.close", "Close (Ctrl+W)"));
            close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            close.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    closeSketch(sk);
                }
                public void mouseEntered(MouseEvent e) { close.setForeground(Theme.RED); }
                public void mouseExited(MouseEvent e)  { close.setForeground(Theme.OVERLAY); }
            });
            tab.add(name);
            tab.add(close);
            tab.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            tab.addMouseListener(new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isMiddleMouseButton(e)) {
                        closeSketch(sk);
                    } else if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                        tabMenu(sk, tab, e.getX(), e.getY());
                    } else if (sk != active) {
                        activate(sk);
                    }
                }
            });
            tabStrip.add(tab);
        }
        JButton plus = Theme.iconButton("new", "+", Msg.t("tab.new", "New sketch (Ctrl+N)"));
        plus.addActionListener(e -> addSketch());
        tabStrip.add(plus);
        final JButton more = Theme.button("\u00BB", null, Msg.f("tab.all", "All open sketches ({0})", sketches.size()));
        more.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        more.setFont(Theme.UI_BOLD.deriveFont(15f));
        more.addActionListener(e -> showAllTabs(more));
        tabStrip.add(more);
        tabLayout.active = sketches.indexOf(active);
        tabStrip.revalidate();
        tabStrip.repaint();
        updateTitle();
    }

    /** Right-click on a tab. */
    private void tabMenu(final Sketch sk, JComponent tab, int x, int y) {
        JPopupMenu m = new JPopupMenu();
        final int i = sketches.indexOf(sk);
        JMenuItem close = new JMenuItem(Msg.t("tab.close", "Close tab"));
        close.addActionListener(e -> closeSketch(sk));
        JMenuItem others = new JMenuItem(Msg.t("tab.closeOthers", "Close other tabs"));
        others.setEnabled(sketches.size() > 1);
        others.addActionListener(e -> closeAll(sketches.subList(0, i), sketches.subList(i + 1, sketches.size())));
        JMenuItem right = new JMenuItem(Msg.t("tab.closeRight", "Close tabs to the right"));
        right.setEnabled(i < sketches.size() - 1);
        right.addActionListener(e -> closeAll(sketches.subList(i + 1, sketches.size())));
        JMenuItem left = new JMenuItem(Msg.t("tab.closeLeft", "Close tabs to the left"));
        left.setEnabled(i > 0);
        left.addActionListener(e -> closeAll(sketches.subList(0, i)));
        JMenuItem all = new JMenuItem(Msg.t("tab.closeAll", "Close all tabs"));
        all.addActionListener(e -> closeAll(sketches));
        for (JMenuItem mi : new JMenuItem[]{close, others, right, left, all}) {
            m.add(mi);
        }
        if (sk.file != null) {
            m.addSeparator();
            JMenuItem path = new JMenuItem(Msg.t("tab.copyPath", "Copy file path"));
            path.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(sk.file.getAbsolutePath()), null));
            m.add(path);
        }
        m.show(tab, x, y);
    }

    /** Close these tabs one by one; stops if you cancel one of the "save changes?" questions. */
    @SafeVarargs
    private final void closeAll(List<Sketch>... groups) {
        List<Sketch> list = new ArrayList<>();
        for (List<Sketch> g : groups) {
            list.addAll(g);
        }
        for (Sketch sk : list) {
            if (sketches.contains(sk) && !closeSketch(sk)) {
                break;
            }
        }
    }

    /** The » button: every open sketch, the active one ticked, unsaved ones with a dot. */
    private void showAllTabs(JComponent at) {
        JPopupMenu m = new JPopupMenu();
        for (final Sketch sk : sketches) {
            String t = (isDirty(sk) ? "\u2022 " : "") + tabName(sk);
            JMenuItem mi = new JMenuItem(t, sk == active ? SymbolIcon.CHECK : SymbolIcon.BLANK);
            mi.setFont(Theme.fontFor(sk == active ? Theme.UI_BOLD : Theme.UI_FONT, t));
            mi.addActionListener(e -> activate(sk));
            m.add(mi);
        }
        m.show(at, at.getWidth() - m.getPreferredSize().width, at.getHeight());
    }

    private void openWorkspace() {
        JFileChooser fc = chooser(Msg.t("ft.bsw", "BlocklySwing workspace (*.bsw)"), "bsw");
        fc.setMultiSelectionEnabled(true);
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        for (File f : fc.getSelectedFiles()) {
            openFile(f);
        }
    }

    /** Open in a new tab (or the current tab if it's empty); focuses it if already open. */
    void openFile(File f) {
        if (examplesDir != null && Examples.inside(f, examplesDir)) {
            try {
                openExample(Examples.read(f));
            } catch (IOException ex) {
                error(ex.getMessage());
            }
            return;
        }
        for (Sketch sk : sketches) {
            if (sk.file != null && sk.file.getAbsoluteFile().equals(f.getAbsoluteFile())) {
                activate(sk);
                return;
            }
        }
        try {
            String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            BswSeal.Status seal = BswSeal.check(json);
            if (seal == BswSeal.Status.OK && !useEmbedded(WorkspaceIO.embeddedBlocks(json), f.getName(), true)) {
                return;
            }
            if (seal == BswSeal.Status.BROKEN) {
                error(Msg.f("seal.broken", "{0} was changed outside BlocklySwing, so it can't be opened.\nOnly files saved by BlocklySwing open here.", f.getName()));
                return;
            }
            if (seal == BswSeal.Status.MISSING) {
                error(Msg.f("seal.missing", "{0} has no BlocklySwing signature, so it can't be opened.\nOnly files saved by BlocklySwing open here.", f.getName()));
                return;
            }
            WorkspaceIO.Result r = WorkspaceIO.fromJson(json, definitions);
            Sketch target = isBlank(active) ? active : addSketch();
            selectSavedBoard(r.board, r.fqbn, f.getName());
            canvas.loadWorkspace(r);
            target.file = f;
            prefs.put("lastDir", f.getParent());
            target.savedJson = canvas.toWorkspaceJson();
            addRecent(f);
            refresh();
            refreshTabs();
            if (!r.warnings.isEmpty()) {
                JOptionPane.showMessageDialog(this, String.join("\n", r.warnings),
                        Msg.t("dlg.openWarn", "Opened with warnings"), JOptionPane.WARNING_MESSAGE);
            }
        } catch (IOException | IllegalArgumentException ex) {
            removeRecent(f);
            error(Msg.f("err.open", "Could not open {0}:", f.getName()) + "\n" + ex.getMessage());
        }
    }

    /** On exit: offer to save every changed tab. */
    private boolean confirmAll() {
        for (Sketch sk : new ArrayList<>(sketches)) {
            if (isDirty(sk)) {
                activate(sk);
                if (!confirmDiscard()) {
                    return false;
                }
            }
        }
        return true;
    }

    // ── Autosave & recovery ──────────────────────────────────────────────────
    private void autosaveNow() {
        for (Sketch sk : sketches) {
            if (isDirty(sk)) {
                Autosave.save(sk.number, sk.canvas.toWorkspaceJson(), sk.file);
            } else {
                Autosave.remove(sk.number);
            }
        }
    }

    /** After a crash: offer to reopen what was autosaved. */
    void offerRecovery() {
        List<File> pending = Autosave.pending();
        if (pending.isEmpty()) {
            return;
        }
        int ok = JOptionPane.showConfirmDialog(this,
                Msg.f("rec.ask", "BlocklySwing didn't close properly last time.\nRecover {0} unsaved sketch(es)?", pending.size()),
                Msg.t("rec.title", "Recover sketches"), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (ok == JOptionPane.YES_OPTION) {
            for (File f : pending) {
                try {
                    String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                    if (BswSeal.check(json) != BswSeal.Status.OK) {
                        continue; // not written by BlocklySwing's autosave
                    }
                    useEmbedded(WorkspaceIO.embeddedBlocks(json), f.getName(), false);
                    WorkspaceIO.Result r = WorkspaceIO.fromJson(json, definitions);
                    Sketch target = isBlank(active) ? active : addSketch();
                    selectSavedBoard(r.board, r.fqbn, f.getName());
                    canvas.loadWorkspace(r);
                    target.file = Autosave.originalOf(f);
                    target.savedJson = ""; // shows as unsaved
                } catch (IOException | RuntimeException ignored) {
                }
            }
            refresh();
            refreshTabs();
        }
        Autosave.clear();
    }

    /** Drop .bsw files on the window to open them. */
    private void installDropTarget() {
        TransferHandler th = new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport sup) {
                return sup.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
            }

            @Override
            @SuppressWarnings("unchecked")
            public boolean importData(TransferSupport sup) {
                try {
                    List<File> files = (List<File>) sup.getTransferable()
                            .getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
                    boolean any = false;
                    for (File f : files) {
                        if (f.getName().toLowerCase().endsWith(".bsw")) {
                            openFile(f);
                            any = true;
                        }
                    }
                    if (!any) {
                        statusLabel.setText("  " + Msg.t("dnd.only", "Drop .bsw workspace files to open them"));
                    }
                    return any;
                } catch (Exception e) {
                    return false;
                }
            }
        };
        getRootPane().setTransferHandler(th);
        for (Sketch sk : sketches) {
            sk.canvas.setTransferHandler(th);
        }
        dropHandler = th;
    }

    private TransferHandler dropHandler;

    // ── Recent files ─────────────────────────────────────────────────────────
    private List<File> recentFiles() {
        List<File> l = new ArrayList<>();
        for (String p : prefs.get("recent", "").split("\n")) {
            if (!p.trim().isEmpty()) {
                l.add(new File(p));
            }
        }
        return l;
    }

    private void addRecent(File f) {
        List<File> l = recentFiles();
        l.remove(f.getAbsoluteFile());
        l.add(0, f.getAbsoluteFile());
        saveRecent(l);
    }

    private void removeRecent(File f) {
        List<File> l = recentFiles();
        l.remove(f.getAbsoluteFile());
        saveRecent(l);
    }

    private void saveRecent(List<File> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(10, l.size()); i++) {
            sb.append(l.get(i).getAbsolutePath()).append('\n');
        }
        prefs.put("recent", sb.toString());
    }

    private void fillRecentMenu(JMenu m) {
        m.removeAll();
        List<File> l = recentFiles();
        if (l.isEmpty()) {
            JMenuItem none = new JMenuItem(Msg.t("recent.none", "No recent files"));
            none.setEnabled(false);
            m.add(none);
            return;
        }
        int i = 1;
        for (final File f : l) {
            JMenuItem mi = new JMenuItem((i <= 9 ? i + "  " : "    ") + f.getName());
            mi.setToolTipText(f.getAbsolutePath());
            mi.setEnabled(f.isFile());
            mi.addActionListener(e -> openFile(f));
            m.add(mi);
            i++;
        }
        m.addSeparator();
        JMenuItem clear = new JMenuItem(Msg.t("recent.clear", "Clear list"));
        clear.addActionListener(e -> prefs.put("recent", ""));
        m.add(clear);
    }

    private boolean save(boolean as) {
        File f = active.file;
        if (as || f == null || active.example != null) { // an example: always a copy somewhere else
            JFileChooser fc = chooser(Msg.t("ft.bsw", "BlocklySwing workspace (*.bsw)"), "bsw");
            if (examplesDir != null && Examples.inside(new File(fc.getCurrentDirectory(), "x"), examplesDir)) {
                fc.setCurrentDirectory(new File(System.getProperty("user.home")));
            }
            fc.setSelectedFile(new File(fc.getCurrentDirectory(), suggestName(fc.getCurrentDirectory(), "bsw") + ".bsw"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return false;
            }
            f = withExt(fc.getSelectedFile(), "bsw");
            if (examplesDir != null && Examples.inside(f, examplesDir)) {
                error(Msg.t("ex.noSaveThere", "That's the examples folder: examples can't be saved over.\nPick another folder (or use File → Save as Example…)."));
                return false;
            }
            for (Sketch sk : sketches) {
                if (sk != active && sk.file != null && sk.file.getAbsoluteFile().equals(f.getAbsoluteFile())) {
                    error(Msg.f("dlg.openElsewhere", "{0} is open in another tab. Close that tab first, or pick another name.", f.getName()));
                    return false;
                }
            }
            if (f.exists() && !f.equals(active.file) && !confirmOverwrite(f)) {
                return false;
            }
        }
        try {
            String json = canvas.toWorkspaceJson();
            Files.write(f.toPath(), BswSeal.seal(json).getBytes(StandardCharsets.UTF_8));
            active.file = f;
            active.example = null; // now the user's own copy
            prefs.put("lastDir", f.getParent());
            active.savedJson = json;
            addRecent(f);
            refreshTabs();
            showExampleBanner();
            statusLabel.setText("  " + Msg.t("st.savedTo", "Saved") + " " + f.getAbsolutePath());
            return true;
        } catch (IOException ex) {
            error(Msg.t("err.save", "Could not save:") + "\n" + ex.getMessage());
            return false;
        }
    }

    // ── Examples ─────────────────────────────────────────────────────────────
    private void fillExamplesMenu(JMenu m) {
        m.removeAll();
        List<String> warnings = new ArrayList<>();
        Map<String, List<Examples.Example>> all = Examples.load(examplesDir, warnings);
        if (all.isEmpty()) {
            JMenuItem none = new JMenuItem(Msg.t("ex.none", "No examples found"));
            none.setEnabled(false);
            m.add(none);
        }
        for (Map.Entry<String, List<Examples.Example>> en : all.entrySet()) {
            JMenu sub = new JMenu(Examples.folderLabel(en.getKey()));
            for (final Examples.Example ex : en.getValue()) {
                JMenuItem mi = new JMenuItem(ex.title() + (ex.board.isEmpty() ? "" : "   · " + ex.board));
                mi.setFont(Theme.fontFor(mi.getFont(), ex.title()));
                String d = ex.description();
                mi.setToolTipText(d.isEmpty() ? null : "<html><div style='width:320px'>" + escLines(d) + "</div></html>");
                mi.addActionListener(e -> openExample(ex));
                sub.add(mi);
            }
            sub.setFont(Theme.fontFor(sub.getFont(), sub.getText()));
            m.add(sub);
        }
        for (String w : warnings) {
            JMenuItem bad = new JMenuItem(w, SymbolIcon.WARNING); // drawn: a ⚠ character could pick a font without Sinhala / Tamil
            bad.setDisabledIcon(SymbolIcon.WARNING);
            bad.setFont(Theme.fontFor(bad.getFont(), w));
            bad.setEnabled(false);
            m.add(bad);
        }
    }

    private static String escLines(String s) {
        return esc(s).replace("\n", "<br>");
    }

    /** Open an example in its own tab, read-only: Save makes your own copy. */
    void openExample(Examples.Example ex) {
        for (Sketch sk : sketches) {
            if (sk.example != null && sk.example.file.equals(ex.file) && !isDirty(sk)) {
                activate(sk);
                return;
            }
        }
        try {
            String json = new String(Files.readAllBytes(ex.file.toPath()), StandardCharsets.UTF_8);
            if (BswSeal.check(json) != BswSeal.Status.OK) {
                error(Msg.f("ex.tampered", "{0} was changed outside BlocklySwing, so it isn't listed.", ex.file.getName()));
                return;
            }
            if (!useEmbedded(WorkspaceIO.embeddedBlocks(json), ex.title(), true)) {
                return;
            }
            WorkspaceIO.Result r = WorkspaceIO.fromJson(json, definitions);
            Sketch target = isBlank(active) ? active : addSketch();
            selectSavedBoard(r.board, r.fqbn, ex.file.getName());
            canvas.loadWorkspace(r);
            target.file = null;
            target.example = ex;
            target.savedJson = canvas.toWorkspaceJson();
            refresh();
            refreshTabs();
            showExampleBanner();
            if (!r.warnings.isEmpty()) {
                JOptionPane.showMessageDialog(this, String.join("\n", r.warnings),
                        Msg.t("dlg.openWarn", "Opened with warnings"), JOptionPane.WARNING_MESSAGE);
            }
        } catch (IOException | IllegalArgumentException e) {
            error(Msg.f("err.open", "Could not open {0}:", ex.file.getName()) + "\n" + e.getMessage());
        }
    }

    private void showExampleBanner() {
        Examples.Example ex = active == null ? null : active.example;
        if (ex != null) {
            String d = ex.description();
            // no emoji in the text: a font that has the emoji may lack Sinhala / Tamil, and the rest turns to boxes
            String text = Msg.t("ex.banner", "Example: read-only. Save makes your own copy.") + (d.isEmpty() ? "" : "   " + d);
            exampleBanner.setText(text);
            exampleBanner.setFont(Theme.fontFor(Theme.UI_FONT, text));
            exampleBanner.setIcon(Icons.get("help"));
            exampleBanner.setIconTextGap(8);
            exampleBanner.setToolTipText(d.isEmpty() ? null : "<html><div style='width:420px'>" + escLines(d) + "</div></html>");
        }
        exampleBanner.setVisible(ex != null);
    }

    /** Save the open sketch into the examples folder, with titles and descriptions in each language. */
    private void saveAsExample() {
        if (examplesDir == null) {
            return;
        }
        ExampleDialog d = new ExampleDialog(this, examplesDir, canvas.getBoard().name,
                active.example != null ? active.example : null,
                active.file != null ? active.file.getName().replaceAll("\\.bsw$", "") : "");
        d.setVisible(true);
        if (d.result == null) {
            return;
        }
        File f = d.result;
        try {
            if (f.exists()) {
                Examples.Example old = null;
                try {
                    old = Examples.read(f);
                } catch (IOException ignored) {
                }
                if (old != null && old.builtin) {
                    error(Msg.f("ex.builtin", "\"{0}\" is one of BlocklySwing's own examples and can't be replaced. Pick another name.", old.title()));
                    return;
                }
                if (JOptionPane.showConfirmDialog(this, Msg.f("ex.replace", "Replace the example \"{0}\"?",
                        old != null ? old.title() : f.getName()), APP, JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
                    return;
                }
            }
            Files.createDirectories(f.getParentFile().toPath());
            String json = Examples.withInfo(canvas.toWorkspaceJson(), d.titles, d.descriptions, false);
            Files.write(f.toPath(), BswSeal.seal(json).getBytes(StandardCharsets.UTF_8));
            statusLabel.setText("  " + Msg.f("ex.saved", "Saved as an example: File → Examples → {0} → {1}",
                    Examples.folderLabel(f.getParentFile().getName()), d.titles.get("en")));
        } catch (IOException | RuntimeException ex) {
            error(Msg.t("err.save", "Could not save:") + "\n" + ex.getMessage());
        }
    }

    /** Arduino IDE wants sketch.ino inside a folder named sketch. */
    private void exportIno() {
        JFileChooser fc = chooser(Msg.t("ft.ino", "Arduino sketch (*.ino)"), "ino");
        fc.setSelectedFile(new File(fc.getCurrentDirectory(), (active.file != null
                ? active.file.getName().replaceAll("\\.bsw$", "") : suggestName(fc.getCurrentDirectory(), "ino")) + ".ino"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File f = withExt(fc.getSelectedFile(), "ino");
        String base = f.getName().substring(0, f.getName().length() - 4);
        File parent = f.getParentFile();
        if (parent != null && !parent.getName().equals(base)) {
            f = new File(new File(parent, base), f.getName());
        }
        if (f.exists() && !confirmOverwrite(f)) {
            return;
        }
        try {
            Files.createDirectories(f.getParentFile().toPath());
            Files.write(f.toPath(), codeView.getText().getBytes(StandardCharsets.UTF_8));
            statusLabel.setText("  " + Msg.t("st.exported", "Exported") + " " + f.getAbsolutePath());
        } catch (IOException ex) {
            error(Msg.t("err.export", "Could not export:") + "\n" + ex.getMessage());
        }
    }

    private void copyCode() {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(codeView.getText()), null);
        statusLabel.setText("  " + Msg.t("st.copied", "Code copied to clipboard"));
    }

    private void clearAll() {
        if (canvas.getRoots().isEmpty()) {
            return;
        }
        int ok = JOptionPane.showConfirmDialog(this,
                Msg.t("dlg.clear", "Remove all blocks? (You can undo this, and they go to the trash.)"),
                Msg.t("m.clear", "Clear all"), JOptionPane.YES_NO_OPTION);
        if (ok == JOptionPane.YES_OPTION) {
            canvas.clearBlocks();
        }
    }

    private void showHelp() {
        String[][] rows = {
                {"#", Msg.t("h.mouse", "Mouse")},
                {Msg.t("hk.1", "Drag a block"), Msg.t("hd.1", "move it and every block below it")},
                {Msg.t("hk.2", "Shift + drag"), Msg.t("hd.2", "move just that block; the stack closes up")},
                {Msg.t("hk.3", "Drop near a notch"), Msg.t("hd.3", "snaps — a ghost shows where it will land")},
                {Msg.t("hk.4", "Round blocks"), Msg.t("hd.4", "drop into a socket (darker hole) to use as a value")},
                {Msg.t("hk.5", "Click a white field"), Msg.t("hd.5", "edit in place · pins open the board's pin list")},
                {Msg.t("hk.6", "Gear icon"), Msg.t("hd.6", "add / remove else-if, else, cases, default")},
                {Msg.t("hk.7", "Double-click"), Msg.t("hd.7", "edit all parameters (collapsed blocks expand)")},
                {Msg.t("hk.8", "Right-click"), Msg.t("hd.8", "comment, collapse, disable, inputs, copy, delete…")},
                {Msg.t("hk.9", "Drag to trash / left panel"), Msg.t("hd.9", "delete · click the trash to restore")},
                {Msg.t("hk.10", "Drag empty space"), Msg.t("hd.10", "box-select (Ctrl+click toggles)")},
                {Msg.t("hk.11", "Wheel / Shift+wheel / Ctrl+wheel"), Msg.t("hd.11", "zoom / scroll sideways / scroll")},
                {Msg.t("hk.12", "Middle-drag, Space+drag, Alt+drag"), Msg.t("hd.12", "pan")},
                {Msg.t("hk.13", "Click a code line / flowchart shape"), Msg.t("hd.13", "select its block")},
                {Msg.t("hk.14", "Flowchart: drag · wheel"), Msg.t("hd.14", "pan · zoom")},
                {"#", Msg.t("h.keys", "Keyboard")},
                {"Ctrl+N / O / S / Shift+S", Msg.t("hd.15", "new tab / open / save / save as")},
                {"Ctrl+W · Ctrl+Tab · Ctrl+PgUp/PgDn", Msg.t("hd.16", "close tab · switch tabs")},
                {"Ctrl+M · Ctrl+Shift+E", Msg.t("hd.17", "minimap · export blocks as picture / PDF")},
                {"Ctrl+E · Ctrl+Shift+C", Msg.t("hd.18", "export .ino · copy code")},
                {"Ctrl+R · Ctrl+U · Ctrl+Shift+M", Msg.t("hd.35", "verify / compile · upload · serial monitor")},
                {"Ctrl+Z · Ctrl+Y / Ctrl+Shift+Z", Msg.t("hd.19", "undo · redo")},
                {"Ctrl+C / X / V", Msg.t("hd.20", "copy / cut / paste blocks (paste at mouse)")},
                {"Ctrl+D · Del", Msg.t("hd.21", "duplicate · delete")},
                {"Ctrl+A · Esc", Msg.t("hd.22", "select all · deselect / cancel drag")},
                {"Ctrl+/", Msg.t("hd.23", "disable / enable block")},
                {"Enter / F2", Msg.t("hd.24", "edit selected block")},
                {"Arrows · Shift+arrows", Msg.t("hd.25", "move 1 px · one grid step")},
                {"Tab · Shift+Tab", Msg.t("hd.26", "next · previous block")},
                {"Alt+Up / Down / Left / Right", Msg.t("hd.27", "previous · next · out of · into a block")},
                {"Ctrl+F, then Enter", Msg.t("hd.28", "find a block and add it after the selection")},
                {"Ctrl+Shift+V · Ctrl+Alt+M · Ctrl+Shift+N", Msg.t("hd.29", "new variable · comment · note")},
                {"Ctrl+Shift+L", Msg.t("hd.30", "clean up")},
                {"Ctrl+= / - / 0 / 1", Msg.t("hd.31", "zoom in / out / 100% / fit")},
                {"Ctrl+G · Ctrl+Shift+G", Msg.t("hd.32", "grid · snap")},
                {"F7", Msg.t("hd.33", "switch Code / Flowchart")},
                {"F8", Msg.t("hd.34", "next warning")},
        };
        StringBuilder sb = new StringBuilder("<html><table cellpadding=2>");
        for (String[] r : rows) {
            if ("#".equals(r[0])) {
                sb.append("<tr><td colspan=2><br><b style='color:").append(hex(Theme.BLUE)).append("'>")
                        .append(r[1]).append("</b></td></tr>");
            } else {
                sb.append("<tr><td valign=top width=250><b style='color:").append(hex(Theme.ACCENT)).append("'>").append(r[0])
                        .append("</b></td><td valign=top width=360>")
                        .append(r[1]).append("</td></tr>");
            }
        }
        sb.append("</table></html>");
        JLabel l = new JLabel(sb.toString());
        JScrollPane sp = new JScrollPane(l);
        sp.setPreferredSize(new Dimension(680, 560));
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(null);
        JOptionPane.showMessageDialog(this, sp, Msg.t("m.shortcuts", "Keyboard & mouse"),
                JOptionPane.PLAIN_MESSAGE, Icons.get("help"));
    }

    private static String hex(Color c) {
        return String.format("#%06x", c.getRGB() & 0xffffff);
    }

    // ── Custom blocks (Block Editor, library, blocks carried by sketches) ────
    private final Map<String, List<BlockDefinition>> builtinCategories = new java.util.LinkedHashMap<>();
    /** The user's library (data/blocks/library.json). */
    CustomLibrary library;
    /** Custom blocks from opened sketches that aren't in the library (this session only). */
    private final CustomLibrary sketchBlocks = new CustomLibrary();

    /** Put the custom blocks into {@code cats}, after the built-in categories. */
    private void mergeCustom(Map<String, List<BlockDefinition>> cats, List<String> problems) {
        java.util.Set<String> builtin = new java.util.HashSet<>();
        for (List<BlockDefinition> l : builtinCategories.values()) {
            for (BlockDefinition d : l) {
                builtin.add(d.type);
            }
        }
        List<BlockDefinition> custom = new ArrayList<>(library.definitions(problems));
        java.util.Set<String> inLib = new java.util.HashSet<>();
        for (BlockDefinition d : custom) {
            inLib.add(d.type);
        }
        for (BlockDefinition d : sketchBlocks.definitions(problems)) {
            if (!inLib.contains(d.type)) {
                custom.add(d);
            }
        }
        List<String> order = new ArrayList<>(library.categories.keySet());
        for (String c : sketchBlocks.categories.keySet()) {
            if (!order.contains(c)) {
                order.add(c);
            }
        }
        for (String c : order) {
            for (BlockDefinition d : custom) {
                if (!d.category.equals(c)) {
                    continue;
                }
                if (builtin.contains(d.type)) {
                    problems.add(Msg.f("lib.clash", "Custom block '{0}' has the same name as a built-in block: not loaded", d.type));
                    continue;
                }
                cats.computeIfAbsent(c, k -> new ArrayList<>()).add(d);
            }
        }
    }

    /** Built-in + custom blocks again (after the Block Editor saved, or a sketch brought blocks). */
    void applyBlocks(java.util.Set<String> changedTypes) {
        List<String> problems = new ArrayList<>();
        categoriesRef.clear();
        for (Map.Entry<String, List<BlockDefinition>> e : builtinCategories.entrySet()) {
            categoriesRef.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        mergeCustom(categoriesRef, problems);
        definitions.clear();
        definitions.putAll(BlockLoader.byType(categoriesRef));
        NameCheck.setDefinitions(definitions.values());
        toolbox.refreshPalette();
        for (Sketch s : sketches) {
            if (changedTypes == null || s.canvas.uses(changedTypes)) {
                s.canvas.reloadBlocks();
            }
        }
        refresh();
        if (!problems.isEmpty()) {
            statusLabel.setText("  " + problems.get(0));
        }
    }

    /** Save the library; false (after saying why) if it couldn't be written. */
    boolean saveLibrary() {
        try {
            library.save(CustomLibrary.defaultFile());
            return true;
        } catch (IOException e) {
            error(Msg.t("lib.saveFailed", "Couldn't save your block library:") + "\n" + e.getMessage());
            return false;
        }
    }

    /** All built-in block types. */
    java.util.Set<String> builtinTypes() {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (List<BlockDefinition> l : builtinCategories.values()) {
            for (BlockDefinition d : l) {
                s.add(d.type);
            }
        }
        return s;
    }

    Map<String, List<BlockDefinition>> builtinCategories() {
        return builtinCategories;
    }

    Map<String, BlockDefinition> definitions() {
        return definitions;
    }

    /** How many blocks of {@code type} the open sketches have. */
    int blocksInUse(String type) {
        int n = 0;
        for (Sketch s : sketches) {
            n += s.canvas.count(type);
        }
        return n;
    }

    /**
     * A sketch's own copies of custom blocks: new ones can join the library
     * (or be used for this session); ones that differ from yours: pick which.
     * {@code ask}=false (crash recovery): use them for this session, keep yours.
     * False if the user cancelled.
     */
    boolean useEmbedded(CustomLibrary emb, String sketchName, boolean ask) {
        if (emb.blocks.isEmpty()) {
            return true;
        }
        java.util.Set<String> builtin = builtinTypes();
        List<Map<String, Object>> fresh = new ArrayList<>(), differ = new ArrayList<>();
        for (Map<String, Object> b : emb.blocks) {
            String t = MiniJson.str(b, "type", "");
            if (t.isEmpty() || builtin.contains(t)) {
                continue;
            }
            Map<String, Object> mine = library.block(t) != null ? library.block(t) : sketchBlocks.block(t);
            if (mine == null) {
                fresh.add(b);
            } else if (!MiniJson.write(mine).equals(MiniJson.write(b))) {
                differ.add(b);
            }
        }
        java.util.Set<String> changed = new java.util.HashSet<>();
        boolean libChanged = false;
        if (!differ.isEmpty() && ask) {
            Object[] opts = {Msg.t("emb.useSketch", "Use the sketch's"), Msg.t("emb.keepMine", "Keep mine"), Msg.t("dlg.cancel", "Cancel")};
            int c = JOptionPane.showOptionDialog(this, Msg.f("emb.differ",
                    "{0} has its own version of blocks you also have: {1}.\nWhich version should be used?", sketchName, names(differ)),
                    APP, JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
            if (c == 2 || c < 0) {
                return false;
            }
            if (c == 0) {
                for (Map<String, Object> b : differ) {
                    String t = MiniJson.str(b, "type", "");
                    if (library.block(t) != null) {
                        library.put(CustomLibrary.copy(b));
                        libChanged = true;
                    } else {
                        sketchBlocks.put(CustomLibrary.copy(b));
                    }
                    changed.add(t);
                }
            }
        }
        if (!fresh.isEmpty()) {
            int c = 1;
            if (ask) {
                Object[] opts = {Msg.t("emb.addLib", "Add to my library"), Msg.t("emb.session", "Only for now")};
                c = JOptionPane.showOptionDialog(this, Msg.f("emb.fresh",
                        "{0} uses custom blocks you don't have: {1}.\nThey work in this sketch either way. Add them to your library?", sketchName, names(fresh)),
                        APP, JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
            }
            CustomLibrary into = c == 0 ? library : sketchBlocks;
            for (Map<String, Object> b : fresh) {
                String cat = MiniJson.str(b, "category", CustomLibrary.DEFAULT_CATEGORY);
                into.categories.putIfAbsent(cat, emb.categories.getOrDefault(cat, CustomLibrary.DEFAULT_COLOR));
                into.put(CustomLibrary.copy(b));
                changed.add(MiniJson.str(b, "type", ""));
            }
            libChanged |= c == 0;
        }
        if (libChanged) {
            saveLibrary();
        }
        if (!changed.isEmpty()) {
            applyBlocks(changed);
        }
        return true;
    }

    private static String names(List<Map<String, Object>> blocks) {
        List<String> n = new ArrayList<>();
        for (Map<String, Object> b : blocks) {
            n.add("'" + BlockEditor.labelOf(MiniJson.str(b, "label", MiniJson.str(b, "type", "?"))) + "'");
        }
        return String.join(", ", n);
    }

    private BlockEditor blockEditor;

    private void openBlockEditor() {
        if (blockEditor == null || !blockEditor.isDisplayable()) {
            blockEditor = new BlockEditor(this, boards);
        }
        blockEditor.setVisible(true);
        blockEditor.toFront();
    }

    /** The board the current sketch is for (the editor previews code for it). */
    Board currentBoard() {
        return canvas.getBoard();
    }

    ArduinoCli cli() {
        return cli;
    }

    private void showWarnings() {
        JTextArea t = new JTextArea(String.join("\n", BlockLoader.getWarnings()), 12, 60);
        t.setEditable(false);
        JOptionPane.showMessageDialog(this, new JScrollPane(t), Msg.t("m.loadWarnings", "Block loading warnings"),
                JOptionPane.WARNING_MESSAGE);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────
    private JFileChooser chooser(String desc, String ext) {
        String last = prefs.get("lastDir", null);
        JFileChooser fc = new JFileChooser(active.file != null ? active.file.getParentFile()
                : last != null ? new File(last) : null);
        fc.setFileFilter(new FileNameExtensionFilter(desc, ext));
        return fc;
    }

    private static File withExt(File f, String ext) {
        return f.getName().toLowerCase().endsWith("." + ext) ? f : new File(f.getParentFile(), f.getName() + "." + ext);
    }

    private static final java.util.regex.Pattern STAMP = java.util.regex.Pattern.compile("_\\d{8}_\\d{4}(_\\d+)?$");

    /**
     * A name for Save / Save As / Export: sketch_20261122_2215 for a new
     * sketch; for a saved one its name with a new time stamp (so Save As
     * doesn't overwrite it by accident). _2, _3… if that name is taken.
     */
    private String suggestName(File dir, String ext) {
        String base = active.example != null ? active.example.file.getName().replaceAll("\\.bsw$", "")
                : active.file == null ? "sketch" : STAMP.matcher(active.file.getName().replaceAll("\\.bsw$", "")).replaceFirst("");
        String name = base + "_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmm").format(new java.util.Date());
        String n = name;
        for (int i = 2; dir != null && new File(dir, n + "." + ext).exists(); i++) {
            n = name + "_" + i;
        }
        return n;
    }

    private boolean confirmOverwrite(File f) {
        return JOptionPane.showConfirmDialog(this, Msg.f("dlg.replace", "{0} already exists. Replace it?", f.getName()),
                APP, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    private void error(String msg) {
        JOptionPane.showMessageDialog(this, msg, APP, JOptionPane.ERROR_MESSAGE);
    }

    private static JMenuItem item(String text, String icon, String keys, Runnable r) {
        JMenuItem mi = new JMenuItem(text, icon != null ? Icons.get(icon) : null);
        if (keys != null) {
            mi.setAccelerator(KeyStroke.getKeyStroke(keys));
        }
        mi.addActionListener(e -> r.run());
        return mi;
    }

    /** Show a shortcut that the canvas handles (not a global accelerator). */
    private static JMenuItem hinted(JMenuItem mi, String hint) {
        mi.setText("<html>" + mi.getText() + "&nbsp;&nbsp;&nbsp;<span style='color:#7f849c'>" + hint + "</span></html>");
        return mi;
    }

    private static Action action(Runnable r) {
        return new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        };
    }

    // ── Entry point ──────────────────────────────────────────────────────────
    public static void main(String[] args) {
        Msg.load(AppData.prefs().get("language", "en"));
        Theme.install(AppData.prefs().getBoolean("darkTheme", true));
        String blocksArg = "blocks";
        File openArg = null;
        for (String a : args) {
            if (a.toLowerCase().endsWith(".bsw")) {
                openArg = new File(a);
            } else {
                blocksArg = a;
            }
        }
        final File toOpen = openArg;
        File dir = BlockLoader.locateBlocksDir(blocksArg);
        final Map<String, List<BlockDefinition>> categories = BlockLoader.loadAll(dir);
        File boardsDir = new File(dir.getParentFile() == null ? new File(".") : dir.getAbsoluteFile().getParentFile(), "boards");
        if (!boardsDir.isDirectory()) {
            boardsDir = BlockLoader.locateBlocksDir("boards");
        }
        final List<Board> boards = Board.loadAll(boardsDir, BlockLoader.getWarnings());
        ArduinoEnv.current = scanArduino(AppData.prefs());
        final MainWindow[] win = {null};
        Thread finder = new Thread(() -> { // installations, for the menu-bar label: may run reg query, so not on the UI thread
            ArduinoFinder.quick();
            SwingUtilities.invokeLater(() -> {
                if (win[0] != null) {
                    win[0].updateCoreLabel(win[0].canvas.getBoard());
                }
            });
        }, "find-installs");
        finder.setDaemon(true);
        finder.start();

        SwingUtilities.invokeLater(() -> {
            MainWindow w = new MainWindow(categories, boards);
            w.examplesDir = Examples.dir(dir);
            win[0] = w;
            w.setVisible(true);
            w.canvas.requestFocusInWindow();
            w.offerRecovery();
            if (toOpen != null && toOpen.isFile()) {
                w.openFile(toOpen);
            }
            if (categories.isEmpty()) {
                JOptionPane.showMessageDialog(w, Msg.t("err.noBlocks", "No block definitions were loaded.") + "\n"
                        + dir.getAbsolutePath(), APP, JOptionPane.WARNING_MESSAGE);
            } else if (!BlockLoader.getWarnings().isEmpty()) {
                w.showWarnings();
            }
        });
    }

    // ── Demo hooks (the promo video in test/blocklyswing/PromoPlay drives the app with these) ──
    BlockCanvas demoCanvas() {
        return canvas;
    }

    ToolboxPanel demoToolbox() {
        return toolbox;
    }

    ToolsPanel demoTools() {
        showTools("out");
        return tools;
    }

    JButton demoButton(String which) {
        return "upload".equals(which) ? uploadBtn : "verify".equals(which) ? verifyBtn : monitorBtn;
    }

    void demoShowRight(boolean flow) {
        showRight(flow);
    }

    void demoNewTab() {
        addSketch();
    }

    void demoOpenExample(File f) throws IOException {
        openExample(Examples.read(f));
    }

    /** Shows a port in the list (nothing is connected). */
    void demoPort(String label) {
        portCombo.addItem(label);
        portCombo.setSelectedItem(label);
    }

    BlockEditor demoBlockEditor() {
        openBlockEditor();
        return blockEditor;
    }

    /** Closes the side panel the app opened (Output). */
    void demoHideTools() {
        hideTools();
    }

    /** A second window, in the language Msg has now (for showing the translations). */
    static MainWindow demoCreate() {
        File dir = BlockLoader.locateBlocksDir("blocks");
        Map<String, List<BlockDefinition>> categories = BlockLoader.loadAll(dir);
        File boardsDir = new File(dir.getAbsoluteFile().getParentFile(), "boards");
        MainWindow w = new MainWindow(categories, Board.loadAll(boardsDir, new ArrayList<String>()));
        w.examplesDir = Examples.dir(dir);
        return w;
    }
}
