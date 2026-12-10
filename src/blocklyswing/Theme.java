/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.InsetsUIResource;
import javax.swing.plaf.basic.BasicArrowButton;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.*;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Hand-made dark theme on top of the JDK's Metal look-and-feel.
 * No external libraries and no Nimbus: a custom MetalTheme for colours/fonts,
 * a set of UIManager defaults, and three small flat UI delegates
 * (buttons, scroll bars, combo boxes).
 *
 * Call {@link #install()} once, before any Swing component is created.
 */
public final class Theme {

    // ── Palette (set by install(); dark = Catppuccin Mocha, light = Latte) ──
    public static boolean DARK = true;
    public static Color CRUST, MANTLE, BASE, SURFACE0, SURFACE1, SURFACE2, OVERLAY, SUBTEXT, TEXT,
            ACCENT, BLUE, GREEN, YELLOW, RED, SELECTION,
            /** Text selection: strong blue with white text, readable in both themes. */
            SEL_BG, SEL_FG,
            /** Code panel background and the band behind the selected block's code. */
            CODE_BG, CODE_HL, CODE_HL_BAR;

    static {
        applyPalette(true);
    }

    public static void applyPalette(boolean dark) {
        DARK = dark;
        if (dark) {
            CRUST = new Color(0x11111b); MANTLE = new Color(0x181825); BASE = new Color(0x1e1e2e);
            SURFACE0 = new Color(0x313244); SURFACE1 = new Color(0x45475a); SURFACE2 = new Color(0x585b70);
            OVERLAY = new Color(0x7f849c); SUBTEXT = new Color(0xa6adc8); TEXT = new Color(0xcdd6f4);
            ACCENT = new Color(0xcba6f7); BLUE = new Color(0x89b4fa); GREEN = new Color(0xa6e3a1);
            YELLOW = new Color(0xf9e2af); RED = new Color(0xf38ba8); SELECTION = new Color(0x45475a);
            SEL_BG = new Color(0x2563eb); SEL_FG = Color.WHITE;
            CODE_BG = CRUST; CODE_HL = new Color(0x313a60); CODE_HL_BAR = new Color(0x89b4fa);
        } else {
            CRUST = new Color(0xdce0e8); MANTLE = new Color(0xe6e9ef); BASE = new Color(0xeff1f5);
            SURFACE0 = new Color(0xccd0da); SURFACE1 = new Color(0xbcc0cc); SURFACE2 = new Color(0xacb0be);
            OVERLAY = new Color(0x7c7f93); SUBTEXT = new Color(0x5c5f77); TEXT = new Color(0x4c4f69);
            ACCENT = new Color(0x8839ef); BLUE = new Color(0x1e66f5); GREEN = new Color(0x40a02b);
            YELLOW = new Color(0xdf8e1d); RED = new Color(0xd20f39); SELECTION = new Color(0xbcc0cc);
            SEL_BG = new Color(0x2563eb); SEL_FG = Color.WHITE;
            CODE_BG = new Color(0xfafbfc); CODE_HL = new Color(0xc9d8fb); CODE_HL_BAR = new Color(0x1e66f5);
        }
    }

    /** Foreground "ink" at the given alpha: white on dark, black on light. */
    public static Color ink(int alpha) {
        return DARK ? new Color(255, 255, 255, alpha) : new Color(0, 0, 0, Math.min(255, alpha));
    }

    public static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    public static final Font UI_FONT   = pickFont(Font.PLAIN, 12);
    public static final Font UI_BOLD   = UI_FONT.deriveFont(Font.BOLD);
    public static final Font MONO_FONT = pickMono(13);

    private Theme() {
    }

    // ── Font fallback for Sinhala, Tamil and other scripts ──────────────────
    /** Font fallback tables (in a holder class so they exist before UI_FONT is built). */
    private static final class Fallback {
        /** Fonts tried first when the normal font can't show some text. */
        static final String[] SCRIPT_FONTS = {
            "Nirmala UI", "Iskoola Pota", "Latha", "Vijaya", "Noto Sans Sinhala", "Noto Sans Tamil",
            "Noto Sans", "Lohit Tamil", "LKLUG", "Arial Unicode MS", "Segoe UI Symbol", "DejaVu Sans"};
        static final java.util.Map<String, String> MAP = new java.util.HashMap<>();
    }

    /**
     * {@code base}, or a font of the same style and size that can show every
     * character of {@code text}. Java 8 doesn't fall back by itself for named
     * fonts, so Sinhala/Tamil would otherwise show as boxes.
     */
    public static Font fontFor(Font base, String text) {
        if (text == null || text.isEmpty() || base.canDisplayUpTo(text) == -1) {
            return base;
        }
        // key = the set of scripts that need covering
        java.util.TreeSet<String> scripts = new java.util.TreeSet<>();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (!base.canDisplay(cp)) {
                scripts.add(Character.UnicodeScript.of(cp).name());
            }
            i += Character.charCount(cp);
        }
        String key = scripts.toString();
        String fam;
        synchronized (Fallback.MAP) {
            if (!Fallback.MAP.containsKey(key)) {
                Fallback.MAP.put(key, findFamily(text));
            }
            fam = Fallback.MAP.get(key);
        }
        return fam == null ? base : new Font(fam, base.getStyle(), base.getSize()).deriveFont(base.getSize2D());
    }

    private static String findFamily(String text) {
        Set<String> fams = availableFamilies();
        String best = null;
        int bestReach = -2;
        java.util.List<String> order = new java.util.ArrayList<>(Arrays.asList(Fallback.SCRIPT_FONTS));
        order.add(Font.SANS_SERIF);
        order.addAll(fams);
        for (String f : order) {
            if (!f.equals(Font.SANS_SERIF) && !fams.contains(f)) {
                continue;
            }
            int reach = new Font(f, Font.PLAIN, 12).canDisplayUpTo(text);
            if (reach == -1) {
                return f;
            }
            if (reach > bestReach) {
                bestReach = reach;
                best = f;
            }
        }
        return best;
    }

    private static Font pickFont(int style, int size) {
        Font f = pickLatinFont(style, size);
        // Sinhala / Tamil UI: a font that covers the script, one point larger for legibility
        String sample = "si".equals(Msg.language()) ? "\u0d85\u0dc3\u0dca" : "ta".equals(Msg.language()) ? "\u0b85\u0bb8\u0bcd" : null;
        if (sample != null) {
            Font g = fontFor(f, sample);
            return g.deriveFont(style, size + 1f);
        }
        return f;
    }

    private static Font pickLatinFont(int style, int size) {
        Set<String> fams = availableFamilies();
        for (String f : new String[]{"Segoe UI", "Inter", "Ubuntu", "Noto Sans", "DejaVu Sans"}) {
            if (fams.contains(f)) {
                return new Font(f, style, size);
            }
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    private static Font pickMono(int size) {
        Set<String> fams = availableFamilies();
        for (String f : new String[]{"Consolas", "JetBrains Mono", "Cascadia Mono", "DejaVu Sans Mono"}) {
            if (fams.contains(f)) {
                return new Font(f, Font.PLAIN, size);
            }
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, size);
    }

    private static Set<String> availableFamilies() {
        try {
            return new HashSet<>(Arrays.asList(GraphicsEnvironment
                    .getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        } catch (Throwable t) {
            return new HashSet<>();
        }
    }

    // ── Install ──────────────────────────────────────────────────────────────
    public static void install() {
        install(DARK);
    }

    public static void install(boolean dark) {
        applyPalette(dark);
        try {
            MetalLookAndFeel.setCurrentTheme(new DarkMetalTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (UnsupportedLookAndFeelException e) {
            return;
        }
        UIDefaults d = UIManager.getDefaults();
        ColorUIResource bg = res(BASE), panel = res(MANTLE), field = res(SURFACE0),
                fg = res(TEXT), sel = res(SELECTION), border = res(SURFACE2), muted = res(OVERLAY);
        FontUIResource font = new FontUIResource(UI_FONT);

        // Flat custom delegates
        put(d, "ButtonUI", FlatButtonUI.class);
        put(d, "ScrollBarUI", FlatScrollBarUI.class);
        put(d, "ComboBoxUI", FlatComboBoxUI.class);

        for (String k : new String[]{"Button.gradient", "ToggleButton.gradient", "ScrollBar.gradient",
                "MenuBar.gradient", "CheckBox.gradient", "RadioButton.gradient",
                "CheckBoxMenuItem.gradient", "RadioButtonMenuItem.gradient", "Slider.gradient"}) {
            d.put(k, null);
        }

        for (String k : new String[]{"Panel", "OptionPane", "Viewport", "ScrollPane", "SplitPane",
                "TabbedPane", "ToolBar", "Label", "CheckBox", "RadioButton", "Slider", "Spinner",
                "ColorChooser", "FileChooser", "RootPane"}) {
            d.put(k + ".background", bg);
            d.put(k + ".foreground", fg);
            d.put(k + ".font", font);
        }
        d.put("OptionPane.messageForeground", fg);
        d.put("ToolBar.background", res(CRUST));
        d.put("ToolBar.border", new BorderUIResource(new EmptyBorder(0, 0, 0, 0)));

        for (String k : new String[]{"TextField", "FormattedTextField", "PasswordField", "TextArea",
                "TextPane", "EditorPane", "Spinner"}) {
            d.put(k + ".background", field);
            d.put(k + ".foreground", fg);
            d.put(k + ".caretForeground", fg);
            d.put(k + ".selectionBackground", res(SEL_BG));
            d.put(k + ".selectionForeground", res(SEL_FG));
            d.put(k + ".inactiveForeground", muted);
            d.put(k + ".inactiveBackground", field);
            d.put(k + ".font", font);
        }
        Border fieldBorder = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(SURFACE2), new EmptyBorder(4, 6, 4, 6));
        d.put("TextField.border", new BorderUIResource(fieldBorder));
        d.put("FormattedTextField.border", new BorderUIResource(fieldBorder));
        d.put("PasswordField.border", new BorderUIResource(fieldBorder));

        for (String k : new String[]{"List", "Table", "Tree", "ComboBox"}) {
            d.put(k + ".background", field);
            d.put(k + ".foreground", fg);
            d.put(k + ".selectionBackground", res(SEL_BG));
            d.put(k + ".selectionForeground", res(SEL_FG));
            d.put(k + ".font", font);
        }
        d.put("Tree.selectionBorderColor", res(SEL_BG));
        d.put("ComboBox.buttonBackground", field);
        d.put("ComboBox.disabledBackground", panel);
        d.put("ComboBox.disabledForeground", muted);
        d.put("Table.gridColor", border);
        d.put("Table.focusCellHighlightBorder", new BorderUIResource(new EmptyBorder(1, 1, 1, 1)));
        d.put("TableHeader.background", panel);
        d.put("TableHeader.foreground", fg);
        d.put("TableHeader.cellBorder", new BorderUIResource(
                BorderFactory.createMatteBorder(0, 0, 1, 1, SURFACE2)));
        d.put("Tree.textBackground", field);
        d.put("Tree.textForeground", fg);
        d.put("Tree.hash", border);
        d.put("FileChooser.listViewBackground", field);

        for (String k : new String[]{"MenuBar", "Menu", "MenuItem", "PopupMenu", "CheckBoxMenuItem",
                "RadioButtonMenuItem"}) {
            d.put(k + ".background", res(CRUST));
            d.put(k + ".foreground", fg);
            d.put(k + ".selectionBackground", res(DARK ? SURFACE1 : SURFACE0));
            d.put(k + ".selectionForeground", fg);
            d.put(k + ".acceleratorForeground", muted);
            d.put(k + ".acceleratorSelectionForeground", fg);
            d.put(k + ".disabledForeground", muted);
            d.put(k + ".font", font);
            d.put(k + ".acceleratorFont", font);
        }
        d.put("MenuBar.border", new BorderUIResource(BorderFactory.createMatteBorder(0, 0, 1, 0, SURFACE0)));
        d.put("PopupMenu.border", new BorderUIResource(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(SURFACE2), new EmptyBorder(4, 0, 4, 0))));
        d.put("MenuItem.border", new BorderUIResource(new EmptyBorder(5, 10, 5, 14)));
        d.put("Menu.border", new BorderUIResource(new EmptyBorder(4, 8, 4, 8)));
        d.put("CheckBoxMenuItem.border", new BorderUIResource(new EmptyBorder(5, 10, 5, 14)));
        d.put("RadioButtonMenuItem.border", new BorderUIResource(new EmptyBorder(5, 10, 5, 14)));
        d.put("Separator.foreground", border);
        d.put("Separator.background", res(CRUST));
        d.put("PopupMenuSeparator.foreground", border);
        d.put("PopupMenuSeparator.background", res(CRUST));

        d.put("Button.background", field);
        d.put("Button.foreground", fg);
        d.put("Button.font", font);
        d.put("Button.border", new BorderUIResource(new EmptyBorder(6, 14, 6, 14)));
        d.put("Button.margin", new InsetsUIResource(6, 14, 6, 14));
        d.put("Button.select", res(SURFACE2));
        d.put("Button.focus", res(ACCENT));
        d.put("ToggleButton.background", field);
        d.put("ToggleButton.foreground", fg);

        d.put("ScrollBar.width", 10);
        d.put("ScrollBar.background", bg);
        d.put("ScrollBar.track", bg);
        d.put("ScrollBar.thumb", res(SURFACE1));
        d.put("ScrollPane.border", new BorderUIResource(new EmptyBorder(0, 0, 0, 0)));

        d.put("ToolTip.background", res(CRUST));
        d.put("ToolTip.foreground", fg);
        d.put("ToolTip.font", font);
        d.put("ToolTip.border", new BorderUIResource(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(SURFACE2), new EmptyBorder(5, 8, 5, 8))));

        d.put("SplitPane.dividerSize", 5);
        d.put("SplitPane.border", new BorderUIResource(new EmptyBorder(0, 0, 0, 0)));
        d.put("TitledBorder.titleColor", fg);
        d.put("TabbedPane.selected", field);
        d.put("ProgressBar.foreground", res(ACCENT));
        d.put("ProgressBar.background", field);
    }

    private static ColorUIResource res(Color c) {
        return new ColorUIResource(c);
    }

    private static void put(UIDefaults d, String key, Class<?> ui) {
        d.put(key, ui.getName());
        d.put(ui.getName(), ui);
    }

    /** Metal reads most of its colours from the current MetalTheme. */
    static final class DarkMetalTheme extends DefaultMetalTheme {
        public String getName()                     { return "BlocklySwing"; }
        protected ColorUIResource getPrimary1()     { return res(ACCENT); }
        protected ColorUIResource getPrimary2()     { return res(SURFACE2); }
        protected ColorUIResource getPrimary3()     { return res(SURFACE1); }
        protected ColorUIResource getSecondary1()   { return res(SURFACE2); }
        protected ColorUIResource getSecondary2()   { return res(SURFACE0); }
        protected ColorUIResource getSecondary3()   { return res(BASE); }
        protected ColorUIResource getBlack()        { return res(TEXT); }
        protected ColorUIResource getWhite()        { return res(SURFACE0); }
        public ColorUIResource getWindowBackground(){ return res(BASE); }
        public ColorUIResource getControlTextColor(){ return res(TEXT); }
        public ColorUIResource getSystemTextColor() { return res(TEXT); }
        public ColorUIResource getUserTextColor()   { return res(TEXT); }
        public ColorUIResource getMenuForeground()  { return res(TEXT); }
        public ColorUIResource getInactiveControlTextColor() { return res(OVERLAY); }
        public ColorUIResource getInactiveSystemTextColor()  { return res(OVERLAY); }
        public ColorUIResource getMenuDisabledForeground()   { return res(OVERLAY); }
        public ColorUIResource getFocusColor()      { return res(ACCENT); }
        public FontUIResource getControlTextFont()  { return new FontUIResource(UI_FONT); }
        public FontUIResource getMenuTextFont()     { return new FontUIResource(UI_FONT); }
        public FontUIResource getSystemTextFont()   { return new FontUIResource(UI_FONT); }
        public FontUIResource getUserTextFont()     { return new FontUIResource(UI_FONT); }
        public FontUIResource getWindowTitleFont()  { return new FontUIResource(UI_BOLD); }
        public FontUIResource getSubTextFont()      { return new FontUIResource(UI_FONT.deriveFont(11f)); }
    }

    // ── Flat button ──────────────────────────────────────────────────────────
    public static class FlatButtonUI extends BasicButtonUI {
        private static final FlatButtonUI INSTANCE = new FlatButtonUI();

        public static ComponentUI createUI(JComponent c) {
            return INSTANCE;
        }

        @Override
        protected void installDefaults(AbstractButton b) {
            super.installDefaults(b);
            b.setOpaque(false);
            b.setRolloverEnabled(true);
            b.setFocusPainted(false);
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            ButtonModel m = b.getModel();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (b.isContentAreaFilled() || m.isRollover() || m.isSelected() || m.isPressed()) {
                Color base = b.getBackground();
                Color fill = base;
                boolean selected = m.isSelected() || (m.isArmed() && m.isPressed());
                if (!b.isEnabled()) {
                    fill = blend(base, BASE, 0.5f);
                } else if (selected) {
                    fill = blend(base, Color.BLACK, 0.18f);
                } else if (m.isRollover()) {
                    fill = blend(base, Color.WHITE, 0.10f);
                }
                if (b instanceof JToggleButton && m.isSelected()) {
                    fill = blend(ACCENT, BASE, 0.55f);
                }
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 8, 8);
            }
            if (b.isFocusOwner() && b.isFocusable()) {
                g2.setColor(ACCENT);
                g2.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 8, 8);
            }
            g2.dispose();
            super.paint(g, c);
        }

        @Override
        protected void paintText(Graphics g, AbstractButton b, Rectangle r, String text) {
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            FontMetrics fm = g.getFontMetrics();
            g.setColor(b.isEnabled() ? b.getForeground() : OVERLAY);
            int mn = b.getDisplayedMnemonicIndex();
            g.drawString(text, r.x, r.y + fm.getAscent());
            if (mn >= 0 && mn < text.length()) {
                int ux = r.x + fm.stringWidth(text.substring(0, mn));
                g.fillRect(ux, r.y + fm.getAscent() + 1, fm.charWidth(text.charAt(mn)), 1);
            }
        }

        @Override
        protected void paintButtonPressed(Graphics g, AbstractButton b) {
            // handled in paint()
        }
    }

    // ── Flat scroll bar ──────────────────────────────────────────────────────
    public static class FlatScrollBarUI extends BasicScrollBarUI {
        public static ComponentUI createUI(JComponent c) {
            return new FlatScrollBarUI();
        }

        @Override
        protected void configureScrollBarColors() {
            thumbColor = SURFACE1;
            trackColor = new Color(0, 0, 0, 0);
        }

        @Override
        protected JButton createDecreaseButton(int o) { return zeroButton(); }

        @Override
        protected JButton createIncreaseButton(int o) { return zeroButton(); }

        private static JButton zeroButton() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            b.setMinimumSize(new Dimension(0, 0));
            b.setMaximumSize(new Dimension(0, 0));
            return b;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(c.getParent() != null ? c.getParent().getBackground() : BASE);
            g.fillRect(r.x, r.y, r.width, r.height);
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isThumbRollover() || isDragging ? SURFACE2 : SURFACE1);
            int pad = 2;
            g2.fillRoundRect(r.x + pad, r.y + pad, r.width - pad * 2, r.height - pad * 2, 8, 8);
            g2.dispose();
        }
    }

    // ── Flat combo box ───────────────────────────────────────────────────────
    public static class FlatComboBoxUI extends BasicComboBoxUI {
        public static ComponentUI createUI(JComponent c) {
            return new FlatComboBoxUI();
        }

        @Override
        protected void installDefaults() {
            super.installDefaults();
            comboBox.setBorder(BorderFactory.createLineBorder(SURFACE2));
        }

        @Override
        protected JButton createArrowButton() {
            JButton b = new BasicArrowButton(SwingConstants.SOUTH, SURFACE0, SURFACE0, SUBTEXT, SURFACE0) {
                @Override
                public void paint(Graphics g) {
                    g.setColor(SURFACE0);
                    g.fillRect(0, 0, getWidth(), getHeight());
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(SUBTEXT);
                    g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    int cx = getWidth() / 2, cy = getHeight() / 2;
                    g2.drawPolyline(new int[]{cx - 4, cx, cx + 4}, new int[]{cy - 2, cy + 2, cy - 2}, 3);
                    g2.dispose();
                }
            };
            b.setBorder(BorderFactory.createEmptyBorder());
            return b;
        }

        @Override
        public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
            g.setColor(comboBox.isEnabled() ? SURFACE0 : MANTLE);
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }
    }

    // ── Helpers used by the app ─────────────────────────────────────────────
    public static Color blend(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    /** Flat button; {@code bg} null = default surface colour. */
    public static JButton button(String text, Color bg, String tooltip) {
        JButton b = new JButton(text);
        if (bg != null) {
            b.setBackground(bg);
        }
        b.setForeground(bg != null && luminance(bg) > 0.6 ? CRUST : TEXT);
        b.setToolTipText(tooltip);
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** Toolbar-style icon button: transparent until hovered. */
    public static JButton iconButton(String icon, String fallbackText, String tooltip) {
        ImageIcon ic = Icons.get(icon);
        JButton b = new JButton(ic != null ? null : fallbackText, ic);
        b.setBackground(SURFACE0);
        b.setForeground(TEXT);
        b.setContentAreaFilled(false);
        b.setBorder(new EmptyBorder(6, 7, 6, 7));
        b.setToolTipText(tooltip);
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** Small button with icon + text (e.g. "Copy"). */
    public static JButton iconTextButton(String icon, String text, String tooltip) {
        JButton b = button(text, null, tooltip);
        b.setIcon(Icons.get(icon));
        b.setIconTextGap(6);
        b.setBorder(new EmptyBorder(5, 9, 5, 11));
        return b;
    }

    public static JToggleButton iconToggle(String icon, String fallbackText, String tooltip) {
        ImageIcon ic = Icons.get(icon);
        JToggleButton b = new JToggleButton(ic != null ? null : fallbackText, ic);
        b.setUI(new FlatButtonUI());
        b.setBackground(SURFACE0);
        b.setForeground(TEXT);
        b.setContentAreaFilled(false);
        b.setBorder(new EmptyBorder(6, 7, 6, 7));
        b.setToolTipText(tooltip);
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    public static JToggleButton toggle(String text, boolean selected, String tooltip) {
        JToggleButton b = new JToggleButton(text, selected);
        b.setUI(new FlatButtonUI());
        b.setBackground(SURFACE0);
        b.setForeground(TEXT);
        b.setFont(UI_FONT);
        b.setBorder(new EmptyBorder(6, 12, 6, 12));
        b.setToolTipText(tooltip);
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    public static double luminance(Color c) {
        return (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue()) / 255.0;
    }

    /** Thin, flat split pane divider (Metal's has a dotted grip). */
    public static void flatten(JSplitPane split) {
        split.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        g.setColor(CRUST);
                        g.fillRect(0, 0, getWidth(), getHeight());
                    }
                };
            }
        });
        split.setBorder(null);
        split.setDividerSize(5);
    }
}
