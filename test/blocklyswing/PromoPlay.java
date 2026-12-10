/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.geom.GeneralPath;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JSpinner;
import javax.swing.KeyStroke;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/**
 * A promo / awareness video of BlocklySwing, played by the app itself, full
 * screen, to screen-record: real use of the app with big captions over it, from
 * a hook to an end card with the link and the sponsor. Two lengths: short
 * (about 50 seconds, for Reels, Shorts and status) and full (about 2 minutes).
 *
 * <p>
 * The words on screen are in promo.txt next to this file: edit them freely. Run
 * this file (NetBeans: right-click → Run File). Without arguments it asks for
 * the scenes, theme, pace and a wait on black (and remembers them); with
 * arguments: {@code PromoPlay [short|full] [dark|light] [wait seconds]}. Esc
 * stops it. Your own settings, blocks and sketches are never touched: it runs
 * with a temporary data folder, and compiling / uploading is only shown (no
 * board needed).
 */
public final class PromoPlay {

    // ---- the scenes, in the order they play
    static final String[] SCENES = {"hook", "build", "help", "upload", "examples", "hardware", "editor", "flow", "end"};
    static final String[] SCENE_NAMES = {"Opening question (\"What if you could...\")", "Build Blink from blocks, code appears",
        "A typo caught, fixed with one click", "Compile and upload with the progress bar", "File → Examples",
        "Quick cuts: motors, steppers, Bluetooth, OLED, eyes, Otto", "Make your own block in the Block Editor",
        "Flowchart, then Sinhala and Tamil", "End card: link and sponsor"};
    static final boolean[] FULL = {true, true, true, true, true, true, true, true, true};
    static final boolean[] SHORT = {true, true, false, true, true, true, false, false, true};

    static final class Options {

        boolean[] scenes = FULL.clone();
        boolean quick;            // the short version's quicker timings
        boolean dark = true;
        int wait = 5;
        double pace = 1.8;        // how fast the pointer works (1 = a person)
    }

    private final MainWindow mw;
    private final Map<String, String> text;
    private final Options opt;
    private final Stage stage;
    private javax.swing.Timer repaint;

    private PromoPlay(MainWindow mw, Map<String, String> text, Options opt) {
        this.mw = mw;
        this.text = text;
        this.opt = opt;
        this.stage = new Stage();
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0 && a[0].equals("lang")) {
            langMain(a);
            return;
        }
        File realHome = new File(System.getProperty("user.home"));
        Options o;
        if (a.length == 0 && !java.awt.GraphicsEnvironment.isHeadless()) {
            o = ask(realHome);
            if (o == null) {
                return;
            }
        } else {
            o = new Options();
            boolean full = !(a.length > 0 && a[0].equalsIgnoreCase("short"));
            o.scenes = (full ? FULL : SHORT).clone();
            o.quick = !full;
            o.pace = full ? 1.8 : 3.0;
            o.dark = !(a.length > 1 && a[1].equalsIgnoreCase("light"));
            o.wait = a.length > 2 ? Integer.parseInt(a[2]) : 5;
        }
        // a throw-away data folder: settings, your blocks and recent files stay as they are
        File data = new File(System.getProperty("java.io.tmpdir"), "blocklyswing-promo");
        deleteAll(data);
        data.mkdirs();
        System.setProperty("blocklyswing.data", data.getAbsolutePath());
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        AppData.prefs().putBoolean("darkTheme", o.dark);
        AppData.prefs().put("language", "en");
        AppData.prefs().putBoolean("showFlowchart", false);

        MainWindow.main(new String[0]);
        MainWindow w = null;
        for (int i = 0; i < 100 && w == null; i++) {
            Thread.sleep(100);
            for (Frame f : Frame.getFrames()) {
                if (f instanceof MainWindow && f.isShowing()) {
                    w = (MainWindow) f;
                }
            }
        }
        if (w == null) {
            throw new IllegalStateException("BlocklySwing didn't start");
        }
        Thread.sleep(800);
        final MainWindow fw = w;
        SwingUtilities.invokeAndWait(() -> fullScreen(fw));
        Thread.sleep(800);
        try {
            new PromoPlay(w, loadText(), o).play();
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1); // don't leave a black full-screen window behind
        }
    }

    /**
     * The app started in another language, full screen, with a caption: run as
     * a second process (the interface font is chosen at start-up for the
     * language). Arguments: lang code millis dark head sub example
     */
    private static void langMain(String[] a) throws Exception {
        File data = new File(System.getProperty("java.io.tmpdir"), "blocklyswing-promo-" + a[1]);
        deleteAll(data);
        data.mkdirs();
        System.setProperty("blocklyswing.data", data.getAbsolutePath());
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        boolean dark = Boolean.parseBoolean(a[3]);
        AppData.prefs().putBoolean("darkTheme", dark);
        AppData.prefs().put("language", a[1]);
        AppData.prefs().putBoolean("showFlowchart", false);
        Msg.load(a[1]);              // before the theme: its font is chosen for this language
        Theme.install(dark);
        Map<String, String> text = loadText();
        Stage st = new Stage();
        Stage.black = 1;
        Stage.arrowHidden = true;
        MainWindow w = call(() -> {
            MainWindow x = MainWindow.demoCreate();
            x.setUndecorated(true);
            x.setExtendedState(JFrame.MAXIMIZED_BOTH);
            st.install(x);           // the curtain is down before it shows
            x.setVisible(true);
            try {
                x.demoOpenExample(example(a[6]));
            } catch (Exception ignored) {
            }
            x.demoCanvas().zoomToFit();
            x.toFront();
            return x;
        });
        javax.swing.Timer tick = new javax.swing.Timer(16, e -> Stage.repaintAll());
        tick.start();
        Thread.sleep(700);
        fadeStatic(0, 350);
        // the caption comes from promo.txt by key (non-Latin text doesn't survive a command line)
        String head = text.get(a[4]), sub = text.get(a[5]);
        Stage.lowerHead = head == null || head.isEmpty() ? "English \u00b7 \u0dc3\u0dd2\u0d82\u0dc4\u0dbd \u00b7 \u0ba4\u0bae\u0bbf\u0bb4\u0bcd" : head;
        Stage.lowerSub = sub == null || sub.isEmpty() ? null : sub;
        Thread.sleep(Long.parseLong(a[2]));
        fadeStatic(1, 300);
        System.exit(0);
    }

    private static void fadeStatic(float to, long ms) throws Exception {
        float from = Stage.black;
        long start = System.currentTimeMillis();
        while (true) {
            double t = Math.min(1, (System.currentTimeMillis() - start) / (double) ms);
            Stage.black = (float) (from + (to - from) * t);
            if (t >= 1) {
                break;
            }
            Thread.sleep(12);
        }
    }

    private static void fullScreen(JFrame f) {
        f.dispose();
        f.setUndecorated(true);
        f.setExtendedState(JFrame.MAXIMIZED_BOTH);
        f.setVisible(true);
    }

    // ================================================================== start window
    /**
     * Preset or your own mix; theme, pace and a wait on black. Remembered for
     * next time.
     */
    private static Options ask(File realHome) {
        File memo = new File(realHome, ".blocklyswing-promo.properties");
        java.util.Properties last = new java.util.Properties();
        try (InputStream in = new java.io.FileInputStream(memo)) {
            last.load(in);
        } catch (Exception ignored) {
            // first time: the defaults
        }
        JComboBox<String> preset = new JComboBox<>(new String[]{"Full: about 2 minutes (YouTube, Facebook)",
            "Short: about 50 seconds (Reels, Shorts, status)", "My own mix (tick the scenes below)"});
        JCheckBox[] scene = new JCheckBox[SCENES.length];
        JPanel scenes = new JPanel(new GridLayout(0, 1, 0, 2));
        scenes.setBorder(BorderFactory.createTitledBorder("Scenes"));
        String ls = last.getProperty("scenes");
        for (int i = 0; i < SCENES.length; i++) {
            scene[i] = new JCheckBox(SCENE_NAMES[i], ls == null ? FULL[i] : ls.contains("," + SCENES[i] + ","));
            scenes.add(scene[i]);
        }
        boolean[] syncing = {false};
        preset.addActionListener(e -> {
            if (preset.getSelectedIndex() > 1) {
                return;
            }
            boolean[] pick = preset.getSelectedIndex() == 0 ? FULL : SHORT;
            syncing[0] = true;
            for (int i = 0; i < SCENES.length; i++) {
                scene[i].setSelected(pick[i]);
            }
            syncing[0] = false;
        });
        for (JCheckBox c : scene) {
            c.addActionListener(e -> {
                if (!syncing[0]) {
                    preset.setSelectedIndex(2);
                }
            });
        }
        int p0 = Integer.parseInt(last.getProperty("preset", "0"));
        boolean[] keep = new boolean[SCENES.length];
        for (int i = 0; i < SCENES.length; i++) {
            keep[i] = scene[i].isSelected();
        }
        preset.setSelectedIndex(p0);
        if (p0 == 2) {
            for (int i = 0; i < SCENES.length; i++) {
                scene[i].setSelected(keep[i]);
            }
        }
        JComboBox<String> theme = new JComboBox<>(new String[]{"dark", "light"});
        theme.setSelectedItem(last.getProperty("theme", "dark"));
        JCheckBox quick = new JCheckBox("Quick timings (like the short one)", Boolean.parseBoolean(last.getProperty("quick", "false")));
        JSpinner pace = new JSpinner(new SpinnerNumberModel(Double.parseDouble(last.getProperty("pace", "1.8")), 0.5, 6.0, 0.2));
        JSpinner wait = new JSpinner(new SpinnerNumberModel(Integer.parseInt(last.getProperty("wait", "5")), 0, 60, 1));
        preset.addActionListener(e -> {
            if (preset.getSelectedIndex() == 0) {
                quick.setSelected(false);
                pace.setValue(1.8);
            } else if (preset.getSelectedIndex() == 1) {
                quick.setSelected(true);
                pace.setValue(3.0);
            }
        });
        JPanel more = new JPanel(new GridLayout(0, 2, 8, 4));
        more.setBorder(BorderFactory.createTitledBorder("Look and timing"));
        more.add(new JLabel("Theme"));
        more.add(theme);
        more.add(new JLabel("Pointer pace (1 = a person)"));
        more.add(pace);
        more.add(new JLabel("Black screen before it starts (s)"));
        more.add(wait);
        more.add(quick);
        JPanel top = new JPanel(new java.awt.BorderLayout(8, 0));
        top.add(new JLabel("Video: "), java.awt.BorderLayout.WEST);
        top.add(preset, java.awt.BorderLayout.CENTER);
        JPanel root = new JPanel(new java.awt.BorderLayout(0, 10));
        root.add(top, java.awt.BorderLayout.NORTH);
        root.add(scenes, java.awt.BorderLayout.CENTER);
        JPanel bottom = new JPanel(new java.awt.BorderLayout(0, 6));
        bottom.add(more, java.awt.BorderLayout.CENTER);
        bottom.add(new JLabel("Start your recorder, then it fades in. Esc stops. The words are in promo.txt."),
                java.awt.BorderLayout.SOUTH);
        root.add(bottom, java.awt.BorderLayout.SOUTH);
        if (JOptionPane.showConfirmDialog(null, root, "BlocklySwing promo video", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return null;
        }
        Options o = new Options();
        StringBuilder sc = new StringBuilder(",");
        for (int i = 0; i < SCENES.length; i++) {
            o.scenes[i] = scene[i].isSelected();
            if (o.scenes[i]) {
                sc.append(SCENES[i]).append(',');
            }
        }
        o.quick = quick.isSelected();
        o.dark = "dark".equals(theme.getSelectedItem());
        o.wait = (Integer) wait.getValue();
        o.pace = ((Number) pace.getValue()).doubleValue();
        java.util.Properties p = new java.util.Properties();
        p.setProperty("preset", String.valueOf(preset.getSelectedIndex()));
        p.setProperty("scenes", sc.toString());
        p.setProperty("theme", o.dark ? "dark" : "light");
        p.setProperty("quick", String.valueOf(o.quick));
        p.setProperty("wait", String.valueOf(o.wait));
        p.setProperty("pace", String.valueOf(o.pace));
        try (java.io.OutputStream out = new java.io.FileOutputStream(memo)) {
            p.store(out, "BlocklySwing promo video: the last choices");
        } catch (Exception ignored) {
            // not remembered; no harm
        }
        return o;
    }

    /**
     * promo.txt: name = text (next to this class, or the built-in words if it
     * is missing).
     */
    private static Map<String, String> loadText() {
        Map<String, String> m = new HashMap<>();
        try (InputStream in = PromoPlay.class.getResourceAsStream("promo.txt")) {
            InputStream src = in;
            if (src == null) {
                File f = new File("test/blocklyswing/promo.txt");
                if (f.isFile()) {
                    src = new java.io.FileInputStream(f);
                }
            }
            if (src != null) {
                BufferedReader r = new BufferedReader(new InputStreamReader(src, StandardCharsets.UTF_8));
                for (String line; (line = r.readLine()) != null;) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq > 0) {
                        m.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                    }
                }
                if (src != in) {
                    src.close();
                }
            }
        } catch (Exception e) {
            System.out.println("PromoPlay: promo.txt not read (" + e + "), using the built-in words");
        }
        return m;
    }

    private String t(String key, String fallback) {
        String v = text.get(key);
        return v == null || v.isEmpty() ? fallback : v;
    }

    private boolean on(String scene) {
        return opt.scenes[Arrays.asList(SCENES).indexOf(scene)];
    }

    // ================================================================== the video
    private void play() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            stage.install(mw);
            mw.getRootPane().registerKeyboardAction(e -> System.exit(0), KeyStroke.getKeyStroke("ESCAPE"),
                    JComponent.WHEN_IN_FOCUSED_WINDOW);
            repaint = new javax.swing.Timer(16, e -> Stage.repaintAll());
            repaint.start();
        });
        Stage.black = 1;
        Stage.arrowHidden = true;
        Point c = center(mw.getContentPane());
        Stage.px = c.x;
        Stage.py = c.y;
        // something nice behind the opening titles
        ui(() -> {
            try {
                mw.demoOpenExample(example("08 NeoPixel/rainbow"));
            } catch (Exception ignored) {
            }
            mw.demoCanvas().zoomToFit();
        });
        sleep(opt.wait * 1000L);
        boolean full = !opt.quick;
        if (!on("hook")) {
            fade(0, 800);
        }

        if (on("hook")) {
            hook(full);
        }
        if (on("build")) {
            build(full);
        }
        if (on("help")) {
            help();
        }
        if (on("upload")) {
            upload(full);
        }
        if (on("examples")) {
            examples();
        }
        if (on("hardware")) {
            hardware(full);
        }
        if (on("editor")) {
            editor();
        }
        if (on("flow")) {
            flowAndLanguages();
        }
        if (on("end")) {
            endCard(full);
        } else {
            fade(1, 1200);
            sleep(1500);
        }
        System.exit(0);
    }

    /**
     * "What if you could program an Arduino… without typing code?" over the
     * app.
     */
    private void hook(boolean full) throws Exception {
        fade(0.82f, 1600);
        sleep(700);
        title(t("hook1", "What if you could program an Arduino..."));
        sleep(full ? 2600 : 2000);
        title(t("hook1", "What if you could program an Arduino..."), "*" + t("hook2", "...without typing a single line of code?"));
        sleep(full ? 3000 : 2200);
        title();
        sleep(150);
        title(t("blocks", "Snap blocks together!"));
        sleep(1600);
        title();
        sleep(300);
    }

    /**
     * Blink, block by block, dragged from the palette; the code writes itself.
     */
    private void build(boolean full) throws Exception {
        fade(1, 300);
        ui(() -> {
            mw.demoNewTab();
            mw.demoShowRight(false);
        });
        Map<String, Object> blink = json(example("01 Basics/blink"));
        int total = countBlocks(blink);
        ui(() -> mw.demoCanvas().loadWorkspace(WorkspaceIO.fromJson(MiniJson.write(partial(blink, 0)), defs())));
        fade(0, 400);
        Stage.arrowHidden = false;
        lower(t("build", "Drag blocks from the palette"), t("build2", "setup, loop, pins, delays: the same ideas as Arduino code"));
        for (int k = 1; k <= total; k++) {
            if (!full && k > 4) { // the short one: the rest drops in quickly
                final int kk = total;
                ui(() -> mw.demoCanvas().loadWorkspace(WorkspaceIO.fromJson(MiniJson.write(partial(blink, kk)), defs())));
                break;
            }
            dragIn(blink, k);
            if (k == 3) {
                lower(t("code", "The Arduino code writes itself"), t("code2", "On the right, always up to date: copy it or save the .ino"));
            }
        }
        sleep(full ? 2200 : 1400);
        lower(null, null);
    }

    /**
     * Fly block k (in order) from its palette entry to its place, then put it
     * there.
     */
    private void dragIn(Map<String, Object> full, int k) throws Exception {
        final String type = blockType(full, k);
        final Rectangle[] from = {null};
        final Point[] to = {null};
        final BufferedImage[] ghost = {null};
        ui(() -> {
            BlockCanvas cv = mw.demoCanvas();
            from[0] = mw.demoToolbox().demoFind(type);
            // where it lands: load it, read its place, and go back (all before the next paint)
            cv.loadWorkspace(WorkspaceIO.fromJson(MiniJson.write(partial(full, k)), defs()));
            Block b = nth(cv.getRoots(), k);
            if (b != null) {
                Point p = cv.demoToScreen(b.x - BlockShapes.TW, b.y);
                SwingUtilities.convertPointToScreen(p, cv);
                to[0] = p;
                ghost[0] = image(b, cv.demoScale());
            }
            cv.loadWorkspace(WorkspaceIO.fromJson(MiniJson.write(partial(full, k - 1)), defs()));
        });
        if (from[0] != null) {
            glideScreen(new Point(from[0].x + 30, from[0].y + from[0].height / 2));
            click();
        }
        Stage.ghost = ghost[0];
        Stage.ghostOffset = from[0] == null ? new Point(10, 10) : new Point(30, from[0].height / 2);
        if (to[0] != null) {
            glideScreen(new Point(to[0].x + Stage.ghostOffset.x, to[0].y + Stage.ghostOffset.y));
        }
        Stage.ghost = null;
        ui(() -> mw.demoCanvas().loadWorkspace(WorkspaceIO.fromJson(MiniJson.write(partial(full, k)), defs())));
        sleep(250);
    }

    /**
     * A typo in a variable name: the block says so, one click fixes it.
     */
    private void help() throws Exception {
        fade(1, 300);
        Map<String, Object> j = json(example("01 Basics/blink_without_delay"));
        String good = MiniJson.write(j);
        Map<String, Object> typo = MiniJson.obj(MiniJson.parse(good));
        misspell(typo.get("stacks"), "ledOn", "ledon");
        final String badJson = MiniJson.write(typo);
        ui(() -> {
            mw.demoCanvas().loadWorkspace(WorkspaceIO.fromJson(badJson, defs()));
            mw.demoCanvas().zoomToFit();
        });
        fade(0, 400);
        lower(t("help", "Mistakes are caught before you compile"), t("help2", "\"ledon\" isn't declared: did you mean \"ledOn\"?"));
        Block warned = null;
        for (Block b : mw.demoCanvas().allBlocks()) {
            if (!b.warnings.isEmpty() || !b.undeclared.isEmpty()) {
                warned = b;
            }
        }
        sleep(900);
        if (warned != null) {
            Point p = mw.demoCanvas().demoToScreen(warned.x + 20, warned.y + 10);
            SwingUtilities.convertPointToScreen(p, mw.demoCanvas());
            glideScreen(p);
            sleep(1400);
            click();
        }
        ui(() -> mw.demoCanvas().loadWorkspace(WorkspaceIO.fromJson(good, defs())));
        lower(t("fix", "Fixed with one click"), t("fix2", "Missing setup blocks and libraries get the same help"));
        sleep(2600);
        lower(null, null);
    }

    /**
     * Verify, then upload: the progress bar and the output, as with a real
     * board.
     */
    private void upload(boolean full) throws Exception {
        clear();
        ui(() -> mw.demoPort("COM5 (Arduino Uno)"));
        lower(t("upload", "One click to compile and upload"), t("upload2", "With a progress bar and clear messages"));
        AbstractButton verify = mw.demoButton("verify"), up = mw.demoButton("upload");
        glideTo(verify);
        click();
        ToolsPanel tools = call(() -> mw.demoTools());
        ui(tools::clearOutput);
        String[][] compile = {{"Detecting libraries used...", "15"}, {"Compiling sketch...", "45"}, {"Compiling core...", "75"},
        {"Linking everything together...", "92"}};
        for (String[] s : compile) {
            ui(() -> {
                tools.log(s[0], ToolsPanel.Kind.DIM);
                tools.progress(s[0], Integer.parseInt(s[1]));
            });
            sleep(full ? 700 : 450);
        }
        ui(() -> {
            tools.log("Sketch uses 924 bytes (2%) of program storage space. Maximum is 32256 bytes.", ToolsPanel.Kind.NORMAL);
            tools.log("Global variables use 9 bytes (0%) of dynamic memory, leaving 2039 bytes for local variables.", ToolsPanel.Kind.NORMAL);
            tools.log("Done compiling.", ToolsPanel.Kind.OK);
            tools.progressEnd("Done compiling", true);
        });
        sleep(full ? 1400 : 900);
        glideTo(up);
        click();
        ui(() -> tools.log("Uploading to COM5...", ToolsPanel.Kind.DIM));
        for (int pc = 0; pc <= 100; pc += full ? 4 : 10) {
            final int p = pc;
            ui(() -> tools.progress("Uploading…", p));
            sleep(70);
        }
        ui(() -> {
            tools.log("avrdude: 924 bytes of flash verified", ToolsPanel.Kind.NORMAL);
            tools.log("Done uploading.", ToolsPanel.Kind.OK);
            tools.progressEnd("Done uploading", true);
        });
        sleep(full ? 2200 : 1500);
        lower(null, null);
        ui(mw::demoHideTools);
    }

    /**
     * File → Examples → Motors → the robot car.
     */
    private void examples() throws Exception {
        clear();
        Stage.arrowHidden = false;
        lower(t("examples", "Ready-made examples for every block"), t("examples2", "Small, one idea each, in English, Sinhala and Tamil"));
        JMenuBar bar = mw.getJMenuBar();
        JMenu file = bar.getMenu(0);
        glideTo(file);
        click();
        JMenu ex = null;
        for (int i = 0; i < file.getItemCount(); i++) {
            JMenuItem it = file.getItem(i);
            if (it instanceof JMenu && it.getText().equals(Msg.t("m.examples", "Examples"))) {
                ex = (JMenu) it;
            }
        }
        final JMenu examples = ex;
        ui(() -> MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[]{bar, file, file.getPopupMenu()}));
        sleep(500);
        if (examples != null) {
            glideTo(examples);
            ui(() -> MenuSelectionManager.defaultManager().setSelectedPath(
                    new MenuElement[]{bar, file, file.getPopupMenu(), examples, examples.getPopupMenu()}));
            sleep(600);
            JMenu motors = null;
            for (int i = 0; i < examples.getItemCount(); i++) {
                JMenuItem it = examples.getItem(i);
                if (it instanceof JMenu && it.getText().contains(Examples.folderLabel("12 Motors"))) {
                    motors = (JMenu) it;
                }
            }
            if (motors != null) {
                final JMenu m = motors;
                glideTo(m);
                ui(() -> MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[]{bar, file, file.getPopupMenu(),
                    examples, examples.getPopupMenu(), m, m.getPopupMenu()}));
                sleep(600);
                JMenuItem car = m.getItemCount() > 2 ? m.getItem(2) : m.getItem(0);
                glideTo(car);
                sleep(400);
                click();
            }
        }
        ui(() -> MenuSelectionManager.defaultManager().clearSelectedPath());
        ui(() -> {
            try {
                mw.demoOpenExample(example("12 Motors/robot_car_dance"));
            } catch (Exception ignored) {
            }
            mw.demoCanvas().zoomToFit();
        });
        sleep(3200);
        lower(null, null);
    }

    /**
     * Quick cuts of the hardware the blocks cover.
     */
    private void hardware(boolean full) throws Exception {
        String[][] cuts = {
            {"13 Steppers/accel_28byj", "steppers", "Motors and steppers", "L298N, TB6612, DRV8833, A4988, AccelStepper"},
            {"14 Bluetooth/ble_rc_car", "bluetooth", "Bluetooth and WiFi", "HC-05, ESP32 Bluetooth and BLE, web pages"},
            {"19 OLED/oled_shapes", "displays", "Displays", "OLED, LCD, LED matrices, NeoPixels"},
            {"18 LED eyes/eyes_expressions", "eyes", "Robot eyes and sounds", "16x8 eyes, buzzer melodies, sound effects"},
            {"16 Otto/otto_moves", "otto", "Otto DIY robot", "Walk, dance, sing, LED mouth, calibration"}};
        Stage.arrowHidden = true;
        int n = 0;
        for (String[] c : cuts) {
            if (!full && n++ >= 3) {
                break;
            }
            fade(1, 220);
            ui(() -> {
                try {
                    mw.demoOpenExample(example(c[0]));
                } catch (Exception ignored) {
                }
                mw.demoCanvas().zoomToFit();
            });
            fade(0, 260);
            lower(t(c[1], c[2]), t(c[1] + "2", c[3]));
            sleep(full ? 2600 : 1900);
        }
        lower(null, null);
        Stage.arrowHidden = false;
    }

    /**
     * New block in the Block Editor: label and code typed in, saved, then in
     * the palette.
     */
    private void editor() throws Exception {
        fade(1, 300);
        ui(() -> {
            mw.demoNewTab();
            mw.demoCanvas().loadWorkspace(WorkspaceIO.fromJson(MiniJson.write(partial(jsonQuiet("01 Basics/blink"), 2)), defs()));
        });
        BlockEditor ed = call(() -> mw.demoBlockEditor());
        sleep(600);
        Stage editorStage = new Stage();
        ui(() -> {
            ed.setExtendedState(JFrame.MAXIMIZED_BOTH);
            editorStage.install(ed);
            ed.demoNew();
        });
        fade(0, 400);
        lower(t("editor", "Make your own blocks"), t("editor2", "Label, fields and code: no JSON, saved in your library"));
        sleep(600);
        type(ed.demoField("label"), "say hello {value} times", true);
        type(ed.demoField("id"), "say_hello", true);
        type(ed.demoField("code"), "for (int i = 0; i < {value}; i++) {\n  Serial.println(\"Hello!\");\n}", true);
        sleep(700);
        glideTo(ed.demoSaveButton());
        click();
        ui(() -> {
            ed.demoSave();
        });
        sleep(900);
        ui(() -> {
            ed.dispose();
            editorStage.uninstall();
        });
        Stage.layer = null;
        lower(t("editor3", "...and it's in the palette, ready to use"), null);
        Rectangle r = call(() -> mw.demoToolbox().demoFind("say_hello"));
        if (r != null) {
            glideScreen(new Point(r.x + 40, r.y + r.height / 2));
        }
        sleep(2400);
        lower(null, null);
    }

    /**
     * The flowchart of a sketch, then the same app in Sinhala and in Tamil.
     */
    private void flowAndLanguages() throws Exception {
        fade(1, 300);
        ui(() -> {
            try {
                mw.demoOpenExample(example("01 Basics/traffic_light"));
            } catch (Exception ignored) {
            }
            mw.demoCanvas().zoomToFit();
            mw.demoShowRight(true);
        });
        fade(0, 400);
        lower(t("flow", "Every sketch as a flowchart"), t("flow2", "Export it as an image or a PDF for your notes"));
        sleep(3200);
        lower(null, null);
        ui(() -> mw.demoShowRight(false));
        Stage.arrowHidden = true;
        String[][] langs = {{"si", "sinhala", "සිංහල"}, {"ta", "tamil", "தமிழ்"}};
        String java = new File(new File(System.getProperty("java.home"), "bin"), "java").getPath();
        for (String[] l : langs) {
            fade(1, 250);
            Process p = new ProcessBuilder(java, "-Dfile.encoding=UTF-8", "-cp", System.getProperty("java.class.path"),
                    PromoPlay.class.getName(), "lang", l[0], String.valueOf(2800), String.valueOf(opt.dark),
                    l[1], l[1] + "2", "08 NeoPixel/rainbow").inheritIO().start();
            p.waitFor();
        }
        fade(0, 300);
        Stage.arrowHidden = false;
    }

    /**
     * BlocklySwing, the promise, open source, the link, the sponsor.
     */
    private void endCard(boolean full) throws Exception {
        Stage.arrowHidden = true;
        lower(null, null);
        fade(0.88f, 600);
        sleep(500);
        title(t("end1", "BlocklySwing"), t("end2", "Arduino programming with blocks"));
        sleep(full ? 2200 : 1200);
        title(t("end1", "BlocklySwing"), t("end2", "Arduino programming with blocks"), t("end3", "*Free and open source"),
                t("end4", "github.com/stark9000/blocklyswing"));
        sleep(full ? 2800 : 1800);
        title(t("end1", "BlocklySwing"), t("end2", "Arduino programming with blocks"), t("end3", "*Free and open source"),
                t("end4", "github.com/stark9000/blocklyswing"), " ", t("end5", "*Sponsored by digimetz"), t("end6", "digimetz.com"));
        sleep(4500);
        fade(1, 1500);
        sleep(1800);
    }

    /**
     * Renames a variable in the first "if" condition that uses it (a made-up
     * typo).
     */
    @SuppressWarnings("unchecked")
    private static boolean misspell(Object o, String from, String to) {
        if (o instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) o;
            if ("if".equals(m.get("type")) && m.get("params") instanceof Map) {
                Map<String, Object> p = (Map<String, Object>) m.get("params");
                if (from.equals(p.get("condition"))) {
                    p.put("condition", to);
                    return true;
                }
            }
            for (Object v : m.values()) {
                if (misspell(v, from, to)) {
                    return true;
                }
            }
        } else if (o instanceof List) {
            for (Object v : (List<Object>) o) {
                if (misspell(v, from, to)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ================================================================== workspace steps
    private static Map<String, BlockDefinition> defs;

    private static Map<String, BlockDefinition> defs() {
        if (defs == null) {
            defs = new LinkedHashMap<>();
            for (List<BlockDefinition> l : BlockLoader.loadAll(BlockLoader.locateBlocksDir("blocks")).values()) {
                for (BlockDefinition d : l) {
                    defs.put(d.type, d);
                }
            }
        }
        return defs;
    }

    private static File example(String path) {
        return new File(BlockLoader.locateBlocksDir("examples"), path + ".bsw");
    }

    private static Map<String, Object> json(File f) throws Exception {
        return MiniJson.obj(MiniJson.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
    }

    private static Map<String, Object> jsonQuiet(String path) {
        try {
            return json(example(path));
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private static Map<String, Object> objOf(Object o) {
        Map<String, Object> m = o == null ? null : MiniJson.obj(o);
        return m == null ? new LinkedHashMap<String, Object>() : m;
    }

    private static List<Object> arrOf(Object o) {
        List<Object> l = o == null ? null : MiniJson.arr(o);
        return l == null ? new ArrayList<Object>() : l;
    }

    /**
     * How many blocks, counting in the order they are dragged in (stack by
     * stack, top to bottom, inner first).
     */
    private static int countBlocks(Map<String, Object> ws) {
        int[] n = {0};
        for (Object so : arrOf(ws.get("stacks"))) {
            n[0] += countChain(arrOf(MiniJson.obj(so).get("blocks")));
        }
        return n[0];
    }

    private static int countChain(List<Object> chain) {
        int n = 0;
        for (Object bo : chain) {
            Map<String, Object> b = MiniJson.obj(bo);
            n++;
            for (Object in : objOf(b.get("inputs")).values()) {
                n += countChain(arrOf(in));
            }
            for (Object sl : objOf(b.get("slots")).values()) {
                n += countChain(arrOf(sl));
            }
        }
        return n;
    }

    /**
     * The workspace with only its first k blocks (same order as countBlocks).
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> partial(Map<String, Object> ws, int k) {
        Map<String, Object> out = new LinkedHashMap<>(ws);
        out.remove("sig");
        out.remove("example");
        List<Object> stacks = new ArrayList<>();
        int[] left = {k};
        for (Object so : arrOf(ws.get("stacks"))) {
            if (left[0] <= 0) {
                break;
            }
            Map<String, Object> s = new LinkedHashMap<>(MiniJson.obj(so));
            s.put("blocks", cut(arrOf(s.get("blocks")), left));
            stacks.add(s);
        }
        out.put("stacks", stacks);
        return out;
    }

    private static List<Object> cut(List<Object> chain, int[] left) {
        List<Object> out = new ArrayList<>();
        for (Object bo : chain) {
            if (left[0] <= 0) {
                break;
            }
            left[0]--;
            Map<String, Object> b = new LinkedHashMap<>(MiniJson.obj(bo));
            for (String part : new String[]{"inputs", "slots"}) {
                if (b.get(part) != null) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (Map.Entry<String, Object> e : objOf(b.get(part)).entrySet()) {
                        List<Object> c = cut(arrOf(e.getValue()), left);
                        if (!c.isEmpty()) {
                            m.put(e.getKey(), c);
                        }
                    }
                    b.put(part, m);
                }
            }
            out.add(b);
        }
        return out;
    }

    /**
     * The type of block number k.
     */
    private static String blockType(Map<String, Object> ws, int k) {
        List<String> order = new ArrayList<>();
        for (Object so : arrOf(ws.get("stacks"))) {
            types(arrOf(MiniJson.obj(so).get("blocks")), order);
        }
        return k >= 1 && k <= order.size() ? order.get(k - 1) : "";
    }

    private static void types(List<Object> chain, List<String> out) {
        for (Object bo : chain) {
            Map<String, Object> b = MiniJson.obj(bo);
            out.add(MiniJson.str(b, "type", ""));
            for (Object in : objOf(b.get("inputs")).values()) {
                types(arrOf(in), out);
            }
            for (Object sl : objOf(b.get("slots")).values()) {
                types(arrOf(sl), out);
            }
        }
    }

    /**
     * Block number k on the canvas (the same order).
     */
    private static Block nth(List<Block> roots, int k) {
        List<Block> order = new ArrayList<>();
        for (Block r : roots) {
            walk(r, order);
        }
        return k >= 1 && k <= order.size() ? order.get(k - 1) : null;
    }

    private static void walk(Block b, List<Block> out) {
        for (Block x = b; x != null; x = x.next) {
            out.add(x);
            for (Block in : x.inputs.values()) {
                if (in != null) {
                    walk(in, out);
                }
            }
            for (Block s : x.stmts.values()) {
                if (s != null) {
                    walk(s, out);
                }
            }
        }
    }

    /**
     * A picture of one block (without the ones under it), at the canvas zoom.
     */
    private static BufferedImage image(Block b, double scale) {
        Block copy = b.copy(false);
        copy.x = (int) BlockShapes.TW + 4;
        copy.y = 4;
        copy.layout();
        int w = (int) Math.ceil((copy.width + BlockShapes.TW + 12) * scale), h = (int) Math.ceil((copy.stackHeight() + 12) * scale);
        BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.scale(scale, scale);
        BlockRenderer.drawStack(g2, copy, true, null, null);
        g2.dispose();
        return img;
    }

    // ================================================================== pointer and captions
    private double speed() {
        return opt.pace;
    }

    /**
     * Moves the pointer to a component's middle.
     */
    private void glideTo(Component c) throws Exception {
        Point p = call(() -> {
            Point q = new Point(c.getWidth() / 2, c.getHeight() / 2);
            SwingUtilities.convertPointToScreen(q, c);
            return q;
        });
        glideScreen(p);
    }

    /**
     * Moves the pointer to a point on the screen, easing in and out.
     */
    private void glideScreen(Point to) throws Exception {
        double x0 = Stage.px, y0 = Stage.py, dist = Math.hypot(to.x - x0, to.y - y0);
        long ms = (long) Math.max(250, Math.min(1400, (250 + dist * 1.3) / speed()));
        long start = System.currentTimeMillis();
        while (true) {
            double t = Math.min(1, (System.currentTimeMillis() - start) / (double) ms);
            double e = t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
            Stage.px = x0 + (to.x - x0) * e;
            Stage.py = y0 + (to.y - y0) * e;
            if (t >= 1) {
                break;
            }
            Thread.sleep(12);
        }
        sleep(120);
    }

    private void click() throws Exception {
        Stage.clickAt = System.currentTimeMillis();
        sleep(220);
    }

    /**
     * Types into a text field the way a person would.
     */
    private void type(JTextComponent f, String s, boolean glide) throws Exception {
        if (glide) {
            glideTo(f);
            click();
        }
        ui(() -> {
            f.requestFocusInWindow();
            f.setText("");
        });
        for (int i = 1; i <= s.length(); i++) {
            final String part = s.substring(0, i);
            ui(() -> f.setText(part));
            Thread.sleep((long) (55 / Math.max(0.5, speed() / 1.8)));
        }
        sleep(250);
    }

    private void title(String... lines) {
        Stage.title = lines == null || lines.length == 0 ? null : lines;
    }

    private void lower(String head, String sub) {
        Stage.lowerHead = head;
        Stage.lowerSub = sub;
    }

    /**
     * Fades the black curtain to this much (0 = none, 1 = all black).
     */
    private void fade(float to, long ms) throws Exception {
        float from = Stage.black;
        long start = System.currentTimeMillis();
        while (true) {
            double t = ms <= 0 ? 1 : Math.min(1, (System.currentTimeMillis() - start) / (double) ms);
            Stage.black = (float) (from + (to - from) * t);
            if (t >= 1) {
                break;
            }
            Thread.sleep(12);
        }
    }

    /**
     * Lifts what is left of the curtain (after the opening titles).
     */
    private void clear() throws Exception {
        title();
        if (Stage.black > 0.01f) {
            fade(0, 400);
        }
    }

    private static Point center(Component c) {
        Point p = new Point(c.getWidth() / 2, c.getHeight() / 2);
        SwingUtilities.convertPointToScreen(p, c);
        return p;
    }

    private static void sleep(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }

    private interface Job<T> {

        T get() throws Exception;
    }

    /**
     * Runs on the Swing thread and waits for it.
     */
    private static <T> T call(Job<T> job) throws Exception {
        Object[] out = {null};
        Exception[] err = {null};
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = job.get();
            } catch (Exception e) {
                err[0] = e;
            }
        });
        if (err[0] != null) {
            throw err[0];
        }
        @SuppressWarnings("unchecked")
        T t = (T) out[0];
        return t;
    }

    private static void ui(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    static void deleteAll(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteAll(k);
            }
        }
        f.delete();
    }

    /**
     * Drawn over a window (its glass pane): the black curtain, the titles, the
     * caption at the bottom, a block being dragged, and the pointer. The state
     * is shared, so the pointer moves on whichever window is in front.
     */
    static final class Stage extends JComponent {

        static volatile double px, py;
        static volatile float black;
        static volatile boolean arrowHidden;
        static volatile String[] title;
        static volatile String lowerHead, lowerSub;
        static volatile BufferedImage ghost;
        static volatile Point ghostOffset = new Point();
        static volatile long clickAt;
        /**
         * The stage in front (the last installed); only it draws the pointer
         * and captions.
         */
        static volatile Stage layer;
        private static final List<Stage> all = new ArrayList<>();
        private JRootPane root;

        static void repaintAll() {
            for (Stage s : new ArrayList<>(all)) {
                s.repaint();
            }
        }

        void install(java.awt.Window w) {
            root = ((javax.swing.RootPaneContainer) w).getRootPane();
            root.setGlassPane(this);
            setOpaque(false);
            setVisible(true);
            Cursor none = Toolkit.getDefaultToolkit().createCustomCursor(
                    new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), new Point(0, 0), "none");
            w.setCursor(none);
            setCursor(none);
            all.add(this);
            layer = this;
        }

        void uninstall() {
            all.remove(this);
            setVisible(false);
            if (layer == this) {
                layer = all.isEmpty() ? null : all.get(all.size() - 1);
            }
        }

        private boolean front() {
            Stage l = layer;
            return l == this || (l == null && !all.isEmpty() && all.get(0) == this);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean front = front();
            Point p = new Point((int) px, (int) py);
            if (isShowing()) {
                SwingUtilities.convertPointFromScreen(p, this);
            }
            if (front && ghost != null) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.92f));
                g2.drawImage(ghost, p.x - ghostOffset.x, p.y - ghostOffset.y, null);
                g2.setComposite(AlphaComposite.SrcOver);
            }
            if (black > 0.001f) {
                g2.setColor(new Color(0, 0, 0, Math.min(255, Math.round(black * 255))));
                g2.fillRect(0, 0, w, h);
            }
            if (front && title != null) {
                drawTitle(g2, title, w, h);
            }
            if (front && lowerHead != null) {
                drawLower(g2, lowerHead, lowerSub, w, h);
            }
            if (front && !arrowHidden) {
                long since = System.currentTimeMillis() - clickAt;
                if (since < 450) {
                    float k = since / 450f;
                    int r = (int) (8 + 26 * k);
                    g2.setColor(new Color(255, 255, 255, (int) (200 * (1 - k))));
                    g2.setStroke(new BasicStroke(3f));
                    g2.drawOval(p.x - r, p.y - r, 2 * r, 2 * r);
                }
                drawArrow(g2, p.x, p.y);
            }
            g2.dispose();
        }

        private static void drawArrow(Graphics2D g2, int x, int y) {
            GeneralPath a = new GeneralPath();
            a.moveTo(0, 0);
            a.lineTo(0, 26);
            a.lineTo(7, 20);
            a.lineTo(12, 31);
            a.lineTo(17, 29);
            a.lineTo(12, 18);
            a.lineTo(21, 18);
            a.closePath();
            Graphics2D g = (Graphics2D) g2.create();
            g.translate(x, y);
            g.setColor(new Color(0, 0, 0, 80));
            g.translate(2, 2);
            g.fill(a);
            g.translate(-2, -2);
            g.setColor(Color.WHITE);
            g.fill(a);
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(a);
            g.dispose();
        }

        /**
         * Big centred lines; a line starting with * is the accent colour.
         */
        private static void drawTitle(Graphics2D g2, String[] lines, int w, int h) {
            Font big = Theme.UI_BOLD.deriveFont(Math.max(30f, h / 17f)), mid = Theme.UI_FONT.deriveFont(Math.max(22f, h / 28f));
            int total = 0;
            for (int i = 0; i < lines.length; i++) {
                total += (i == 0 ? g2.getFontMetrics(big) : g2.getFontMetrics(mid)).getHeight() + 6;
            }
            int y = (h - total) / 2;
            for (int i = 0; i < lines.length; i++) {
                String s = lines[i];
                boolean accent = s.startsWith("*");
                if (accent) {
                    s = s.substring(1);
                }
                Font f = Theme.fontFor(i == 0 ? big : mid, s);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                y += fm.getAscent();
                g2.setColor(new Color(0, 0, 0, 140));
                g2.drawString(s, (w - fm.stringWidth(s)) / 2 + 2, y + 2);
                g2.setColor(accent ? Theme.YELLOW : Color.WHITE);
                g2.drawString(s, (w - fm.stringWidth(s)) / 2, y);
                y += fm.getDescent() + 6;
            }
        }

        /**
         * The caption at the bottom: a head line and a smaller line under it.
         */
        private static void drawLower(Graphics2D g2, String head, String sub, int w, int h) {
            Font hf = Theme.fontFor(Theme.UI_BOLD.deriveFont(Math.max(24f, h / 30f)), head);
            Font sf = sub == null ? null : Theme.fontFor(Theme.UI_FONT.deriveFont(Math.max(16f, h / 48f)), sub);
            FontMetrics hm = g2.getFontMetrics(hf), sm = sf == null ? null : g2.getFontMetrics(sf);
            int bw = Math.max(hm.stringWidth(head), sm == null ? 0 : sm.stringWidth(sub)) + 60;
            int bh = hm.getHeight() + (sm == null ? 0 : sm.getHeight() + 4) + 28;
            int bx = (w - bw) / 2, by = h - bh - h / 12;
            g2.setColor(new Color(17, 17, 27, 225));
            g2.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 22, 22));
            g2.setColor(Theme.ACCENT);
            g2.fillRoundRect(bx + 18, by + 12, 5, bh - 24, 4, 4);
            g2.setFont(hf);
            g2.setColor(Color.WHITE);
            int y = by + 14 + hm.getAscent();
            g2.drawString(head, bx + 34, y);
            if (sub != null) {
                g2.setFont(sf);
                g2.setColor(new Color(205, 214, 244));
                g2.drawString(sub, bx + 34, y + hm.getDescent() + 4 + sm.getAscent());
            }
        }
    }
}
