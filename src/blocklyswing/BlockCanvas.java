/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * BlockCanvas — the workspace view: interaction, zoom/pan, snapping, grid,
 * notes, trash, clipboard, keyboard navigation and rendering.
 * Geometry: BlockShapes. Drawing: BlockRenderer. Model: Workspace / Block.
 */
public class BlockCanvas extends JPanel {

    // ── Model ─────────────────────────────────────────────────────────────────
    private final Workspace ws = new Workspace();
    private final List<Block> roots = ws.roots;
    private final Set<Block> selected = new LinkedHashSet<>();
    private Workspace.Note selectedNote;
    private Map<String, BlockDefinition> definitions;
    private Board board = Board.fallbackUno();

    // ── Grid ──────────────────────────────────────────────────────────────────
    public enum GridStyle { DOTS, LINES }
    private boolean showGrid = true;
    private boolean showMinimap = true;
    private boolean minimapDrag;
    private boolean snapToGrid = false;
    private int gridSize = 24;
    private GridStyle gridStyle = GridStyle.DOTS;

    // ── Press / drag state ────────────────────────────────────────────────────
    private Block pressBlock;
    private Block.Part pressPart;
    private Point pressScreen;
    private boolean pressShift, pressGroup;
    private boolean dragStarted;
    private Block dragging;
    private double dragOffX, dragOffY;
    private final List<Block> groupRoots = new ArrayList<>();
    private final List<Point2D.Double> groupOffsets = new ArrayList<>();
    private String dragSnapshot;
    private boolean fromToolbox;
    private boolean overTrash;
    private Connection candidate;
    private Point lastMouse = new Point(0, 0);

    // notes
    private Workspace.Note dragNote;
    private boolean resizeNote;
    private int noteOffX, noteOffY;

    // ── Hover ─────────────────────────────────────────────────────────────────
    private Block hoverBlock;
    private Block.Part hoverPart;
    private int hoverOverlay = -1;

    // ── Rubber band ───────────────────────────────────────────────────────────
    private boolean selecting;
    private int selX, selY, selW, selH;

    // ── Zoom / pan ────────────────────────────────────────────────────────────
    private double scale = 1.0, translateX = 0, translateY = 0;
    private int lastPanX, lastPanY;
    private boolean panning, spaceDown;
    private final Timer autoScroll;

    // ── Inline editor ─────────────────────────────────────────────────────────
    private JTextField inlineField;
    private Block inlineBlock;
    private BlockDefinition.Param inlineParam;

    // ── Undo ──────────────────────────────────────────────────────────────────
    private final List<String> undoStack = new ArrayList<>();
    private final List<String> redoStack = new ArrayList<>();
    private static final int MAX_UNDO = 100;
    private String nudgeSnapshot;
    private long nudgeTime;

    // ── Clipboard ─────────────────────────────────────────────────────────────
    private static final String CLIP_TAG = "BlocklySwing-clipboard\n";
    private String internalClip;

    // ── Callbacks ─────────────────────────────────────────────────────────────
    private Consumer<List<Block>> onChangeListener;
    private Runnable onSelectionListener;
    private Consumer<Boolean> trashListener;
    private Runnable onViewListener;
    private Runnable onPaletteListener;
    private Runnable onExportListener;
    private String paletteSignature = "";

    private static final double SNAP_DIST = 30;
    private static final int DRAG_THRESHOLD = 4;
    private static final double MIN_SCALE = 0.2, MAX_SCALE = 3.0;
    private static final int EDGE = 28;

    // overlay button ids
    private static final int OV_TRASH = 0, OV_FIT = 1, OV_IN = 2, OV_OUT = 3;

    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList(
            "int", "long", "float", "double", "bool", "boolean", "char", "byte", "void", "if", "else",
            "while", "for", "do", "switch", "case", "default", "break", "continue", "return", "true",
            "false", "const", "static", "unsigned", "signed", "String", "HIGH", "LOW", "INPUT",
            "OUTPUT", "INPUT_PULLUP", "setup", "loop", "class", "struct", "new", "delete", "word"));

    /** A place where the dragged stack can connect. */
    private static final class Connection {
        static final int NEXT = 0, STMT = 1, ABOVE = 2, INPUT = 3;
        final int kind;
        final Block host;
        final String name;      // slot or param name
        final double px, py;    // where the dragged block's top-left will be
        Connection(int kind, Block host, String name, double px, double py) {
            this.kind = kind; this.host = host; this.name = name; this.px = px; this.py = py;
        }
    }

    public BlockCanvas() {
        setBackground(Theme.BASE);
        setFocusable(true);
        setOpaque(true);
        setLayout(null);
        ToolTipManager.sharedInstance().registerComponent(this);

        autoScroll = new Timer(30, e -> autoScrollTick());
        bindKeys();

        MouseAdapter mouse = new MouseAdapter() {
            public void mousePressed(MouseEvent e)   { onPress(e); }
            public void mouseDragged(MouseEvent e)   { lastMouse = e.getPoint(); onDrag(e); }
            public void mouseReleased(MouseEvent e)  { onRelease(e); }
            public void mouseMoved(MouseEvent e)     { lastMouse = e.getPoint(); onMove(e); }
            public void mouseExited(MouseEvent e)    { setHover(null, null); hoverOverlay = -1; repaint(); }
            public void mouseWheelMoved(MouseWheelEvent e) { onWheel(e); }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  KEYBOARD
    // ═════════════════════════════════════════════════════════════════════════

    private void bindKeys() {
        key("ESCAPE", () -> {
            if (dragging != null || dragStarted) {
                cancelDrag();
            } else {
                selected.clear();
                selectedNote = null;
                fireSelection();
                repaint();
            }
        });
        key("DELETE", this::deleteSelected);
        key("BACK_SPACE", this::deleteSelected);
        key("ctrl D", this::duplicateSelected);
        key("ctrl A", this::selectAll);
        key("ctrl C", this::copySelection);
        key("ctrl X", this::cutSelection);
        key("ctrl V", this::paste);
        key("ctrl SLASH", this::toggleDisableSelected);
        key("ENTER", this::editSelected);
        key("F2", this::editSelected);
        key("TAB", () -> cycleSelection(1));
        key("shift TAB", () -> cycleSelection(-1));
        key("alt UP", () -> navigate(KeyEvent.VK_UP));
        key("alt DOWN", () -> navigate(KeyEvent.VK_DOWN));
        key("alt LEFT", () -> navigate(KeyEvent.VK_LEFT));
        key("alt RIGHT", () -> navigate(KeyEvent.VK_RIGHT));
        for (String dir : new String[]{"UP", "DOWN", "LEFT", "RIGHT"}) {
            final String d = dir;
            key(dir, () -> nudge(d, false));
            key("shift " + dir, () -> nudge(d, true));
        }
        key("pressed SPACE", () -> spaceDown = true);
        key("released SPACE", () -> {
            spaceDown = false;
            if (!panning) {
                setCursor(Cursor.getDefaultCursor());
            }
        });
        setFocusTraversalKeysEnabled(false); // let Tab reach us
    }

    private void key(String stroke, Runnable r) {
        KeyStroke ks = KeyStroke.getKeyStroke(stroke);
        getInputMap(WHEN_FOCUSED).put(ks, stroke);
        getActionMap().put(stroke, new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    /** Arrow keys move the selected stacks (Shift = one grid step). */
    private void nudge(String dir, boolean big) {
        if (selected.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (nudgeSnapshot == null || now - nudgeTime > 800) {
            nudgeSnapshot = snapshot();
        }
        nudgeTime = now;
        int step = big ? gridSize : 1;
        int dx = "LEFT".equals(dir) ? -step : "RIGHT".equals(dir) ? step : 0;
        int dy = "UP".equals(dir) ? -step : "DOWN".equals(dir) ? step : 0;
        Set<Block> rs = new LinkedHashSet<>();
        for (Block b : selected) {
            rs.add(b.root());
        }
        for (Block r : rs) {
            r.x += dx;
            r.y += dy;
            r.layout();
        }
        String before = nudgeSnapshot;
        commitQuiet(before);
    }

    /** Tab / Shift+Tab: next / previous block in reading order. */
    private void cycleSelection(int dir) {
        List<Block> order = readingOrder();
        if (order.isEmpty()) {
            return;
        }
        Block cur = primary();
        int i = cur == null ? (dir > 0 ? -1 : 0) : order.indexOf(cur);
        Block next = order.get(((i + dir) % order.size() + order.size()) % order.size());
        select(next, true);
    }

    private List<Block> readingOrder() {
        List<Block> rs = new ArrayList<>(roots);
        rs.sort((a, b) -> a.y != b.y ? Integer.compare(a.y, b.y) : Integer.compare(a.x, b.x));
        List<Block> out = new ArrayList<>();
        for (Block r : rs) {
            r.collectVisible(out);
        }
        return out;
    }

    /** Alt+arrows: walk the program structure. */
    private void navigate(int key) {
        Block b = primary();
        if (b == null) {
            cycleSelection(1);
            return;
        }
        Block t = null;
        switch (key) {
            case KeyEvent.VK_DOWN:
                t = b.next;
                break;
            case KeyEvent.VK_UP:
                if (b.parent != null && b.parent.next == b) {
                    t = b.parent;
                }
                break;
            case KeyEvent.VK_RIGHT:
                if (!b.collapsed) {
                    for (String s : b.statementNames()) {
                        if (b.stmts.get(s) != null) {
                            t = b.stmts.get(s);
                            break;
                        }
                    }
                    if (t == null && !b.inputs.isEmpty()) {
                        t = b.inputs.values().iterator().next();
                    }
                }
                break;
            default:
                t = Workspace.enclosingAny(b);
        }
        if (t != null) {
            select(t, true);
        }
    }

    private Block primary() {
        Block last = null;
        for (Block b : selected) {
            last = b;
        }
        return last != null && onCanvas(last) ? last : null;
    }

    public void editSelected() {
        Block b = primary();
        if (b != null) {
            if (b.collapsed) {
                setCollapsed(b, false);
            } else {
                editParams(b);
            }
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  MOUSE
    // ═════════════════════════════════════════════════════════════════════════

    private void onPress(MouseEvent e) {
        requestFocusInWindow();
        Point2D.Double cp = toCanvas(e.getX(), e.getY());

        int ov = overlayAt(e.getX(), e.getY());
        if (ov >= 0 && SwingUtilities.isLeftMouseButton(e)) {
            overlayClick(ov, e);
            return;
        }
        if (SwingUtilities.isLeftMouseButton(e) && minimapRect() != null && minimapRect().contains(e.getPoint())) {
            minimapDrag = true;
            minimapJump(e.getPoint());
            return;
        }
        Block hit = hitTest(cp.x, cp.y);
        if (hit != null && justRestored.remove(hit.root())) {
            repaint(); // touched: it's an ordinary stack again
        }
        Workspace.Note note = hit == null ? noteAt(cp.x, cp.y) : null;

        if (e.isPopupTrigger()) {
            showContextMenu(e, hit, note);
            return;
        }
        if (SwingUtilities.isMiddleMouseButton(e) || spaceDown
                || (SwingUtilities.isLeftMouseButton(e) && e.isAltDown())) {
            panning = true;
            lastPanX = e.getX();
            lastPanY = e.getY();
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            return;
        }
        if (!SwingUtilities.isLeftMouseButton(e)) {
            return;
        }
        if (note != null) {
            selected.clear();
            selectedNote = note;
            fireSelection();
            if (e.getClickCount() == 2) {
                editNote(note);
                return;
            }
            dragSnapshot = snapshot();
            dragNote = note;
            resizeNote = cp.x > note.x + note.w - 14 && cp.y > note.y + note.h - 14;
            noteOffX = (int) cp.x - (resizeNote ? note.w : note.x);
            noteOffY = (int) cp.y - (resizeNote ? note.h : note.y);
            repaint();
            return;
        }
        selectedNote = null;
        if (hit != null && e.getClickCount() == 2) {
            Block.Part p = hit.partAt(cp.x, cp.y);
            if (p == null || p.kind == Block.Part.TEXT) {
                if (hit.collapsed) {
                    setCollapsed(hit, false);
                } else {
                    editParams(hit);
                }
                return;
            }
        }
        if (hit != null) {
            if (e.isControlDown() || e.isMetaDown()) {
                if (!selected.remove(hit)) {
                    selected.add(hit);
                }
                fireSelection();
                repaint();
                return;
            }
            pressGroup = selected.contains(hit) && selected.size() > 1;
            if (!pressGroup) {
                selected.clear();
                selected.add(hit);
                fireSelection();
            }
            pressBlock = hit;
            pressPart = hit.partAt(cp.x, cp.y);
            if (pressPart != null && pressPart.kind == Block.Part.SOCKET
                    && hit.inputs.containsKey(pressPart.param.name)) {
                pressPart = null;
            }
            pressScreen = e.getPoint();
            pressShift = e.isShiftDown();
            dragStarted = false;
        } else {
            if (!e.isControlDown()) {
                selected.clear();
                fireSelection();
            }
            selecting = true;
            selX = e.getX();
            selY = e.getY();
            selW = selH = 0;
        }
        repaint();
    }

    private void onDrag(MouseEvent e) {
        if (minimapDrag) {
            minimapJump(e.getPoint());
            return;
        }
        if (panning) {
            translateX += e.getX() - lastPanX;
            translateY += e.getY() - lastPanY;
            lastPanX = e.getX();
            lastPanY = e.getY();
            fireView();
            repaint();
            return;
        }
        if (dragNote != null) {
            Point2D.Double cp = toCanvas(e.getX(), e.getY());
            if (resizeNote) {
                dragNote.w = Math.max(120, (int) cp.x - noteOffX);
                dragNote.h = Math.max(60, (int) cp.y - noteOffY);
            } else {
                dragNote.x = (int) cp.x - noteOffX;
                dragNote.y = (int) cp.y - noteOffY;
            }
            repaint();
            return;
        }
        if (pressBlock != null && !dragStarted) {
            if (pressScreen.distance(e.getPoint()) < DRAG_THRESHOLD) {
                return;
            }
            startDrag(toCanvas(pressScreen.x, pressScreen.y));
        }
        if (dragStarted) {
            setOverTrash(e.getX() < 0 || overlayAt(e.getX(), e.getY()) == OV_TRASH);
            moveDrag(toCanvas(e.getX(), e.getY()));
            if (!autoScroll.isRunning()) {
                autoScroll.start();
            }
            return;
        }
        if (selecting) {
            selW = e.getX() - selX;
            selH = e.getY() - selY;
            updateRubberBandSelection();
            repaint();
        }
    }

    private void onRelease(MouseEvent e) {
        autoScroll.stop();
        if (minimapDrag) {
            minimapDrag = false;
            return;
        }
        if (e.isPopupTrigger()) {
            Point2D.Double cp = toCanvas(e.getX(), e.getY());
            Block hit = hitTest(cp.x, cp.y);
            showContextMenu(e, hit, hit == null ? noteAt(cp.x, cp.y) : null);
            return;
        }
        if (panning) {
            panning = false;
            setCursor(Cursor.getDefaultCursor());
            return;
        }
        if (dragNote != null) {
            dragNote = null;
            commit(dragSnapshot);
            return;
        }
        if (dragStarted) {
            finishDrag(e.getX(), e.getY());
        } else if (pressBlock != null && pressPart != null && e.getClickCount() == 1
                && SwingUtilities.isLeftMouseButton(e)) {
            partClicked(pressBlock, pressPart);
        }
        pressBlock = null;
        pressPart = null;
        dragStarted = false;
        if (selecting) {
            selecting = false;
            updateRubberBandSelection();
            repaint();
        }
    }

    private void onMove(MouseEvent e) {
        int ov = overlayAt(e.getX(), e.getY());
        if (ov != hoverOverlay) {
            hoverOverlay = ov;
            repaint();
        }
        if (ov >= 0) {
            setHover(null, null);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            return;
        }
        Point2D.Double cp = toCanvas(e.getX(), e.getY());
        Block hit = hitTest(cp.x, cp.y);
        Block.Part p = hit == null ? null : hit.partAt(cp.x, cp.y);
        if (p != null && p.kind == Block.Part.SOCKET && hit.inputs.containsKey(p.param.name)) {
            p = null;
        }
        setHover(hit, p);
        if (spaceDown) {
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            return;
        }
        Workspace.Note n = hit == null ? noteAt(cp.x, cp.y) : null;
        int cur = Cursor.DEFAULT_CURSOR;
        if (p != null) {
            cur = p.kind == Block.Part.ICON || Block.isDropdownLike(p.param) || "checkbox".equals(p.param.type)
                    || "colour".equals(p.param.type)
                    || "pin".equals(p.param.type) ? Cursor.HAND_CURSOR : Cursor.TEXT_CURSOR;
        } else if (hit != null) {
            cur = Cursor.HAND_CURSOR;
        } else if (n != null) {
            cur = cp.x > n.x + n.w - 14 && cp.y > n.y + n.h - 14 ? Cursor.SE_RESIZE_CURSOR : Cursor.MOVE_CURSOR;
        }
        setCursor(Cursor.getPredefinedCursor(cur));
    }

    private void setHover(Block b, Block.Part p) {
        if (b != hoverBlock || p != hoverPart) {
            hoverBlock = b;
            hoverPart = p;
            repaint();
        }
    }

    private void onWheel(MouseWheelEvent e) {
        double rot = e.getPreciseWheelRotation();
        if (rot == 0) {
            return;
        }
        if (e.isShiftDown()) {            // Shift+wheel: scroll sideways
            translateX -= rot * 40;
            fireView();
            repaint();
        } else if (e.isControlDown()) {   // Ctrl+wheel: scroll vertically
            translateY -= rot * 40;
            fireView();
            repaint();
        } else {
            zoomAt(e.getX(), e.getY(), Math.pow(1.12, -rot));
        }
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int ov = overlayAt(e.getX(), e.getY());
        if (ov == OV_TRASH) {
            return ws.trash.isEmpty() ? Msg.t("trash.empty", "Trash is empty — drag blocks here to delete")
                    : Msg.f("trash.tip", "Trash: {0} deleted stacks — click to restore", ws.trash.size());
        }
        if (ov == OV_FIT) return Msg.t("view.fit", "Zoom to fit");
        if (ov == OV_IN) return Msg.t("view.zoomIn", "Zoom in");
        if (ov == OV_OUT) return Msg.t("view.zoomOut", "Zoom out");
        Point2D.Double cp = toCanvas(e.getX(), e.getY());
        Block hit = hitTest(cp.x, cp.y);
        if (hit == null) {
            return null;
        }
        Block.Part p = hit.partAt(cp.x, cp.y);
        if (p != null && p.kind == Block.Part.ICON) {
            switch (p.text) {
                case "warning":
                    return "<html>" + String.join("<br>", esc(hit.warnings)) + "</html>";
                case "comment":
                    return "<html>" + esc(hit.comment).replace("\n", "<br>") + "</html>";
                default:
                    return Msg.t("tip.gear", "Add or remove branches");
            }
        }
        if (!hit.warnings.isEmpty()) {
            return "<html><b>" + Msg.t("warn.title", "Warning") + ":</b> " + String.join("<br>", esc(hit.warnings)) + "</html>";
        }
        return hit.definition.tooltip;
    }

    private static List<String> esc(List<String> l) {
        List<String> o = new ArrayList<>();
        for (String s : l) {
            o.add(esc(s));
        }
        return o;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  OVERLAY BUTTONS (zoom + trash, bottom-right)
    // ═════════════════════════════════════════════════════════════════════════

    private Rectangle overlayRect(int id) {
        int w = getWidth(), h = getHeight();
        switch (id) {
            case OV_TRASH: return new Rectangle(w - 66, h - 72, 46, 52);
            case OV_FIT:   return new Rectangle(w - 59, h - 114, 32, 32);
            case OV_IN:    return new Rectangle(w - 59, h - 192, 32, 32);
            default:       return new Rectangle(w - 59, h - 154, 32, 32);
        }
    }

    private int overlayAt(int sx, int sy) {
        for (int id = 0; id < 4; id++) {
            if (overlayRect(id).contains(sx, sy)) {
                return id;
            }
        }
        return -1;
    }

    private void overlayClick(int id, MouseEvent e) {
        switch (id) {
            case OV_TRASH: showTrash(); break;
            case OV_FIT:   zoomToFit(); break;
            case OV_IN:    zoomIn(); break;
            default:       zoomOut();
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  DRAGGING & SNAPPING
    // ═════════════════════════════════════════════════════════════════════════

    private void startDrag(Point2D.Double cp) {
        commitInline();
        ToolTipManager.sharedInstance().setEnabled(false);
        dragStarted = true;
        dragSnapshot = snapshot();
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));

        if (pressGroup) {
            groupRoots.clear();
            groupOffsets.clear();
            for (Block s : selected) {
                Block r = s.root();
                if (!groupRoots.contains(r)) {
                    groupRoots.add(r);
                    groupOffsets.add(new Point2D.Double(cp.x - r.x, cp.y - r.y));
                }
            }
            return;
        }
        Block b = pressBlock;
        Block oldRoot = b.root();
        if (pressShift && b.next != null) {
            healOut(b);
        } else if (b.parent != null) {
            b.detach();
            roots.add(b);
        }
        roots.remove(b);
        roots.add(b);
        if (oldRoot != b && roots.contains(oldRoot)) {
            oldRoot.layout();
        }
        dragging = b;
        dragOffX = cp.x - b.x;
        dragOffY = cp.y - b.y;
        b.layout();
    }

    private void moveDrag(Point2D.Double cp) {
        if (pressGroup && !fromToolbox) {
            for (int i = 0; i < groupRoots.size(); i++) {
                Block r = groupRoots.get(i);
                r.x = (int) Math.round(cp.x - groupOffsets.get(i).x);
                r.y = (int) Math.round(cp.y - groupOffsets.get(i).y);
                r.layout();
            }
            repaint();
            return;
        }
        if (dragging == null) {
            return;
        }
        dragging.x = (int) Math.round(cp.x - dragOffX);
        dragging.y = (int) Math.round(cp.y - dragOffY);
        dragging.layout();
        candidate = overTrash ? null : findConnection(dragging);
        repaint();
    }

    private void autoScrollTick() {
        if (!dragStarted || (dragging == null && groupRoots.isEmpty())) {
            autoScroll.stop();
            return;
        }
        int dx = 0, dy = 0;
        Point m = lastMouse;
        if (m.x >= 0 && m.x < EDGE) dx = 12;
        if (m.x > getWidth() - EDGE && m.x <= getWidth()) dx = -12;
        if (m.y >= 0 && m.y < EDGE) dy = 12;
        if (m.y > getHeight() - EDGE && m.y <= getHeight()) dy = -12;
        if (dx != 0 || dy != 0) {
            translateX += dx;
            translateY += dy;
            fireView();
            moveDrag(toCanvas(m.x, m.y));
        }
    }

    private void finishDrag(int sx, int sy) {
        setCursor(Cursor.getDefaultCursor());
        ToolTipManager.sharedInstance().setEnabled(true);
        autoScroll.stop();
        boolean trash = overTrash;
        setOverTrash(false);

        if (pressGroup && !fromToolbox) {
            if (trash) {
                for (Block r : groupRoots) {
                    ws.toTrash(r, board.name);
                    roots.remove(r);
                }
                selected.clear();
                fireSelection();
            } else if (snapToGrid) {
                for (Block r : groupRoots) {
                    snapRootToGrid(r);
                }
            }
            groupRoots.clear();
            commit(dragSnapshot);
            return;
        }
        Block d = dragging;
        Connection c = candidate;
        dragging = null;
        candidate = null;
        if (d == null) {
            return;
        }
        boolean outside = !new Rectangle(0, 0, getWidth(), getHeight()).contains(sx, sy);
        if (trash || (fromToolbox && outside)) {
            roots.remove(d);
            selected.remove(d);
            fireSelection();
            boolean wasToolbox = fromToolbox;
            fromToolbox = false;
            if (wasToolbox) {
                dragSnapshot = null;
                notifyChange();
            } else {
                ws.toTrash(d, board.name);
                commit(dragSnapshot);
            }
            return;
        }
        fromToolbox = false;
        if (c != null) {
            connect(d, c);
        } else {
            if (snapToGrid) {
                snapRootToGrid(d);
            }
            bump(d);
        }
        commit(dragSnapshot);
    }

    private void cancelDrag() {
        autoScroll.stop();
        if (dragSnapshot != null) {
            restore(dragSnapshot);
        }
        dragging = null;
        dragNote = null;
        candidate = null;
        dragStarted = false;
        pressBlock = null;
        fromToolbox = false;
        groupRoots.clear();
        setOverTrash(false);
        ToolTipManager.sharedInstance().setEnabled(true);
        setCursor(Cursor.getDefaultCursor());
        repaint();
    }

    private void setOverTrash(boolean v) {
        if (v != overTrash) {
            overTrash = v;
            if (trashListener != null) {
                trashListener.accept(v);
            }
            repaint();
        }
    }

    private void snapRootToGrid(Block r) {
        r.x = (int) (Math.round(r.x / (double) gridSize) * gridSize);
        r.y = (int) (Math.round(r.y / (double) gridSize) * gridSize);
        r.layout();
    }

    /**
     * A dropped stack that sits right on a connection it didn't take would
     * look connected — nudge it away (Blockly "bump").
     */
    private void bump(Block d) {
        for (int guard = 0; guard < 6; guard++) {
            boolean close = false;
            for (Block h : visibleBlocks()) {
                if (d.containsInSubtree(h)) {
                    continue;
                }
                if (Point2D.distance(d.x, d.y, h.x, h.y + h.totalHeight()) < 10
                        || Point2D.distance(d.x, d.y, h.x, h.y) < 10) {
                    close = true;
                }
            }
            if (!close) {
                return;
            }
            d.x += 24;
            d.y += 24;
            d.layout();
        }
    }

    private List<Block> visibleBlocks() {
        List<Block> l = new ArrayList<>();
        for (Block r : roots) {
            r.collectVisible(l);
        }
        return l;
    }

    private Connection findConnection(Block d) {
        List<Block> all = visibleBlocks();
        Connection best = null;
        double bestDist = SNAP_DIST;

        if (d.isExpression()) {
            for (Block h : all) {
                if (d.containsInSubtree(h) || h.collapsed) {
                    continue;
                }
                for (Block.Part p : h.parts) {
                    if (p.kind != Block.Part.SOCKET
                            || !BlockDefinition.compatible(p.param.check, d.definition.output)) {
                        continue;
                    }
                    double px = h.x + p.dx + BlockShapes.TW, py = h.y + p.dy;
                    double dist = Point2D.distance(d.x, d.y, px, py);
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = new Connection(Connection.INPUT, h, p.param.name, px, py);
                    }
                }
            }
            return best;
        }

        Block last = d.lastInStack();
        if (d.hasPrev()) {
            for (Block h : all) {
                if (d.containsInSubtree(h) || h.isExpression()) {
                    continue;
                }
                if (h.hasNext() && (h.next == null || last.hasNext())) {
                    double px = h.x, py = h.y + h.totalHeight();
                    double dist = Point2D.distance(d.x, d.y, px, py);
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = new Connection(Connection.NEXT, h, null, px, py);
                    }
                }
                if (h.isContainer() && !h.collapsed) {
                    for (Block.RowLayout r : h.rowLayouts) {
                        if (r.statement == null) {
                            continue;
                        }
                        if (h.stmts.get(r.statement) != null && !last.hasNext()) {
                            continue;
                        }
                        double px = h.x + Block.C_ARM, py = h.y + r.slotY;
                        double dist = Point2D.distance(d.x, d.y, px, py);
                        if (dist < bestDist) {
                            bestDist = dist;
                            best = new Connection(Connection.STMT, h, r.statement, px, py);
                        }
                    }
                }
            }
        }
        if (last.hasNext()) {
            double lx = last.x, ly = last.y + last.totalHeight();
            for (Block r : roots) {
                if (r == d || !r.hasPrev()) {
                    continue;
                }
                double dist = Point2D.distance(lx, ly, r.x, r.y);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = new Connection(Connection.ABOVE, r, null, r.x, r.y - d.stackHeight());
                }
            }
        }
        return best;
    }

    private void connect(Block d, Connection c) {
        Block last = d.lastInStack();
        Block h = c.host;
        switch (c.kind) {
            case Connection.NEXT: {
                Block old = h.next;
                roots.remove(d);
                h.setNext(d);
                if (old != null) {
                    last.setNext(old);
                }
                break;
            }
            case Connection.STMT: {
                Block old = h.stmts.get(c.name);
                roots.remove(d);
                h.putStmt(c.name, d);
                if (old != null) {
                    last.setNext(old);
                }
                break;
            }
            case Connection.ABOVE: {
                d.x = h.x;
                d.y = (int) c.py;
                roots.remove(h);
                last.setNext(h);
                break;
            }
            case Connection.INPUT: {
                Block old = h.inputs.get(c.name);
                roots.remove(d);
                if (old != null) {
                    old.detach();
                    old.x = (int) c.px + 24;
                    old.y = (int) c.py + h.height + 12;
                    roots.add(old);
                    old.layout();
                }
                h.plug(c.name, d);
                break;
            }
            default:
                break;
        }
        d.root().layout();
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  FIELD CLICKS & INLINE EDITING
    // ═════════════════════════════════════════════════════════════════════════

    private Rectangle screenRect(Block b, Block.Part p) {
        double ox = p.kind == Block.Part.SOCKET ? BlockShapes.TW : 0;
        int x = (int) Math.round((b.x + p.dx + ox) * scale + translateX);
        int y = (int) Math.round((b.y + p.dy) * scale + translateY);
        return new Rectangle(x, y, (int) Math.round((p.w - ox) * scale), (int) Math.round(p.h * scale));
    }

    private void partClicked(Block b, Block.Part part) {
        if (part.kind == Block.Part.SOCKET && Block.hasVarArrow(part.param) && !b.inputs.containsKey(part.param.name)
                && pressScreen != null) {
            Rectangle r = screenRect(b, part);
            if (pressScreen.x >= r.x + r.width - (Block.ARROW_W + 4) * scale) {
                showExpressionVarMenu(b, part.param, r);
                return;
            }
        }
        if (part.kind == Block.Part.ICON) {
            Rectangle r = screenRect(b, part);
            switch (part.text) {
                case "gear":
                    showMutatorMenu(b, r.x, r.y + r.height + 2);
                    break;
                case "comment":
                    String snap = snapshot();
                    b.commentOpen = !b.commentOpen;
                    commit(snap);
                    break;
                default: {
                    JPopupMenu m = new JPopupMenu();
                    for (String w : b.warnings) {
                        JMenuItem mi = new JMenuItem(w, SymbolIcon.WARNING);
                        mi.setForeground(Theme.YELLOW);
                        m.add(mi);
                    }
                    if ((!b.undeclared.isEmpty() || !b.needsInit.isEmpty()) && !b.isEffectivelyDisabled()) { // fix it from here
                        m.addSeparator();
                        addNameFixes(m, b);
                    }
                    m.show(this, r.x, r.y + r.height + 2);
                }
            }
            return;
        }
        startInlineEdit(b, part);
    }

    private void startInlineEdit(final Block b, Block.Part part) {
        commitInline();
        final BlockDefinition.Param param = part.param;
        Rectangle r = screenRect(b, part);
        String cur = b.paramValues.get(param.name);

        switch (param.type) {
            case "checkbox":
                setParam(b, param, "true".equals(cur) ? "false" : "true");
                return;
            case "colour": {
                Color c = JColorChooser.showDialog(this, Msg.t("colour.pick", "Pick a colour"),
                        BlockRenderer.parseColour(cur));
                if (c != null) {
                    setParam(b, param, String.format("0x%06X", c.getRGB() & 0xFFFFFF));
                }
                return;
            }
            case "dropdown": {
                JPopupMenu menu = new JPopupMenu();
                for (final String opt : param.options) {
                    final String val = BlockDefinition.optionValue(opt);
                    menu.add(checked(opt, val.equals(cur), () -> setParam(b, param, val)));
                }
                menu.show(this, r.x, r.y + r.height + 2);
                return;
            }
            case "variable":
                showVariableMenu(b, param, r);
                return;
            case "function": {
                JPopupMenu menu = new JPopupMenu();
                List<String> fs = ws.functionNames();
                for (final String f : fs) {
                    menu.add(checked(f, f.equals(cur), () -> setParam(b, param, f)));
                }
                if (fs.isEmpty()) {
                    JMenuItem none = new JMenuItem(Msg.t("fn.none", "No functions yet — add one from Functions"));
                    none.setEnabled(false);
                    menu.add(none);
                }
                menu.show(this, r.x, r.y + r.height + 2);
                return;
            }
            case "pin": {
                List<String> pins = board.pins(param.pinKind);
                if (!pins.isEmpty()) {
                    JPopupMenu menu = new JPopupMenu();
                    JPanel grid = new JPanel(new GridLayout(0, Math.min(6, Math.max(1, (pins.size() + 9) / 10)), 2, 2));
                    grid.setBackground(Theme.CRUST);
                    grid.setBorder(new EmptyBorder(4, 4, 4, 4));
                    for (final String pin : pins) {
                        JButton pb = Theme.button(pin, pin.equals(cur) ? b.getColor() : null, null);
                        pb.setBorder(new EmptyBorder(4, 8, 4, 8));
                        pb.addActionListener(a -> {
                            menu.setVisible(false);
                            setParam(b, param, pin);
                        });
                        grid.add(pb);
                    }
                    JLabel title = new JLabel("  " + board.name + " — " + param.pinKind + " pins");
                    title.setForeground(Theme.OVERLAY);
                    title.setBorder(new EmptyBorder(4, 4, 2, 4));
                    menu.add(title);
                    menu.add(grid);
                    menu.addSeparator();
                    menu.add(menuItem(Msg.t("pin.custom", "Custom…"), () -> openTextEditor(b, param, r)));
                    menu.show(this, r.x, r.y + r.height + 2);
                    return;
                }
                break;
            }
            default:
                break;
        }
        openTextEditor(b, param, r);
    }

    private void openTextEditor(Block b, BlockDefinition.Param param, Rectangle r) {
        inlineBlock = b;
        inlineParam = param;
        final JTextField tf = new JTextField(b.paramValues.get(param.name));
        inlineField = tf;
        tf.setFont(Block.FIELD_FONT.deriveFont((float) Math.max(11, 12 * scale)));
        tf.setBackground(Color.WHITE);
        tf.setForeground(Theme.CRUST);
        tf.setCaretColor(Theme.CRUST);
        tf.setSelectionColor(Theme.SEL_BG);
        tf.setSelectedTextColor(Theme.SEL_FG);
        tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.YELLOW, 2), new EmptyBorder(0, 4, 0, 4)));
        tf.setBounds(r.x - 2, r.y - 2, Math.max(r.width + 40, 90), Math.max(r.height + 4, 24));
        tf.setToolTipText(hintFor(param));
        NameCompleter completer = null;
        if (Workspace.isExpressionField(param, b) || "variable".equals(param.type)) {
            final Block at = b; // suggest the variables usable here while typing
            completer = NameCompleter.attach(tf, () -> ws.namesAt(at));
        }
        add(tf);
        tf.addActionListener(a -> commitInline());
        tf.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        tf.getActionMap().put("cancel", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                closeInline();
            }
        });
        tf.addFocusListener(new FocusAdapter() {
            public void focusLost(FocusEvent e) {
                if (inlineField == tf && !commitInline()) {
                    closeInline();
                }
            }
        });
        repaint();
        tf.requestFocusInWindow();
        tf.selectAll();
        if (completer != null && Workspace.isExpressionField(param, b)) {
            // "x > 0" with x undeclared: select the x, and show what can go there
            String v = tf.getText();
            for (String id : NameCheck.identifiers(v)) {
                if (b.undeclared.contains(id)) {
                    int at = wordIndex(v, id);
                    if (at >= 0) {
                        tf.select(at, at + id.length());
                    }
                    break;
                }
            }
            if (!ws.namesAt(b).isEmpty()) {
                completer.showAll();
            }
        }
    }

    /** Where {@code id} first occurs as a whole word in {@code s}, or -1. */
    static int wordIndex(String s, String id) {
        for (int i = s.indexOf(id); i >= 0; i = s.indexOf(id, i + 1)) {
            boolean startOk = i == 0 || !(Character.isLetterOrDigit(s.charAt(i - 1)) || s.charAt(i - 1) == '_' || s.charAt(i - 1) == '.');
            int e = i + id.length();
            boolean endOk = e >= s.length() || !(Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '_');
            if (startOk && endOk) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The ▾ on a typed-in expression: pick a variable. It replaces the first
     * undeclared name ("x > 0" → "myVar > 0"), or the whole value when that's
     * just a name or a number.
     */
    private void showExpressionVarMenu(final Block b, final BlockDefinition.Param p, final Rectangle r) {
        commitInline();
        JPopupMenu m = new JPopupMenu();
        final String cur = b.paramValues.get(p.name) == null ? "" : b.paramValues.get(p.name);
        List<String> globals = ws.variableNames();
        boolean sep = false;
        for (final String[] v : ws.namesAt(b)) {
            boolean local = !globals.contains(v[0]);
            if (local && !sep && m.getComponentCount() > 0) {
                m.addSeparator();
                sep = true;
            }
            String extra = local ? (v[1].isEmpty() ? "" : v[1] + ", ") + Msg.t("var.local", "parameter / loop") : v[1];
            m.add(menuItem(v[0] + (extra.isEmpty() ? "" : "   (" + extra + ")"), () -> setParam(b, p, putName(b, cur, v[0]))));
        }
        if (m.getComponentCount() == 0) {
            JMenuItem none = new JMenuItem(Msg.t("var.none", "No variables yet"));
            none.setEnabled(false);
            m.add(none);
        }
        m.addSeparator();
        m.add(menuItem(Msg.t("var.editText", "Edit text…"), () -> openTextEditor(b, p, r)));
        m.add(menuItem(Msg.t("var.create", "Create variable…"), () -> {
            String n = createVariableDialog();
            if (n != null) {
                setParam(b, p, putName(b, b.paramValues.get(p.name) == null ? "" : b.paramValues.get(p.name), n));
            }
        }));
        m.show(this, r.x, r.y + r.height + 2);
    }

    /** The value with {@code name} put in: in place of the first undeclared name, else instead of the value. */
    static String putName(Block b, String cur, String name) {
        for (String id : NameCheck.identifiers(cur)) {
            if (b.undeclared.contains(id)) {
                return NameCheck.replaceName(cur, id, name);
            }
        }
        return name; // a lone name or number, or a longer expression: the variable replaces it (Edit text… to combine)
    }

    private static String hintFor(BlockDefinition.Param p) {
        switch (p.type) {
            case "number": return Msg.t("hint.number", "Number — Enter to apply, Esc to cancel");
            case "pin":    return Msg.t("hint.pin", "Pin: 13, A0, LED_BUILTIN — Enter to apply, Esc to cancel");
            case "text":   return Msg.t("hint.text", "Name (letters, digits, _) — Enter to apply, Esc to cancel");
            case "string": return Msg.t("hint.string", "Text — quotes are added for you");
            default:       return Msg.t("hint.expr", "Value or expression — or plug a block in here");
        }
    }

    private boolean commitInline() {
        if (inlineField == null) {
            return true;
        }
        String v = "string".equals(inlineParam.type) || "free".equals(inlineParam.type)
                ? inlineField.getText() : inlineField.getText().trim();
        String err = ParamEditorDialog.validate(inlineParam, v);
        if (err != null) {
            inlineField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.RED, 2), new EmptyBorder(0, 4, 0, 4)));
            inlineField.setToolTipText(err);
            Toolkit.getDefaultToolkit().beep();
            return false;
        }
        Block b = inlineBlock;
        BlockDefinition.Param p = inlineParam;
        closeInline();
        setParam(b, p, v);
        return true;
    }

    private void closeInline() {
        if (inlineField != null) {
            JTextField tf = inlineField;
            inlineField = null;
            inlineBlock = null;
            inlineParam = null;
            remove(tf);
            repaint();
            requestFocusInWindow();
        }
    }

    private void setParam(Block b, BlockDefinition.Param p, String v) {
        if (v.equals(b.paramValues.get(p.name))) {
            return;
        }
        String snap = snapshot();
        b.paramValues.put(p.name, v);
        b.root().layout();
        commit(snap);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  VARIABLES
    // ═════════════════════════════════════════════════════════════════════════

    private void showVariableMenu(final Block b, final BlockDefinition.Param p, final Rectangle r) {
        JPopupMenu m = new JPopupMenu();
        final String cur = b.paramValues.get(p.name);
        List<String> globals = ws.variableNames();
        boolean sep = false;
        for (final String[] v : ws.namesAt(b)) {
            boolean local = !globals.contains(v[0]);
            if (local && !sep) {
                m.addSeparator();
                sep = true;
            }
            String type = v[1].isEmpty() ? "" : v[1];
            String extra = local ? (type.isEmpty() ? "" : type + ", ") + Msg.t("var.local", "parameter / loop") : type;
            m.add(checked(v[0] + (extra.isEmpty() ? "" : "   (" + extra + ")"), v[0].equals(cur), () -> setParam(b, p, v[0])));
        }
        if (m.getComponentCount() > 0) {
            m.addSeparator();
        }
        m.add(menuItem(Msg.t("var.typeName", "Type a name…"), () -> openTextEditor(b, p, r)));
        m.add(menuItem(Msg.t("var.create", "Create variable…"), () -> {
            String n = createVariableDialog();
            if (n != null) {
                setParam(b, p, n);
            }
        }));
        if (cur != null && !cur.isEmpty() && ws.variableNames().contains(cur)) {
            m.add(menuItem(Msg.f("var.rename", "Rename '{0}'…", cur), () -> renameVariableDialog(cur)));
            if (ws.variables.containsKey(cur)) {
                m.add(menuItem(Msg.f("var.delete", "Delete '{0}'…", cur), () -> deleteVariable(cur)));
            }
        }
        m.show(this, r.x, r.y + r.height + 2);
    }

    /** Types a placeholder in a maths / logic block should become. */
    private static final java.util.Set<String> NUMBER_TYPES = new java.util.HashSet<>(java.util.Arrays.asList(
            "int", "long", "unsigned long", "unsigned int", "float", "double", "byte", "short", "word", "bool",
            "boolean", "char", "uint8_t", "uint16_t", "uint32_t", "int8_t", "int16_t", "int32_t", "size_t"));

    /**
     * A new block from the toolbox: its x / y placeholders become the sketch's
     * variables ("x > 0" → "myVar > 0"), so it isn't flagged at once. Text and
     * Serial blocks take any variable; the rest take number-like ones.
     */
    void usePlaceholderVariables(Block b) {
        List<String> candidates = new ArrayList<>();
        boolean anyType = "Text".equals(b.definition.category) || "Serial".equals(b.definition.category);
        for (String v : ws.variableNames()) {
            String t = ws.typeOf(v);
            if (anyType || t == null || NUMBER_TYPES.contains(t)) {
                candidates.add(v);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        java.util.Set<String> known = new java.util.HashSet<>(ws.variableNames());
        known.addAll(ws.functionNames());
        Map<String, String> placed = new java.util.LinkedHashMap<>();
        for (BlockDefinition.Param p : b.params()) {
            String v = b.paramValues.get(p.name);
            if (!"expression".equals(p.type) || v == null || !v.equals(p.defaultVal)) {
                continue; // only the block's own placeholder text
            }
            String out = v;
            for (String id : NameCheck.identifiers(v)) {
                if (known.contains(id)) {
                    continue;
                }
                if (!placed.containsKey(id)) { // x → 1st variable, y → 2nd (or the 1st again)
                    placed.put(id, candidates.get(Math.min(placed.size(), candidates.size() - 1)));
                }
                out = NameCheck.replaceName(out, id, placed.get(id));
            }
            b.paramValues.put(p.name, out);
        }
    }

    /** Quick fixes for names nobody declared: use a variable that exists, or declare it. */
    private void addNameFixes(JPopupMenu m, final Block hit) {
        for (final BlockDefinition p : new java.util.LinkedHashSet<>(hit.needsInit.values())) {
            m.add(menuItem(Msg.f("fix.addInit", "Add '{0}' to setup()", NameCheck.shortLabel(p)), null, null, () -> addInitBlock(p)));
        }
        List<String> usable = new ArrayList<>();
        for (String[] v : ws.namesAt(hit)) {
            usable.add(v[0]);
        }
        for (final String name : new ArrayList<>(hit.undeclared)) {
            if (name.isEmpty() || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                continue;
            }
            // every variable usable here, the most similar first
            List<String> offer = new ArrayList<>();
            String near = NameCheck.closest(name, usable);
            if (near != null) {
                offer.add(near);
            }
            for (String u : usable) {
                if (!offer.contains(u) && offer.size() < 8) {
                    offer.add(u);
                }
            }
            for (final String u : offer) {
                m.add(menuItem(Msg.f("fix.use", "Use '{0}' instead of '{1}'", u, name), null, null,
                        () -> useNameInstead(hit, name, u)));
            }
            m.add(menuItem(Msg.f("fix.declare", "Declare '{0}' (int)", name), null, null, () -> declareVariable(name)));
        }
    }

    /** Put an init block (LCD, NeoPixel, DHT, web server) first in setup(), or on its own if there's no setup(). */
    void addInitBlock(BlockDefinition def) {
        String snap = snapshot();
        Block nb = new Block(def, 0, 0);
        Block setup = null;
        for (Block r : roots) {
            if ("setup".equals(r.definition.type)) {
                setup = r;
            }
        }
        if (setup != null && !setup.statementNames().isEmpty()) {
            String slot = setup.statementNames().get(0);
            Block first = setup.stmts.get(slot);
            setup.putStmt(slot, nb);
            if (first != null) {
                nb.setNext(first);
            }
            setup.root().layout();
        } else {
            nb.x = 40;
            nb.y = 40;
            nb.layout();
            roots.add(nb);
        }
        selected.clear();
        selected.add(nb);
        commit(snap);
        fireSelection();
        repaint();
    }

    /** Add "int name = 0" as a global, above the other blocks, without touching anything else. */
    void declareVariable(String name) {
        BlockDefinition def = definitions == null ? null : definitions.get("var_int");
        if (def == null) {
            ws.variables.put(name, "int"); // (no declaration block: declare it as a workspace variable)
            commit(snapshot());
            return;
        }
        String snap = snapshot();
        Block d = new Block(def, 0, 0);
        d.paramValues.put("name", name);
        d.paramValues.put("value", "0");
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        for (Block r : roots) {
            minX = Math.min(minX, r.x);
            minY = Math.min(minY, r.y);
        }
        d.layout();
        if (minX == Integer.MAX_VALUE) {
            d.x = 40;
            d.y = 40;
        } else {
            d.x = minX;
            d.y = minY - d.height - 16;
            for (Block r : roots) { // no room above: shift everything down a little
                if (d.y < 10) {
                    r.y += 10 - d.y;
                }
            }
            d.y = Math.max(10, d.y);
        }
        roots.add(d);
        selected.clear();
        selected.add(d);
        commit(snap);
        fireSelection();
        repaint();
    }

    /** Replace a misspelt name in this block's fields. */
    private void useNameInstead(Block b, String from, String to) {
        String snap = snapshot();
        for (BlockDefinition.Param p : b.params()) {
            String v = b.paramValues.get(p.name);
            if (v == null) {
                continue;
            }
            if ("variable".equals(p.type) && v.equals(from)) {
                b.paramValues.put(p.name, to);
            } else if (Workspace.isExpressionField(p, b)) {
                b.paramValues.put(p.name, NameCheck.replaceName(v, from, to));
            }
        }
        b.root().layout();
        commit(snap);
        repaint();
    }

    /** @return the new variable's name, or null if cancelled. */
    public String createVariableDialog() {
        JTextField name = new JTextField(14);
        JComboBox<String> type = new JComboBox<>(Workspace.VAR_TYPES);
        JPanel p = new JPanel(new GridLayout(0, 2, 8, 8));
        p.add(new JLabel(Msg.t("var.name", "Name")));
        p.add(name);
        p.add(new JLabel(Msg.t("var.type", "Type")));
        p.add(type);
        SwingUtilities.invokeLater(name::requestFocusInWindow);
        while (true) {
            int ok = JOptionPane.showConfirmDialog(this, p, Msg.t("var.new", "New variable"),
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) {
                return null;
            }
            String n = name.getText().trim();
            String err = checkVarName(n, null);
            if (err == null) {
                String snap = snapshot();
                ws.variables.put(n, (String) type.getSelectedItem());
                commit(snap);
                return n;
            }
            JOptionPane.showMessageDialog(this, err, Msg.t("var.new", "New variable"), JOptionPane.WARNING_MESSAGE);
        }
    }

    private String checkVarName(String n, String except) {
        if (!n.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            return Msg.t("var.err.name", "Use letters, digits and _ (not starting with a digit).");
        }
        if (RESERVED.contains(n)) {
            return Msg.f("var.err.reserved", "'{0}' is a reserved word.", n);
        }
        if (!n.equals(except) && ws.variableNames().contains(n)) {
            return Msg.f("var.err.exists", "A variable named '{0}' already exists.", n);
        }
        return null;
    }

    public void renameVariableDialog(String from) {
        String to = (String) JOptionPane.showInputDialog(this, Msg.f("var.renameTo", "Rename '{0}' to:", from),
                Msg.t("var.renameTitle", "Rename variable"), JOptionPane.PLAIN_MESSAGE, null, null, from);
        if (to == null || to.trim().equals(from)) {
            return;
        }
        to = to.trim();
        String err = checkVarName(to, from);
        if (err != null) {
            JOptionPane.showMessageDialog(this, err);
            return;
        }
        String snap = snapshot();
        ws.renameVariable(from, to);
        commit(snap);
    }

    public void deleteVariable(String name) {
        List<Block> uses = ws.usesOfVariable(name);
        if (!uses.isEmpty()) {
            int ok = JOptionPane.showConfirmDialog(this,
                    Msg.f("var.deleteUses", "Delete '{0}' and the {1} blocks that use it?", name, uses.size()),
                    Msg.t("var.deleteTitle", "Delete variable"), JOptionPane.YES_NO_OPTION);
            if (ok != JOptionPane.YES_OPTION) {
                return;
            }
        }
        String snap = snapshot();
        ws.variables.remove(name);
        for (Block u : uses) {
            if (onCanvas(u)) {
                healOut(u);
                roots.remove(u);
            }
        }
        selected.removeAll(uses);
        commit(snap);
    }

    public Workspace getWorkspace() {
        return ws;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  MUTATORS (if / switch)
    // ═════════════════════════════════════════════════════════════════════════

    private void showMutatorMenu(Block b, int sx, int sy) {
        JPopupMenu m = new JPopupMenu();
        addMutatorItems(m, b);
        m.show(this, sx, sy);
    }

    private void addMutatorItems(JPopupMenu m, final Block b) {
        if ("if".equals(b.definition.mutator)) {
            m.add(menuItem(Msg.t("mut.addElseIf", "Add 'else if'"), () -> mutate(b, () -> { b.addElseIf(); return null; })));
            JMenuItem rem = menuItem(Msg.t("mut.removeElseIf", "Remove last 'else if'"), () -> mutate(b, b::removeElseIf));
            rem.setEnabled(b.elseIfCount > 0);
            m.add(rem);
            m.add(menuItem(b.hasElse ? Msg.t("mut.removeElse", "Remove 'else'") : Msg.t("mut.addElse", "Add 'else'"),
                    () -> mutate(b, () -> b.setElse(!b.hasElse))));
        } else if ("switch".equals(b.definition.mutator)) {
            m.add(menuItem(Msg.t("mut.addCase", "Add case"), () -> mutate(b, () -> { b.addCase(); return null; })));
            JMenuItem rem = menuItem(Msg.t("mut.removeCase", "Remove last case"), () -> mutate(b, b::removeCase));
            rem.setEnabled(b.caseCount > 0);
            m.add(rem);
            m.add(menuItem(b.hasDefault ? Msg.t("mut.removeDefault", "Remove 'default'") : Msg.t("mut.addDefault", "Add 'default'"),
                    () -> mutate(b, () -> b.setDefault(!b.hasDefault))));
        } else if (b.definition.branches != null) {
            BlockDefinition.Branches br = b.definition.branches;
            String what = br.add != null && !br.add.isEmpty() ? br.add
                    : br.label.replaceAll("\\{[^}]*\\}", "").replace("#", "").trim();
            m.add(menuItem(Msg.f("mut.addBranch", "Add '{0}'", what), () -> mutate(b, () -> { b.addBranch(); return null; })));
            JMenuItem rem = menuItem(Msg.f("mut.removeBranch", "Remove last '{0}'", what), () -> mutate(b, b::removeBranch));
            rem.setEnabled(b.elseIfCount > 0);
            m.add(rem);
            if (br.lastLabel != null) {
                String last = br.lastLabel.replaceAll("\\{[^}]*\\}", "").trim();
                m.add(menuItem(b.hasElse ? Msg.f("mut.removeBranch1", "Remove '{0}'", last) : Msg.f("mut.addBranch", "Add '{0}'", last),
                        () -> mutate(b, () -> b.setLast(!b.hasElse))));
            }
        }
    }

    private void mutate(Block b, java.util.function.Supplier<List<Block>> change) {
        String snap = snapshot();
        List<Block> bumped = change.get();
        b.root().layout();
        if (bumped != null) {
            int k = 0;
            for (Block o : bumped) {
                o.x = b.x + b.width + 30 + k * 20;
                o.y = b.y + 20 + k * 20;
                roots.add(o);
                o.layout();
                k++;
            }
        }
        commit(snap);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  STRUCTURE EDITS
    // ═════════════════════════════════════════════════════════════════════════

    /** Remove {@code b} (with its slots and inputs) and close the gap. */
    private void healOut(Block b) {
        if (b.parentInput != null) {
            Block root = b.root();
            b.detach();
            root.layout();
            return;
        }
        Block nx = b.next;
        Block par = b.parent;
        String slot = b.parentStmt;
        b.next = null;
        if (nx != null) {
            nx.parent = null;
        }
        if (par != null) {
            b.detach();
            if (nx != null) {
                if (slot != null) {
                    par.putStmt(slot, nx);
                } else {
                    par.setNext(nx);
                }
            }
            par.root().layout();
        } else {
            int idx = roots.indexOf(b);
            roots.remove(b);
            if (nx != null) {
                nx.x = b.x;
                nx.y = b.y;
                roots.add(Math.max(0, idx), nx);
                nx.layout();
            }
        }
    }

    private boolean onCanvas(Block b) {
        return roots.contains(b.root());
    }

    /** Selected blocks that aren't inside another selected block. */
    private Set<Block> topSelected() {
        Set<Block> out = new LinkedHashSet<>();
        for (Block b : selected) {
            if (!onCanvas(b)) {
                continue;
            }
            boolean covered = false;
            for (Block e = Workspace.enclosingAny(b); e != null; e = Workspace.enclosingAny(e)) {
                if (selected.contains(e)) {
                    covered = true;
                }
            }
            if (!covered) {
                out.add(b);
            }
        }
        return out;
    }

    public void deleteSelected() {
        if (selectedNote != null) {
            String snap = snapshot();
            ws.notes.remove(selectedNote);
            selectedNote = null;
            commit(snap);
            return;
        }
        if (selected.isEmpty()) {
            return;
        }
        commitInline();
        String snap = snapshot();
        for (Block b : topSelected()) {
            if (onCanvas(b)) {
                healOut(b);
                roots.remove(b);
                ws.toTrash(b, board.name);
            }
        }
        selected.clear();
        fireSelection();
        commit(snap);
    }

    public void duplicateSelected() {
        if (selected.isEmpty()) {
            return;
        }
        String snap = snapshot();
        List<Block> copies = new ArrayList<>();
        for (Block b : topSelected()) {
            Block c = b.copy(false);
            c.x = b.x + 24;
            c.y = b.y + 24;
            if (snapToGrid) {
                snapRootToGrid(c);
            }
            c.layout();
            roots.add(c);
            copies.add(c);
        }
        selected.clear();
        selected.addAll(copies);
        fireSelection();
        commit(snap);
    }

    public void clearSelection() {
        selected.clear();
        selectedNote = null;
        fireSelection();
        repaint();
    }

    public void selectAll() {
        selected.clear();
        selected.addAll(roots);
        fireSelection();
        repaint();
    }

    public void toggleDisableSelected() {
        if (selected.isEmpty()) {
            return;
        }
        String snap = snapshot();
        boolean target = !primary().disabled;
        for (Block b : selected) {
            b.disabled = target;
        }
        commit(snap);
    }

    public void setCollapsed(Block b, boolean c) {
        String snap = snapshot();
        b.collapsed = c;
        if (c) { // the editor/selection may point inside
            for (Block s : new ArrayList<>(selected)) {
                if (s != b && s.isHidden()) {
                    selected.remove(s);
                }
            }
        }
        b.root().layout();
        commit(snap);
    }

    /** Collapse every top-level stack head, or expand everything. */
    public void setAllCollapsed(boolean c) {
        String snap = snapshot();
        for (Block r : roots) {
            if (c) {
                if (r.isContainer()) {
                    r.collapsed = true;
                }
            } else {
                for (Block b : r.allInStack()) {
                    b.collapsed = false;
                }
            }
        }
        selected.removeIf(Block::isHidden);
        commit(snap);
    }

    /** Tidy column: globals, setup, loop, functions, other stacks, loose expressions. */
    public void cleanUp() {
        String snap = snapshot();
        List<Block> order = new ArrayList<>(roots);
        order.sort((a, b) -> rank(a) != rank(b) ? Integer.compare(rank(a), rank(b))
                : Integer.compare(a.y, b.y));
        int gs = snapToGrid ? gridSize : 8;
        int x0 = (int) (Math.round(40 / (double) gs) * gs);
        int y = x0;
        for (Block r : order) {
            r.x = x0 + (r.isExpression() ? gs : 0);
            r.y = y;
            r.layout();
            y += r.stackHeight() + 28;
            y = (int) (Math.ceil(y / (double) gs) * gs);
        }
        roots.clear();
        roots.addAll(order);
        commit(snap);
        zoomToFit();
    }

    private static int rank(Block b) {
        if (b.definition.global) return 0;
        if ("setup".equals(b.definition.type)) return 1;
        if ("loop".equals(b.definition.type)) return 2;
        if (b.definition.function) return 3;
        return b.isExpression() ? 5 : 4;
    }

    public void editParams(Block b) {
        commitInline();
        String snap = snapshot();
        if (ParamEditorDialog.show(SwingUtilities.getWindowAncestor(this), b, ws, board)) {
            b.root().layout();
            commit(snap);
        }
    }

    public void editComment(Block b) {
        JTextArea ta = new JTextArea(b.comment == null ? "" : b.comment, 6, 30);
        ta.setFont(Theme.fontFor(Theme.UI_FONT, "\u0d85\u0b85" + ta.getText())); // Sinhala / Tamil typing
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        int ok = JOptionPane.showConfirmDialog(this, new JScrollPane(ta),
                Msg.t("comment.title", "Block comment (also written into the code)"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok == JOptionPane.OK_OPTION) {
            String snap = snapshot();
            String t = ta.getText().trim();
            b.comment = t.isEmpty() ? null : t;
            b.commentOpen = b.comment != null;
            b.root().layout();
            commit(snap);
        }
    }

    // ── Notes ─────────────────────────────────────────────────────────────────
    public void addNote(int sx, int sy) {
        String snap = snapshot();
        Point2D.Double cp = toCanvas(sx, sy);
        Workspace.Note n = new Workspace.Note((int) cp.x, (int) cp.y, Msg.t("note.default", "Double-click to edit this note"));
        ws.notes.add(n);
        selected.clear();
        selectedNote = n;
        commit(snap);
    }

    private void editNote(Workspace.Note n) {
        JTextArea ta = new JTextArea(n.text, 7, 32);
        ta.setFont(Theme.fontFor(Theme.UI_FONT, "\u0d85\u0b85" + ta.getText()));
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        int ok = JOptionPane.showConfirmDialog(this, new JScrollPane(ta), Msg.t("note.title", "Note"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok == JOptionPane.OK_OPTION) {
            String snap = snapshot();
            n.text = ta.getText();
            commit(snap);
        }
    }

    private Workspace.Note noteAt(double cx, double cy) {
        for (int i = ws.notes.size() - 1; i >= 0; i--) {
            Workspace.Note n = ws.notes.get(i);
            if (cx >= n.x && cx <= n.x + n.w && cy >= n.y && cy <= n.y + n.h) {
                return n;
            }
        }
        return null;
    }

    // ── Trash ─────────────────────────────────────────────────────────────────
    private void showTrash() {
        JPopupMenu m = new JPopupMenu();
        if (ws.trash.isEmpty()) {
            JMenuItem e = new JMenuItem(Msg.t("trash.empty", "Trash is empty — drag blocks here to delete"));
            e.setEnabled(false);
            m.add(e);
        } else {
            JLabel title = new JLabel("  " + Msg.t("trash.title", "Click a stack to restore it"));
            title.setForeground(Theme.OVERLAY);
            title.setBorder(new EmptyBorder(4, 4, 6, 4));
            m.add(title);
            JPanel list = new JPanel();
            list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
            list.setBackground(Theme.CRUST);
            for (int i = 0; i < ws.trash.size(); i++) {
                final int idx = i;
                final WorkspaceIO.Result r;
                try {
                    r = WorkspaceIO.fromJson(ws.trash.get(i), definitions);
                } catch (RuntimeException ex) {
                    continue;
                }
                if (r.roots.isEmpty()) {
                    continue;
                }
                final Block top = r.roots.get(0);
                top.x = (int) BlockShapes.TW + 4;
                top.y = 4;
                top.layout();
                JComponent prev = new JComponent() {
                    final double s = 0.6;
                    { setPreferredSize(new Dimension(300, (int) ((Math.min(top.stackHeight(), 160) + 10) * s)));
                      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); }
                    protected void paintComponent(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        BlockRenderer.setup(g2);
                        g2.setColor(getMousePosition() != null ? Theme.SURFACE0 : Theme.CRUST);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        g2.clipRect(0, 0, getWidth(), getHeight());
                        g2.scale(s, s);
                        BlockRenderer.drawStack(g2, top, false, null, null);
                        g2.dispose();
                    }
                };
                prev.addMouseListener(new MouseAdapter() {
                    public void mouseEntered(MouseEvent e) { prev.repaint(); }
                    public void mouseExited(MouseEvent e)  { prev.repaint(); }
                    public void mouseClicked(MouseEvent e) {
                        m.setVisible(false);
                        restoreFromTrash(idx);
                    }
                });
                list.add(prev);
                if (list.getComponentCount() >= 12) {
                    break;
                }
            }
            JScrollPane sp = new JScrollPane(list);
            sp.setPreferredSize(new Dimension(320, Math.min(420, list.getPreferredSize().height + 4)));
            sp.setBorder(null);
            m.add(sp);
            m.addSeparator();
            m.add(menuItem(Msg.t("trash.emptyIt", "Empty trash"), () -> {
                ws.trash.clear();
                repaint();
            }));
        }
        Rectangle r = overlayRect(OV_TRASH);
        m.show(this, r.x - 300, r.y - 10);
    }

    private void restoreFromTrash(int idx) {
        String snap = snapshot();
        WorkspaceIO.Result r = WorkspaceIO.fromJson(ws.trash.remove(idx), definitions);
        selected.clear();
        for (Block b : r.roots) {
            b.layout();
            Point2D.Double at = freeSpot(b);
            b.x = (int) at.x;
            b.y = (int) at.y;
            roots.add(b);
            selected.add(b);
            justRestored.add(b);
            reveal(b);
        }
        fireSelection();
        commit(snap);
    }

    /** Restored stacks wear a dashed outline and a "Restored" tag until they are clicked or dragged. */
    private final Set<Block> justRestored = new java.util.HashSet<>();

    /** The area a stack covers on the canvas. */
    private Rectangle2D stackRect(Block r) {
        return new Rectangle2D.Double(r.x - BlockShapes.TW, r.y, maxWidth(r) + BlockShapes.TW, r.stackHeight());
    }

    /**
     * Where a stack can go without covering another one: the first free place in
     * the visible part of the canvas (left to right, top to bottom), else below
     * everything.
     */
    private Point2D.Double freeSpot(Block stack) {
        double w = maxWidth(stack) + BlockShapes.TW, h = stack.stackHeight();
        List<Rectangle2D> taken = new ArrayList<>();
        for (Block r : roots) {
            Rectangle2D b = stackRect(r);
            taken.add(new Rectangle2D.Double(b.getX() - 16, b.getY() - 16, b.getWidth() + 32, b.getHeight() + 32));
        }
        for (Workspace.Note n : ws.notes) {
            taken.add(new Rectangle2D.Double(n.x - 16, n.y - 16, n.w + 32, n.h + 32));
        }
        Point2D.Double tl = toCanvas(60, 60), br = toCanvas(getWidth() - 110, getHeight() - 140); // keep off the zoom buttons and trash
        int step = 20;
        for (double y = tl.y; y + h <= br.y; y += step) {
            for (double x = tl.x + BlockShapes.TW; x + w <= br.x; x += step) {
                Rectangle2D want = new Rectangle2D.Double(x - BlockShapes.TW, y, w, h);
                boolean free = true;
                for (Rectangle2D t : taken) {
                    if (t.intersects(want)) {
                        free = false;
                        break;
                    }
                }
                if (free) {
                    return new Point2D.Double(x, y);
                }
            }
        }
        Rectangle2D all = contentBounds();
        return all == null ? new Point2D.Double(tl.x + BlockShapes.TW, tl.y)
                : new Point2D.Double(all.getX() + BlockShapes.TW, all.getMaxY() + 40);
    }

    private void drawRestoredMarks(Graphics2D g2, boolean under) {
        justRestored.retainAll(roots);
        for (Block r : justRestored) {
            Rectangle2D b = stackRect(r);
            java.awt.geom.RoundRectangle2D box = new java.awt.geom.RoundRectangle2D.Double(
                    b.getX() - 8, b.getY() - 8, b.getWidth() + 16, b.getHeight() + 16, 14, 14);
            if (under) {
                g2.setColor(new Color(Theme.YELLOW.getRed(), Theme.YELLOW.getGreen(), Theme.YELLOW.getBlue(), 40));
                g2.fill(box);
                continue;
            }
            g2.setColor(Theme.YELLOW);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, new float[]{7f, 5f}, 0f));
            g2.draw(box);
            String tag = "↺ " + Msg.t("trash.restored", "Restored: drag it into place");
            Font f = Theme.fontFor(Theme.UI_BOLD.deriveFont(11f), tag);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            int tw = fm.stringWidth(tag) + 12, th = fm.getHeight() + 2;
            double tx = b.getX() - 8, ty = b.getY() - 8 - th - 2;
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(tx, ty, tw, th, 8, 8));
            g2.setColor(Theme.CRUST);
            g2.drawString(tag, (float) tx + 6, (float) ty + fm.getAscent() + 1);
        }
    }

    // ── Clipboard ─────────────────────────────────────────────────────────────
    public void copySelection() {
        Set<Block> top = topSelected();
        if (top.isEmpty()) {
            return;
        }
        List<Block> copies = new ArrayList<>();
        for (Block b : top) {
            copies.add(b.copy(false));
        }
        internalClip = WorkspaceIO.toJson(copies, board.name);
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(CLIP_TAG + internalClip), null);
        } catch (IllegalStateException | HeadlessException ignored) {
        }
    }

    public void cutSelection() {
        copySelection();
        deleteSelected();
    }

    public void paste() {
        String json = internalClip;
        try {
            Object o = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            if (o instanceof String && ((String) o).startsWith(CLIP_TAG)) {
                json = ((String) o).substring(CLIP_TAG.length());
            }
        } catch (Exception ignored) {
        }
        if (json == null || definitions == null) {
            return;
        }
        WorkspaceIO.Result r;
        try {
            r = WorkspaceIO.fromJson(json, definitions);
        } catch (RuntimeException e) {
            return;
        }
        if (r.roots.isEmpty()) {
            return;
        }
        String snap = snapshot();
        Point anchor = null;
        try {
            anchor = getMousePosition();
        } catch (HeadlessException ignored) {
        }
        if (anchor == null) {
            anchor = new Point(getWidth() / 3, getHeight() / 3);
        }
        Point2D.Double cp = toCanvas(anchor.x, anchor.y);
        int bx = r.roots.get(0).x, by = r.roots.get(0).y;
        selected.clear();
        for (Block b : r.roots) {
            b.x = (int) cp.x + (b.x - bx);
            b.y = (int) cp.y + (b.y - by);
            if (snapToGrid) {
                snapRootToGrid(b);
            }
            b.layout();
            roots.add(b);
            selected.add(b);
        }
        fireSelection();
        commit(snap);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  TOOLBOX → CANVAS
    // ═════════════════════════════════════════════════════════════════════════

    private int cascade = 0;

    public void addBlockAtView(BlockDefinition def) {
        addBlockAtView(def, null);
    }

    /**
     * Click / Enter in the toolbox. If a block is selected, the new block is
     * attached to it when possible (after it, into its slot, or into its
     * first empty socket) — so programs can be built from the keyboard.
     */
    public void addBlockAtView(BlockDefinition def, Map<String, String> prefill) {
        commitInline();
        String snap = snapshot();
        Block b = new Block(def, 0, 0);
        if (prefill != null) {
            b.paramValues.putAll(prefill);
        }
        usePlaceholderVariables(b);
        Block sel = primary();
        boolean attached = false;
        if (sel != null && !sel.collapsed) {
            if (!b.isExpression() && b.hasPrev()) {
                if (sel.hasNext() && (sel.next == null || b.lastInStack().hasNext())) {
                    Block old = sel.next;
                    sel.setNext(b);
                    if (old != null) {
                        b.setNext(old);
                    }
                    attached = true;
                } else if (sel.isContainer() && !sel.statementNames().isEmpty()) {
                    String slot = sel.statementNames().get(0);
                    Block old = sel.stmts.get(slot);
                    if (old == null || b.hasNext()) {
                        sel.putStmt(slot, b);
                        if (old != null) {
                            b.setNext(old);
                        }
                        attached = true;
                    }
                }
            } else if (b.isExpression()) {
                for (BlockDefinition.Param p : sel.params()) {
                    if (Block.isSocketParam(p) && !sel.inputs.containsKey(p.name)
                            && BlockDefinition.compatible(p.check, def.output)) {
                        sel.plug(p.name, b);
                        attached = true;
                        break;
                    }
                }
            }
        }
        if (attached) {
            b.root().layout();
            reveal(b);
        } else {
            Point2D.Double p = toCanvas(60 + cascade * 26, 50 + cascade * 26);
            cascade = (cascade + 1) % 8;
            b.x = (int) p.x;
            b.y = (int) p.y;
            if (snapToGrid) {
                snapRootToGrid(b);
            }
            b.layout();
            roots.add(b);
        }
        selected.clear();
        selected.add(b);
        fireSelection();
        commit(snap);
    }

    public void toolboxDragStart(BlockDefinition def, Point p) {
        toolboxDragStart(def, p, null);
    }

    public void toolboxDragStart(BlockDefinition def, Point p, Map<String, String> prefill) {
        commitInline();
        ToolTipManager.sharedInstance().setEnabled(false);
        dragSnapshot = snapshot();
        Point2D.Double cp = toCanvas(p.x, p.y);
        Block b = new Block(def, (int) cp.x - 20, (int) cp.y - 14);
        if (prefill != null) {
            b.paramValues.putAll(prefill);
        }
        usePlaceholderVariables(b);
        b.layout();
        roots.add(b);
        selected.clear();
        selected.add(b);
        dragging = b;
        dragOffX = 20;
        dragOffY = 14;
        dragStarted = true;
        pressGroup = false;
        fromToolbox = true;
        fireSelection();
        repaint();
    }

    public void toolboxDragMove(Point p) {
        if (fromToolbox) {
            lastMouse = p;
            moveDrag(toCanvas(p.x, p.y));
        }
    }

    public void toolboxDragEnd(Point p) {
        if (fromToolbox) {
            finishDrag(p.x, p.y);
            dragStarted = false;
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  CONTEXT MENU
    // ═════════════════════════════════════════════════════════════════════════

    /** Menu item with a drawn check mark when selected (no font glyphs needed). */
    private static JMenuItem checked(String text, boolean on, Runnable r) {
        JMenuItem mi = new JMenuItem(text, on ? SymbolIcon.CHECK : SymbolIcon.BLANK);
        mi.addActionListener(a -> r.run());
        return mi;
    }

    private static JMenuItem menuItem(String text, Runnable r) {
        JMenuItem mi = new JMenuItem(text);
        mi.addActionListener(a -> r.run());
        return mi;
    }

    private static JMenuItem menuItem(String text, String icon, String keys, Runnable r) {
        JMenuItem mi = new JMenuItem(text, icon == null ? null : Icons.get(icon));
        if (keys != null) {
            mi.setAccelerator(KeyStroke.getKeyStroke(keys));
        }
        mi.addActionListener(a -> r.run());
        return mi;
    }

    private void showContextMenu(final MouseEvent e, final Block hit, final Workspace.Note note) {
        commitInline();
        JPopupMenu m = new JPopupMenu();
        if (note != null) {
            selectedNote = note;
            selected.clear();
            m.add(menuItem(Msg.t("note.edit", "Edit note…"), "edit", null, () -> editNote(note)));
            m.add(menuItem(Msg.t("note.delete", "Delete note"), "delete", "DELETE", this::deleteSelected));
        } else if (hit != null) {
            if (!selected.contains(hit)) {
                selected.clear();
                selected.add(hit);
                fireSelection();
                repaint();
            }
            if ((!hit.undeclared.isEmpty() || !hit.needsInit.isEmpty()) && !hit.isEffectivelyDisabled()) {
                addNameFixes(m, hit);
                m.addSeparator();
            }
            JMenuItem edit = menuItem(Msg.t("ctx.edit", "Edit parameters…"), "edit", "ENTER", () -> editParams(hit));
            edit.setEnabled(!hit.params().isEmpty());
            m.add(edit);
            final String declared = Workspace.isDeclaration(hit) ? hit.paramValues.get("name") : null;
            if (declared != null && !declared.isEmpty()) {
                m.add(menuItem(Msg.f("var.rename", "Rename '{0}'…", declared), () -> renameVariableDialog(declared)));
            }
            if (hit.definition.mutator != null) {
                addMutatorItems(m, hit);
            }
            m.addSeparator();
            m.add(menuItem(Msg.t("ctx.copy", "Copy"), "copy", "ctrl C", this::copySelection));
            m.add(menuItem(Msg.t("ctx.cut", "Cut"), null, "ctrl X", this::cutSelection));
            m.add(menuItem(Msg.t("ctx.duplicate", "Duplicate"), "duplicate", "ctrl D", this::duplicateSelected));
            if (hit.parent != null) {
                m.add(menuItem(hit.parentInput != null ? Msg.t("ctx.unplug", "Unplug")
                        : Msg.t("ctx.detach", "Detach stack"), () -> {
                    String snap = snapshot();
                    Block root = hit.root();
                    hit.detach();
                    hit.x += 30;
                    hit.y += 30;
                    roots.add(hit);
                    root.layout();
                    hit.layout();
                    commit(snap);
                }));
            }
            m.addSeparator();
            boolean hasComment = hit.comment != null && !hit.comment.isEmpty();
            m.add(menuItem(hasComment ? Msg.t("ctx.editComment", "Edit comment…") : Msg.t("ctx.addComment", "Add comment…"),
                    () -> editComment(hit)));
            if (hasComment) {
                m.add(menuItem(Msg.t("ctx.removeComment", "Remove comment"), () -> {
                    String snap = snapshot();
                    hit.comment = null;
                    hit.commentOpen = false;
                    hit.root().layout();
                    commit(snap);
                }));
            }
            if (hit.isContainer() || hit.collapsed || hit.inputs.size() > 0) {
                m.add(menuItem(hit.collapsed ? Msg.t("ctx.expand", "Expand block") : Msg.t("ctx.collapse", "Collapse block"),
                        () -> setCollapsed(hit, !hit.collapsed)));
            }
            m.add(menuItem(hit.disabled ? Msg.t("ctx.enable", "Enable block") : Msg.t("ctx.disable", "Disable block"),
                    null, "ctrl SLASH", this::toggleDisableSelected));
            if (hit.params().size() > 1 && !hit.collapsed) {
                m.add(menuItem(hit.externalInputs ? Msg.t("ctx.inline", "Inline inputs") : Msg.t("ctx.external", "External inputs"), () -> {
                    String snap = snapshot();
                    hit.externalInputs = !hit.externalInputs;
                    hit.root().layout();
                    commit(snap);
                }));
            }
            m.addSeparator();
            JMenuItem del = menuItem(selected.size() > 1
                    ? Msg.f("ctx.deleteN", "Delete {0} blocks", selected.size()) : Msg.t("ctx.delete", "Delete block"),
                    "delete", "DELETE", this::deleteSelected);
            del.setForeground(Theme.RED);
            m.add(del);
            if (hit.definition.tooltip != null) {
                m.addSeparator();
                JMenuItem tip = new JMenuItem(hit.definition.tooltip);
                tip.setEnabled(false);
                m.add(tip);
            }
        } else {
            JMenuItem paste = menuItem(Msg.t("ctx.paste", "Paste"), null, "ctrl V", this::paste);
            paste.setEnabled(internalClip != null || clipboardHasBlocks());
            m.add(paste);
            m.add(menuItem(Msg.t("ctx.addNote", "Add note here"), () -> addNote(e.getX(), e.getY())));
            m.addSeparator();
            m.add(menuItem(Msg.t("ctx.cleanup", "Clean up blocks"), "cleanup", null, this::cleanUp));
            m.add(menuItem(Msg.t("ctx.selectAll", "Select all"), null, "ctrl A", this::selectAll));
            m.add(menuItem(Msg.t("ctx.collapseAll", "Collapse all stacks"), () -> setAllCollapsed(true)));
            m.add(menuItem(Msg.t("ctx.expandAll", "Expand all"), () -> setAllCollapsed(false)));
            m.addSeparator();
            JCheckBoxMenuItem g = new JCheckBoxMenuItem(Msg.t("view.showGrid", "Show grid"), showGrid);
            g.addActionListener(a -> { setShowGrid(g.isSelected()); fireView(); });
            m.add(g);
            JCheckBoxMenuItem s = new JCheckBoxMenuItem(Msg.t("view.snap", "Snap to grid"), snapToGrid);
            s.addActionListener(a -> { setSnapToGrid(s.isSelected()); fireView(); });
            m.add(s);
            m.addSeparator();
            m.add(menuItem(Msg.t("view.fit", "Zoom to fit"), "zoom_fit", null, this::zoomToFit));
            m.add(menuItem(Msg.t("view.reset", "Reset view (100%)"), "reset_view", null, this::resetView));
            if (onExportListener != null) {
                m.addSeparator();
                m.add(menuItem(Msg.t("m.exportBlocks", "Export blocks as picture / PDF…"), "export", null, onExportListener));
            }
        }
        m.show(this, e.getX(), e.getY());
    }

    private static boolean clipboardHasBlocks() {
        try {
            Object o = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            return o instanceof String && ((String) o).startsWith(CLIP_TAG);
        } catch (Exception e) {
            return false;
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  UNDO / SNAPSHOTS
    // ═════════════════════════════════════════════════════════════════════════

    private String snapshot() {
        return WorkspaceIO.toJson(ws, board.name, board.fqbnWith(ws.boardOptions));
    }

    private void commit(String before) {
        dragSnapshot = null;
        nudgeSnapshot = null;
        commitQuiet(before);
    }

    private void commitQuiet(String before) {
        ws.validate();
        for (Block r : roots) {
            r.layout();
        }
        String now = snapshot();
        if (before != null && !before.equals(now)) {
            if (undoStack.isEmpty() || !undoStack.get(undoStack.size() - 1).equals(before)) {
                undoStack.add(before);
            }
            if (undoStack.size() > MAX_UNDO) {
                undoStack.remove(0);
            }
            redoStack.clear();
        }
        notifyChange();
        String sig = ws.variableNames() + "|" + ws.variables + "|" + ws.functionNames();
        if (!sig.equals(paletteSignature)) {
            paletteSignature = sig;
            if (onPaletteListener != null) {
                onPaletteListener.run();
            }
        }
    }

    private void restore(String json) {
        if (definitions == null) {
            return;
        }
        closeInline();
        WorkspaceIO.Result r = WorkspaceIO.fromJson(json, definitions);
        applyResult(r);
        selected.clear();
        selectedNote = null;
        hoverBlock = null;
        hoverPart = null;
        fireSelection();
        commitQuiet(null);
    }

    private void applyResult(WorkspaceIO.Result r) {
        roots.clear();
        roots.addAll(r.roots);
        ws.variables.clear();
        ws.variables.putAll(r.variables);
        ws.notes.clear();
        ws.notes.addAll(r.notes);
        ws.boardOptions.clear();
        ws.boardOptions.putAll(r.boardOptions);
    }

    public boolean canUndo() { return !undoStack.isEmpty(); }
    public boolean canRedo() { return !redoStack.isEmpty(); }

    public void undo() {
        if (undoStack.isEmpty() || dragStarted) {
            return;
        }
        closeInline();
        redoStack.add(snapshot());
        restore(undoStack.remove(undoStack.size() - 1));
    }

    public void redo() {
        if (redoStack.isEmpty() || dragStarted) {
            return;
        }
        closeInline();
        undoStack.add(snapshot());
        restore(redoStack.remove(redoStack.size() - 1));
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═════════════════════════════════════════════════════════════════════════

    public void setDefinitions(Map<String, BlockDefinition> d) {
        definitions = d;
        NameCheck.setDefinitions(d.values()); // which block creates lcd, strip, dht, server
    }
    public void setOnChangeListener(Consumer<List<Block>> l)   { onChangeListener = l; }
    public void setOnSelectionListener(Runnable r)             { onSelectionListener = r; }
    public void setTrashListener(Consumer<Boolean> l)          { trashListener = l; }
    public void setOnViewListener(Runnable r)                  { onViewListener = r; }
    public void setOnPaletteListener(Runnable r)               { onPaletteListener = r; }
    public void setOnExportListener(Runnable r)                { onExportListener = r; }
    public void setBoard(Board b)                              { board = b; ws.board = b; }

    /** Board menu choices (flash size, CPU speed…); undoable, marks the sketch changed. */
    public void setBoardOptions(Map<String, String> opts) {
        String before = snapshot();
        ws.boardOptions.clear();
        ws.boardOptions.putAll(opts);
        commit(before);
    }

    /** Re-run checks after the board or the installed libraries changed. */
    public void refreshChecks() {
        commitQuiet(null);
        repaint();
    }

    public Map<String, String> getBoardOptions() {
        return ws.boardOptions;
    }
    public void setBoard(String name)                          { }
    public Board getBoard()                                    { return board; }
    public List<Block> getRoots()                              { return roots; }
    public int getSelectionCount()                             { return selected.size() + (selectedNote != null ? 1 : 0); }
    public Block getPrimarySelection()                         { return primary(); }
    public double getScale()                                   { return scale; }

    public boolean isShowGrid()    { return showGrid; }
    public boolean isSnapToGrid()  { return snapToGrid; }
    public int getGridSize()       { return gridSize; }
    public GridStyle getGridStyle(){ return gridStyle; }
    public void setShowGrid(boolean v)      { showGrid = v; repaint(); }
    public void setShowMinimap(boolean v)   { showMinimap = v; repaint(); }
    public void setSnapToGrid(boolean v)    { snapToGrid = v; }
    public void setGridSize(int v)          { gridSize = Math.max(4, Math.min(64, v)); repaint(); }
    public void setGridStyle(GridStyle v)   { gridStyle = v; repaint(); }

    public void alignAllToGrid() {
        String snap = snapshot();
        for (Block r : roots) {
            snapRootToGrid(r);
        }
        commit(snap);
    }

    public String toWorkspaceJson() {
        return snapshot();
    }

    public void loadWorkspace(List<Block> newRoots) {
        WorkspaceIO.Result r = new WorkspaceIO.Result();
        r.roots.addAll(newRoots);
        loadWorkspace(r);
    }

    /** Block types changed (Block Editor): rebuild the blocks from their saved form; view and undo stay. */
    public void reloadBlocks() {
        closeInline();
        WorkspaceIO.Result r = WorkspaceIO.fromJson(snapshot(), definitions);
        applyResult(r);
        selected.clear();
        fireSelection();
        commitQuiet(null);
        repaint();
    }

    /** Does this sketch use any of these block types? */
    public boolean uses(java.util.Set<String> types) {
        for (Block b : ws.allBlocks()) {
            if (types.contains(b.definition.type)) {
                return true;
            }
        }
        return false;
    }

    /** How many blocks of this type the sketch has. */
    public int count(String type) {
        int n = 0;
        for (Block b : ws.allBlocks()) {
            n += b.definition.type.equals(type) ? 1 : 0;
        }
        return n;
    }

    public void loadWorkspace(WorkspaceIO.Result r) {
        closeInline();
        applyResult(r);
        ws.trash.clear();
        selected.clear();
        selectedNote = null;
        undoStack.clear();
        redoStack.clear();
        fireSelection();
        commitQuiet(null);
        if (roots.isEmpty()) {
            resetView();
        } else {
            zoomToFit();
        }
    }

    public void clearBlocks() {
        closeInline();
        String snap = snapshot();
        for (Block r : roots) {
            ws.toTrash(r, board.name);
        }
        roots.clear();
        ws.notes.clear();
        selected.clear();
        selectedNote = null;
        fireSelection();
        commit(snap);
    }

    public List<Block> allBlocks() {
        return ws.allBlocks();
    }

    /** Select a block (by id) and scroll it into view — used by the code view. */
    public void selectAndReveal(int id) {
        Block b = ws.findById(id);
        if (b == null) {
            return;
        }
        // expand collapsed ancestors so the block can be seen
        boolean changed = false;
        for (Block e = Workspace.enclosingAny(b); e != null; e = Workspace.enclosingAny(e)) {
            if (e.collapsed) {
                e.collapsed = false;
                changed = true;
            }
        }
        if (changed) {
            for (Block r : roots) {
                r.layout();
            }
            notifyChange();
        }
        select(b, true);
    }

    private void select(Block b, boolean reveal) {
        selected.clear();
        selected.add(b);
        selectedNote = null;
        fireSelection();
        if (reveal) {
            reveal(b);
        }
        repaint();
    }

    private void reveal(Block b) {
        double sx = b.x * scale + translateX, sy = b.y * scale + translateY;
        double sw = b.width * scale, sh = Math.min(b.totalHeight(), 200) * scale;
        int m = 40;
        if (sx < m || sy < m || sx + sw > getWidth() - m || sy + sh > getHeight() - m) {
            translateX += getWidth() / 3.0 - sx;
            translateY += getHeight() / 3.0 - sy;
            fireView();
        }
    }

    public void resetView() {
        closeInline();
        scale = 1.0;
        translateX = 0;
        translateY = 0;
        fireView();
        repaint();
    }

    public void zoomIn()  { zoomAt(getWidth() / 2.0, getHeight() / 2.0, 1.2); }
    public void zoomOut() { zoomAt(getWidth() / 2.0, getHeight() / 2.0, 1 / 1.2); }

    /** Bounds of everything on the canvas (canvas units), or null if empty. */
    public Rectangle2D contentBounds() {
        Rectangle2D bounds = null;
        for (Block r : roots) {
            Rectangle2D rb = new Rectangle2D.Double(r.x - BlockShapes.TW, r.y,
                    maxWidth(r) + BlockShapes.TW, r.stackHeight());
            bounds = bounds == null ? rb : bounds.createUnion(rb);
        }
        for (Workspace.Note n : ws.notes) {
            Rectangle2D nb = new Rectangle2D.Double(n.x, n.y, n.w, n.h);
            bounds = bounds == null ? nb : bounds.createUnion(nb);
        }
        return bounds;
    }

    public void zoomToFit() {
        closeInline();
        Rectangle2D bounds = contentBounds();
        if (bounds == null || getWidth() <= 0) {
            resetView();
            return;
        }
        double margin = 40;
        double s = Math.min((getWidth() - margin * 2 - 60) / bounds.getWidth(),
                (getHeight() - margin * 2) / bounds.getHeight());
        scale = Math.max(MIN_SCALE, Math.min(1.0, s));
        translateX = margin - bounds.getX() * scale;
        translateY = margin - bounds.getY() * scale;
        fireView();
        repaint();
    }

    public double getTranslateX() { return translateX; }
    public double getTranslateY() { return translateY; }

    public void setTranslate(double tx, double ty) {
        translateX = tx;
        translateY = ty;
        closeInline();
        repaint();
    }

    private static int maxWidth(Block root) {
        int w = 0;
        for (Block b : root.visibleInStack()) {
            w = Math.max(w, b.x - root.x + b.width);
            if (b.commentOpen && b.comment != null) {
                int[] r = BlockRenderer.bubbleRect(b);
                w = Math.max(w, r[0] + r[2] - root.x);
            }
        }
        return w;
    }

    private void zoomAt(double mx, double my, double f) {
        closeInline();
        double ns = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale * f));
        if (ns == scale) {
            return;
        }
        translateX = mx - (mx - translateX) * (ns / scale);
        translateY = my - (my - translateY) * (ns / scale);
        scale = ns;
        fireView();
        repaint();
    }

    private void notifyChange() {
        repaint();
        fireView();
        if (onChangeListener != null) {
            onChangeListener.accept(roots);
        }
    }

    private void fireSelection() {
        if (onSelectionListener != null) {
            onSelectionListener.run();
        }
    }

    private void fireView() {
        if (onViewListener != null) {
            onViewListener.run();
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  HIT TESTING
    // ═════════════════════════════════════════════════════════════════════════

    private Block hitTest(double cx, double cy) {
        for (int i = roots.size() - 1; i >= 0; i--) {
            List<Block> stack = roots.get(i).visibleInStack();
            for (int j = stack.size() - 1; j >= 0; j--) {
                Block b = stack.get(j);
                if (BlockShapes.build(b).contains(cx, cy)) {
                    return b;
                }
            }
        }
        return null;
    }

    private Point2D.Double toCanvas(double sx, double sy) {
        return new Point2D.Double((sx - translateX) / scale, (sy - translateY) / scale);
    }

    private void updateRubberBandSelection() {
        Rectangle screen = new Rectangle(Math.min(selX, selX + selW), Math.min(selY, selY + selH),
                Math.abs(selW), Math.abs(selH));
        Point2D.Double tl = toCanvas(screen.x, screen.y);
        Rectangle2D.Double cr = new Rectangle2D.Double(tl.x, tl.y, screen.width / scale, screen.height / scale);
        selected.clear();
        for (Block r : roots) {
            if (cr.intersects(r.x, r.y, maxWidth(r), r.stackHeight())) {
                selected.add(r);
            }
        }
        fireSelection();
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  PAINTING
    // ═════════════════════════════════════════════════════════════════════════

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        BlockRenderer.setup(g2);
        if (showGrid) {
            drawGrid(g2);
        }
        AffineTransform screenTx = g2.getTransform();
        g2.translate(translateX, translateY);
        g2.scale(scale, scale);

        for (Workspace.Note n : ws.notes) {
            drawNote(g2, n, n == selectedNote);
        }

        drawRestoredMarks(g2, true);
        for (Block r : roots) {
            boolean lifted = (r == dragging) || (dragStarted && groupRoots.contains(r));
            if (lifted && candidate != null) {
                drawGhost(g2, r, candidate);
            }
            BlockRenderer.drawStack(g2, r, lifted, hoverPart, inlineField == null ? hoverBlock : null);
        }
        drawRestoredMarks(g2, false);

        if (candidate != null && candidate.kind == Connection.INPUT) {
            for (Block.Part p : candidate.host.parts) {
                if (p.kind == Block.Part.SOCKET && p.param.name.equals(candidate.name)) {
                    g2.setColor(Theme.GREEN);
                    g2.setStroke(new BasicStroke(2.5f));
                    g2.draw(BlockShapes.expressionPath(candidate.px, candidate.py, p.w - BlockShapes.TW, p.h));
                }
            }
        }

        g2.setColor(Theme.alpha(Theme.YELLOW, 235));
        g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (Block b : selected) {
            if (onCanvas(b) && !b.isHidden()) {
                g2.draw(BlockShapes.build(b));
            }
        }

        for (Block b : visibleBlocks()) {
            if (b.commentOpen && b.comment != null && !b.comment.isEmpty()) {
                BlockRenderer.drawCommentBubble(g2, b);
            }
        }

        g2.setTransform(screenTx);
        if (selecting && (Math.abs(selW) > 4 || Math.abs(selH) > 4)) {
            int rx = Math.min(selX, selX + selW), ry = Math.min(selY, selY + selH);
            int rw = Math.abs(selW), rh = Math.abs(selH);
            g2.setColor(Theme.alpha(Theme.BLUE, 35));
            g2.fillRect(rx, ry, rw, rh);
            g2.setColor(Theme.alpha(Theme.BLUE, 200));
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{4f, 3f}, 0f));
            g2.drawRect(rx, ry, rw, rh);
        }

        if (roots.isEmpty() && ws.notes.isEmpty()) {
            g2.setFont(Theme.UI_FONT.deriveFont(15f));
            FontMetrics fm = g2.getFontMetrics();
            String h1 = Msg.t("empty.1", "Drag blocks here from the left");
            String h2 = Msg.t("empty.2", "Start with setup() and loop() from Control");
            g2.setColor(Theme.OVERLAY);
            g2.drawString(h1, (getWidth() - fm.stringWidth(h1)) / 2, getHeight() / 2 - 10);
            g2.setFont(Theme.UI_FONT.deriveFont(13f));
            fm = g2.getFontMetrics();
            g2.setColor(Theme.SURFACE2);
            g2.drawString(h2, (getWidth() - fm.stringWidth(h2)) / 2, getHeight() / 2 + 14);
        }
        drawOverlay(g2);
        drawMinimap(g2);
        g2.dispose();
    }

    /** Translucent copy of the dragged block where it will connect. */
    private void drawGhost(Graphics2D g2, Block d, Connection c) {
        if (c.kind == Connection.INPUT) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.translate(c.px - d.x, c.py - d.y);
        Shape s = BlockShapes.build(d);
        g.setColor(new Color(255, 255, 255, 55));
        g.fill(s);
        g.setColor(new Color(166, 227, 161, 200));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{5f, 4f}, 0f));
        g.draw(s);
        g.dispose();
    }

    /** Are any blocks selected? (for "export selection") */
    public boolean hasBlockSelection() {
        for (Block b : selected) {
            if (onCanvas(b)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Picture of the blocks (whole workspace, or the stacks holding the
     * selected blocks) at {@code scale}; {@code bg} null = transparent.
     */
    /** Blocks (and notes) to export, with their bounds; null when there is nothing. */
    private Object[] exportScope(boolean selectionOnly) {
        List<Block> list = new ArrayList<>();
        if (selectionOnly) {
            for (Block b : selected) {
                if (onCanvas(b) && !list.contains(b.root())) {
                    list.add(b.root());
                }
            }
        } else {
            list.addAll(roots);
        }
        Rectangle2D bounds = null;
        for (Block r : list) {
            Rectangle2D rb = new Rectangle2D.Double(r.x - BlockShapes.TW, r.y, maxWidth(r) + BlockShapes.TW, r.stackHeight());
            bounds = bounds == null ? rb : bounds.createUnion(rb);
        }
        if (!selectionOnly) {
            for (Workspace.Note n : ws.notes) {
                Rectangle2D nb = new Rectangle2D.Double(n.x, n.y, n.w, n.h);
                bounds = bounds == null ? nb : bounds.createUnion(nb);
            }
        }
        return bounds == null ? null : new Object[]{list, bounds};
    }

    /** Paint the export scope with its top-left content corner at (0, 0) of g2. */
    private void paintExport(Graphics2D g2, List<Block> list, boolean selectionOnly) {
        if (!selectionOnly) {
            for (Workspace.Note n : ws.notes) {
                drawNote(g2, n, false);
            }
        }
        for (Block r : list) {
            BlockRenderer.drawStack(g2, r, false, null, null);
        }
        for (Block r : list) {
            for (Block b : r.visibleInStack()) {
                if (b.commentOpen && b.comment != null && !b.comment.isEmpty()) {
                    BlockRenderer.drawCommentBubble(g2, b);
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    public java.awt.image.BufferedImage renderImage(double scale, Color bg, boolean selectionOnly) {
        Object[] sc = exportScope(selectionOnly);
        if (sc == null) {
            return null;
        }
        List<Block> list = (List<Block>) sc[0];
        Rectangle2D bounds = (Rectangle2D) sc[1];
        int m = 24;
        int w = (int) Math.ceil((bounds.getWidth() + m * 2) * scale), h = (int) Math.ceil((bounds.getHeight() + m * 2 + 6) * scale);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        BlockRenderer.setup(g2);
        if (bg != null) {
            g2.setColor(bg);
            g2.fillRect(0, 0, w, h);
        }
        g2.scale(scale, scale);
        g2.translate(m - bounds.getX(), m - bounds.getY());
        paintExport(g2, list, selectionOnly);
        g2.dispose();
        return img;
    }

    /**
     * Vector PDF of the blocks: shapes stay sharp at any zoom, and text is real
     * (selectable / searchable) text.
     *
     * @param bg      page background, or null for none (white paper)
     * @param fitA4   true = A4 page in the best orientation, scaled down to fit;
     *                false = page exactly the size of the blocks (1 px = 1 pt)
     */
    @SuppressWarnings("unchecked")
    public byte[] renderPdf(Color bg, boolean fitA4, boolean selectionOnly) throws java.io.IOException {
        Object[] sc = exportScope(selectionOnly);
        if (sc == null) {
            return null;
        }
        List<Block> list = (List<Block>) sc[0];
        Rectangle2D bounds = (Rectangle2D) sc[1];
        double m = 24;
        double cw = bounds.getWidth() + m * 2, ch = bounds.getHeight() + m * 2 + 6;
        double pw = cw, ph = ch, s = 1, ox = 0, oy = 0;
        if (fitA4) {
            boolean land = cw > ch;
            pw = land ? PdfWriter.A4_H : PdfWriter.A4_W;
            ph = land ? PdfWriter.A4_W : PdfWriter.A4_H;
            double pm = 20;
            s = Math.min(1.0, Math.min((pw - 2 * pm) / cw, (ph - 2 * pm) / ch));
            ox = (pw - cw * s) / 2;
            oy = pm;
        }
        PdfWriter pdf = new PdfWriter(pw, ph);
        if (bg != null) {
            pdf.fillRect(0, 0, pw, ph, bg);
        }
        PdfGraphics2D g2 = new PdfGraphics2D(pdf);
        g2.translate(ox, oy);
        g2.scale(s, s);
        g2.translate(m - bounds.getX(), m - bounds.getY());
        paintExport(g2, list, selectionOnly);
        g2.dispose();
        return pdf.toBytes();
    }

    private void drawNote(Graphics2D g2, Workspace.Note n, boolean sel) {
        g2.setColor(new Color(0, 0, 0, 60));
        g2.fillRoundRect(n.x + 3, n.y + 3, n.w, n.h, 8, 8);
        g2.setColor(new Color(0xfdf3d8));
        g2.fillRoundRect(n.x, n.y, n.w, n.h, 8, 8);
        g2.setColor(new Color(0xf2dfa6));
        g2.fillRoundRect(n.x, n.y, n.w, 16, 8, 8);
        g2.fillRect(n.x, n.y + 8, n.w, 8);
        g2.setColor(sel ? Theme.YELLOW : new Color(0xd9b96a));
        g2.setStroke(new BasicStroke(sel ? 2.2f : 1f));
        g2.drawRoundRect(n.x, n.y, n.w, n.h, 8, 8);
        // resize grip
        g2.setColor(new Color(0xc9a95a));
        for (int i = 0; i < 3; i++) {
            g2.drawLine(n.x + n.w - 4 - i * 4, n.y + n.h - 3, n.x + n.w - 3, n.y + n.h - 4 - i * 4);
        }
        Graphics2D gc = (Graphics2D) g2.create();
        gc.clipRect(n.x + 6, n.y + 18, n.w - 12, n.h - 22);
        gc.setFont(Theme.UI_FONT);
        gc.setColor(new Color(0x3b3226));
        int ty = n.y + 34;
        for (String line : BlockRenderer.wrap(n.text, n.w - 20)) {
            gc.setFont(Theme.fontFor(Theme.UI_FONT, line));
            gc.drawString(line, n.x + 10, ty);
            ty += 16;
        }
        gc.dispose();
    }

    private void drawOverlay(Graphics2D g2) {
        for (int id = OV_FIT; id <= OV_OUT; id++) {
            Rectangle r = overlayRect(id);
            g2.setColor(hoverOverlay == id ? Theme.SURFACE1 : Theme.alpha(Theme.SURFACE0, 220));
            g2.fillOval(r.x, r.y, r.width, r.height);
            g2.setColor(Theme.SURFACE2);
            g2.drawOval(r.x, r.y, r.width, r.height);
            String icon = id == OV_FIT ? "zoom_fit" : id == OV_IN ? "zoom_in" : "zoom_out";
            ImageIcon ic = Icons.get(icon);
            if (ic != null) {
                ic.paintIcon(this, g2, r.x + (r.width - ic.getIconWidth()) / 2, r.y + (r.height - ic.getIconHeight()) / 2);
            }
        }
        Rectangle t = overlayRect(OV_TRASH);
        boolean hot = overTrash || hoverOverlay == OV_TRASH;
        g2.setColor(overTrash ? new Color(243, 139, 168, 90) : hot ? Theme.SURFACE0 : Theme.alpha(Theme.SURFACE0, 160));
        g2.fillRoundRect(t.x, t.y, t.width, t.height, 12, 12);
        g2.setColor(overTrash ? Theme.RED : hot ? Theme.TEXT : Theme.OVERLAY);
        ToolboxPanel.drawTrashIcon(g2, t.x + t.width / 2, t.y + t.height / 2 - 2, overTrash ? 30 : 26);
        if (!ws.trash.isEmpty()) {
            g2.setColor(Theme.ACCENT);
            g2.fillOval(t.x + t.width - 14, t.y - 4, 18, 18);
            g2.setColor(Theme.CRUST);
            g2.setFont(Theme.UI_BOLD.deriveFont(10f));
            String n = String.valueOf(Math.min(99, ws.trash.size()));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(n, t.x + t.width - 5 - fm.stringWidth(n) / 2, t.y + 9);
        }
        g2.setColor(Theme.ink(80));
        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.drawString(String.format("%.0f%%", scale * 100), getWidth() - 60, getHeight() - 6);
    }

    // ── Minimap (bottom-left) ─────────────────────────────────────────────────
    private static final int MM_W = 180, MM_H = 120;

    /** Minimap box on screen, or null when hidden / nothing to show. */
    private Rectangle minimapRect() {
        if (!showMinimap || roots.isEmpty() || getHeight() < 300) {
            return null;
        }
        return new Rectangle(12, getHeight() - MM_H - 12, MM_W, MM_H);
    }

    /** World area the minimap shows: content plus the current view. */
    private Rectangle2D minimapWorld() {
        Rectangle2D c = contentBounds();
        Point2D.Double a = toCanvas(0, 0), b = toCanvas(getWidth(), getHeight());
        Rectangle2D view = new Rectangle2D.Double(a.x, a.y, b.x - a.x, b.y - a.y);
        Rectangle2D w = c == null ? view : c.createUnion(view);
        double pad = 20;
        return new Rectangle2D.Double(w.getX() - pad, w.getY() - pad, w.getWidth() + pad * 2, w.getHeight() + pad * 2);
    }

    private double[] minimapTransform(Rectangle r, Rectangle2D w) {
        double s = Math.min((r.width - 8) / w.getWidth(), (r.height - 8) / w.getHeight());
        double ox = r.x + (r.width - w.getWidth() * s) / 2 - w.getX() * s;
        double oy = r.y + (r.height - w.getHeight() * s) / 2 - w.getY() * s;
        return new double[]{s, ox, oy};
    }

    /** Centre the view on the minimap point. */
    private void minimapJump(Point p) {
        Rectangle r = minimapRect();
        if (r == null) {
            return;
        }
        double[] t = minimapTransform(r, minimapWorld());
        double wx = (p.x - t[1]) / t[0], wy = (p.y - t[2]) / t[0];
        translateX = getWidth() / 2.0 - wx * scale;
        translateY = getHeight() / 2.0 - wy * scale;
        fireView();
        repaint();
    }

    private void drawMinimap(Graphics2D g2) {
        Rectangle r = minimapRect();
        if (r == null) {
            return;
        }
        Rectangle2D w = minimapWorld();
        double[] t = minimapTransform(r, w);
        g2.setColor(Theme.alpha(Theme.MANTLE, 225));
        g2.fillRoundRect(r.x, r.y, r.width, r.height, 10, 10);
        g2.setColor(Theme.SURFACE1);
        g2.drawRoundRect(r.x, r.y, r.width, r.height, 10, 10);
        Shape oldClip = g2.getClip();
        g2.clipRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4);
        for (Workspace.Note n : ws.notes) {
            g2.setColor(new Color(0xf9e2af));
            g2.fill(new Rectangle2D.Double(t[1] + n.x * t[0], t[2] + n.y * t[0], n.w * t[0], n.h * t[0]));
        }
        for (Block root : roots) {
            for (Block b : root.visibleInStack()) {
                if (b.parentInput != null) {
                    continue;
                }
                g2.setColor(b.getColor());
                double bh = b.isContainer() && !b.collapsed ? b.height : b.totalHeight();
                g2.fill(new Rectangle2D.Double(t[1] + b.x * t[0], t[2] + b.y * t[0],
                        Math.max(2, b.width * t[0]), Math.max(1.5, bh * t[0])));
                if (b.isContainer() && !b.collapsed) { // left arm of C-blocks
                    g2.fill(new Rectangle2D.Double(t[1] + b.x * t[0], t[2] + b.y * t[0],
                            Math.max(1.5, Block.C_ARM * t[0]), b.totalHeight() * t[0]));
                }
            }
        }
        Point2D.Double a = toCanvas(0, 0), b = toCanvas(getWidth(), getHeight());
        g2.setColor(Theme.ACCENT);
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(new Rectangle2D.Double(t[1] + a.x * t[0], t[2] + a.y * t[0], (b.x - a.x) * t[0], (b.y - a.y) * t[0]));
        g2.setClip(oldClip);
    }

    private void drawGrid(Graphics2D g2) {
        double gs = gridSize * scale;
        if (gs < 6) {
            return;
        }
        double ox = ((translateX % gs) + gs) % gs;
        double oy = ((translateY % gs) + gs) % gs;
        if (gridStyle == GridStyle.LINES) {
            g2.setColor(Theme.ink(Theme.DARK ? 13 : 16));
            g2.setStroke(new BasicStroke(1f));
            for (double x = ox; x < getWidth(); x += gs) {
                g2.drawLine((int) x, 0, (int) x, getHeight());
            }
            for (double y = oy; y < getHeight(); y += gs) {
                g2.drawLine(0, (int) y, getWidth(), (int) y);
            }
        } else {
            g2.setColor(Theme.ink(Theme.DARK ? 30 : 38));
            int d = scale >= 1.5 ? 3 : 2;
            for (double x = ox; x < getWidth(); x += gs) {
                for (double y = oy; y < getHeight(); y += gs) {
                    g2.fillRect((int) x, (int) y, d, d);
                }
            }
        }
    }

    // ── Demo hooks (the promo video in test/blocklyswing/PromoPlay drives the app with these) ──
    /** A canvas point (block coordinates) on this component. */
    java.awt.Point demoToScreen(double cx, double cy) {
        return new java.awt.Point((int) Math.round(cx * scale + translateX), (int) Math.round(cy * scale + translateY));
    }

    double demoScale() {
        return scale;
    }
}
