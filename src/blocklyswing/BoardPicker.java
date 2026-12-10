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
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Choose a board: search box, favourites (click the star), our own boards,
 * then every board of each installed Arduino core.
 */
final class BoardPicker extends JDialog {

    /** Result of the dialog: a board, and possibly a new list after a rescan. */
    static final class Result {
        Board board;
        List<Board> boards;
    }

    private final Preferences prefs;
    private List<Board> boards;
    private final Supplier<List<Board>> rescan;
    private final DefaultListModel<Object> model = new DefaultListModel<>();
    private final JList<Object> list = new JList<Object>(model) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true; // rows as wide as the list: long names get "…", the fqbn stays visible
        }
    };
    private final JTextField search = new JTextField();
    private final JLabel status = new JLabel();
    private final Set<String> favourites = new LinkedHashSet<>();
    private final Result result = new Result();

    private BoardPicker(Window owner, List<Board> boards, Board current, Preferences prefs,
            Supplier<List<Board>> rescan) {
        super(owner, Msg.t("bp.title", "Choose a board"), ModalityType.APPLICATION_MODAL);
        this.prefs = prefs;
        this.boards = boards;
        this.rescan = rescan;
        for (String k : prefs.get("favBoards", "").split("\n")) {
            if (!k.trim().isEmpty()) {
                favourites.add(k.trim());
            }
        }

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(new EmptyBorder(12, 12, 12, 12));
        root.setBackground(Theme.BASE);

        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        JLabel sl = new JLabel(Msg.t("bp.search", "Search"));
        sl.setForeground(Theme.SUBTEXT);
        top.add(sl, BorderLayout.WEST);
        search.setToolTipText(Msg.t("bp.searchTip", "Type part of a name or fqbn, e.g. \"nano\", \"s3\", \"d1 mini\""));
        top.add(search, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Renderer());
        list.setBackground(Theme.MANTLE);
        list.setFixedCellHeight(-1);
        JScrollPane sp = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createLineBorder(Theme.SURFACE0));
        root.add(sp, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);
        status.setForeground(Theme.SUBTEXT);
        bottom.add(status, BorderLayout.NORTH);
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        JButton folders = new JButton(Msg.t("bp.folders", "Arduino folders…"));
        folders.setToolTipText(Msg.t("bp.foldersTip", "Where Arduino keeps its boards and libraries — found automatically, or set it here"));
        folders.addActionListener(e -> doRescan());
        left.add(folders);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        JButton cancel = new JButton(Msg.t("btn.cancel", "Cancel"));
        cancel.addActionListener(e -> dispose());
        JButton ok = new JButton(Msg.t("bp.select", "Select"));
        ok.addActionListener(e -> choose());
        right.add(cancel);
        right.add(ok);
        buttons.add(left, BorderLayout.WEST);
        buttons.add(right, BorderLayout.EAST);
        bottom.add(buttons, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(ok);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { rebuild(null); }
            public void removeUpdate(DocumentEvent e) { rebuild(null); }
            public void changedUpdate(DocumentEvent e) { rebuild(null); }
        });
        search.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN || e.getKeyCode() == KeyEvent.VK_UP) {
                    move(e.getKeyCode() == KeyEvent.VK_DOWN ? 1 : -1);
                    e.consume();
                }
            }
        });
        list.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN || e.getKeyCode() == KeyEvent.VK_UP) {
                    move(e.getKeyCode() == KeyEvent.VK_DOWN ? 1 : -1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    choose();
                    e.consume();
                } else if (e.getKeyChar() == '*') {
                    toggleFavourite(list.getSelectedValue());
                }
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i < 0 || !list.getCellBounds(i, i).contains(e.getPoint())) {
                    return;
                }
                Object v = model.get(i);
                if (!(v instanceof Board)) {
                    list.clearSelection();
                    return;
                }
                if (e.getX() < 30) {
                    toggleFavourite(v);
                } else if (e.getClickCount() == 2) {
                    choose();
                }
            }
        });

        rebuild(current);
        updateStatus();
        setSize(620, 600);
        setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(search::requestFocusInWindow);
    }

    static Result show(Window owner, List<Board> boards, Board current, Preferences prefs,
            Supplier<List<Board>> rescan) {
        BoardPicker d = new BoardPicker(owner, boards, current, prefs, rescan);
        d.setVisible(true);
        return d.result;
    }

    private void doRescan() {
        List<Board> nb = rescan.get();
        if (nb != null) {
            boards = nb;
            result.boards = nb;
            rebuild(null);
            updateStatus();
        }
    }

    private void updateStatus() {
        ArduinoEnv env = ArduinoEnv.current;
        String html;
        if (env == null || !env.found()) {
            html = Msg.t("bp.notFound", "Arduino wasn't found, so only BlocklySwing's own boards are listed. "
                    + "Install Arduino IDE (or arduino-cli) and your board cores, then press Arduino folders… to look again.");
        } else {
            html = Msg.f("bp.found", "Arduino: {0} boards from {1} cores, in {2}", env.boardCount(), env.platforms.size(),
                    env.dataDir != null ? env.dataDir.getPath() : env.ideDir != null ? env.ideDir.getPath() : "?");
        }
        status.setText("<html><body style='width:520px'>" + html.replace("&", "&amp;").replace("<", "&lt;") + "</body></html>");
    }

    private void choose() {
        Object v = list.getSelectedValue();
        if (v instanceof Board) {
            result.board = (Board) v;
            dispose();
        }
    }

    private void move(int dir) {
        int i = list.getSelectedIndex();
        for (int j = i + dir; j >= 0 && j < model.size(); j += dir) {
            if (model.get(j) instanceof Board) {
                list.setSelectedIndex(j);
                list.ensureIndexIsVisible(j);
                return;
            }
        }
    }

    private void toggleFavourite(Object v) {
        if (!(v instanceof Board)) {
            return;
        }
        String k = ((Board) v).key();
        if (!favourites.remove(k)) {
            favourites.add(k);
        }
        prefs.put("favBoards", String.join("\n", favourites));
        rebuild((Board) v);
    }

    /** Fill the list for the current search; keep {@code keep} selected if shown. */
    private void rebuild(Board keep) {
        if (keep == null && list.getSelectedValue() instanceof Board) {
            keep = (Board) list.getSelectedValue();
        }
        String[] words = search.getText().trim().toLowerCase().split("\\s+");
        Map<String, List<Board>> groups = new LinkedHashMap<>();
        List<Board> favs = new ArrayList<>();
        for (Board b : boards) {
            if (!matches(b, words)) {
                continue;
            }
            if (favourites.contains(b.key())) {
                favs.add(b);
            }
            groups.computeIfAbsent(b.group == null || b.group.isEmpty() ? "Boards" : b.group, g -> new ArrayList<>()).add(b);
        }
        model.clear();
        if (!favs.isEmpty()) {
            model.addElement(Msg.t("bp.favourites", "Favourites"));
            for (Board b : favs) {
                model.addElement(b);
            }
        }
        for (Map.Entry<String, List<Board>> g : groups.entrySet()) {
            model.addElement(g.getKey() + "   (" + g.getValue().size() + ")");
            for (Board b : g.getValue()) {
                model.addElement(b);
            }
        }
        if (model.isEmpty()) {
            model.addElement(Msg.t("bp.none", "No board matches"));
        }
        int sel = -1;
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i) == keep) {
                sel = i;
                break;
            }
        }
        if (sel < 0) {
            for (int i = 0; i < model.size(); i++) {
                if (model.get(i) instanceof Board) {
                    sel = i;
                    break;
                }
            }
        }
        if (sel >= 0) {
            list.setSelectedIndex(sel);
            // show the group heading above the first board of a group too
            list.ensureIndexIsVisible(sel > 0 && !(model.get(sel - 1) instanceof Board) ? sel - 1 : sel);
        }
    }

    private static boolean matches(Board b, String[] words) {
        String hay = (b.name + " " + b.fqbn + " " + b.group).toLowerCase();
        for (String w : words) {
            if (!w.isEmpty() && !hay.contains(w)) {
                return false;
            }
        }
        return true;
    }

    private final class Renderer implements ListCellRenderer<Object> {
        private final JPanel row = new JPanel(new BorderLayout(6, 0));
        private final JLabel star = new JLabel();
        private final JLabel name = new JLabel();
        private final JLabel fqbn = new JLabel();
        private final JLabel header = new JLabel();

        Renderer() {
            row.setBorder(new EmptyBorder(3, 6, 3, 10));
            star.setPreferredSize(new Dimension(20, 16));
            row.add(star, BorderLayout.WEST);
            row.add(name, BorderLayout.CENTER);
            row.add(fqbn, BorderLayout.EAST);
            fqbn.setFont(Theme.UI_FONT.deriveFont(Theme.UI_FONT.getSize2D() - 1f));
            header.setBorder(new EmptyBorder(10, 8, 4, 8));
            header.setFont(Theme.UI_BOLD);
            header.setOpaque(true);
        }

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object v, int index, boolean selected, boolean focus) {
            if (!(v instanceof Board)) {
                header.setText(String.valueOf(v));
                header.setFont(Theme.fontFor(Theme.UI_BOLD, header.getText()));
                header.setBackground(Theme.MANTLE);
                header.setForeground(Theme.ACCENT);
                return header;
            }
            Board b = (Board) v;
            star.setIcon(favourites.contains(b.key()) ? SymbolIcon.STAR : SymbolIcon.STAR_EMPTY);
            star.setToolTipText(Msg.t("bp.starTip", "Favourite (click, or press *)"));
            name.setText(b.name);
            name.setFont(Theme.fontFor(Theme.UI_FONT, b.name));
            fqbn.setText(b.fqbn.isEmpty() ? "" : Board.baseOf(b.fqbn));
            Color bg = selected ? Theme.SEL_BG : Theme.MANTLE;
            row.setBackground(bg);
            name.setForeground(selected ? Theme.SEL_FG : Theme.TEXT);
            fqbn.setForeground(selected ? new Color(0xdbe6ff) : Theme.OVERLAY);
            return row;
        }
    }
}
