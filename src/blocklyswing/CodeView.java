/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.*;
import java.awt.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Read-only Arduino code viewer: home-made syntax colouring + line numbers.
 */
public class CodeView extends JScrollPane {

    private final JTextPane pane = new JTextPane() {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            // no wrapping: let long lines scroll horizontally
            return getUI().getPreferredSize(this).width <= getParent().getWidth();
        }
    };
    private final StyledDocument doc = pane.getStyledDocument();
    private java.util.Map<Integer, int[]> ranges = new java.util.HashMap<>();
    private Object highlightTag;
    private int highlighted = -1;
    /** Text range of the highlighted block (for the gutter), or -1. */
    private int hlFrom = -1, hlTo = -1;
    private JComponent gutter;
    private java.util.function.IntConsumer onBlockClicked;
    private boolean settingCode;
    private final Style plain, keyword, type, constant, number, string, comment, preproc, func, warn;

    private static final Pattern TOKENS = Pattern.compile(
            "(?<comment>//[^\\n]*)"
            + "|(?<string>\"(?:\\\\.|[^\"\\\\])*\")"
            + "|(?<preproc>^\\s*#\\w+[^\\n]*)"
            + "|(?<number>\\b(?:0x[0-9A-Fa-f]+|\\d+(?:\\.\\d+)?)\\b)"
            + "|(?<word>\\b[A-Za-z_][A-Za-z0-9_]*\\b)(?<call>\\s*\\()?",
            Pattern.MULTILINE);

    private static final java.util.Set<String> KEYWORDS = set(
            "if", "else", "while", "for", "do", "return", "break", "continue", "switch", "case",
            "default", "static", "const", "volatile", "true", "false");
    private static final java.util.Set<String> TYPES = set(
            "void", "int", "long", "float", "double", "bool", "boolean", "char", "byte", "word",
            "unsigned", "String", "uint8_t", "uint16_t", "uint32_t", "int8_t", "int16_t",
            "int32_t", "Servo", "Otto");
    private static final java.util.Set<String> CONSTANTS = set(
            "HIGH", "LOW", "INPUT", "OUTPUT", "INPUT_PULLUP", "LED_BUILTIN", "A0", "A1", "A2",
            "A3", "A4", "A5", "A6", "A7", "Serial");

    private static java.util.Set<String> set(String... s) {
        return new java.util.HashSet<>(java.util.Arrays.asList(s));
    }

    public CodeView() {
        pane.setEditable(false);
        pane.setBackground(Theme.CODE_BG);
        pane.setForeground(Theme.TEXT);
        pane.setCaretColor(Theme.TEXT);
        pane.setSelectionColor(Theme.SEL_BG);
        pane.setSelectedTextColor(Theme.SEL_FG);
        pane.setFont(Theme.MONO_FONT);
        pane.setBorder(new EmptyBorder(10, 10, 10, 10));

        plain = style(Theme.TEXT, false, false);
        boolean d = Theme.DARK;
        // colours checked for contrast on both the background and the highlight band
        keyword = style(new Color(d ? 0xcba6f7 : 0x7028d4), true, false);
        type = style(new Color(d ? 0xf9e2af : 0x8a4b00), false, false);
        constant = style(new Color(d ? 0xfab387 : 0xb34100), false, false);
        number = style(new Color(d ? 0xfab387 : 0xb34100), false, false);
        string = style(new Color(d ? 0xa6e3a1 : 0x2a7a1a), false, false);
        comment = style(new Color(d ? 0x9399b2 : 0x6c6f85), false, true);
        preproc = style(new Color(d ? 0xf5c2e7 : 0xa83c8e), false, false);
        func = style(new Color(d ? 0x89b4fa : 0x1550c8), false, false);
        warn = style(new Color(d ? 0xf38ba8 : 0xb00d30), true, true);

        pane.addCaretListener(e -> {
            if (settingCode || onBlockClicked == null || e.getDot() != e.getMark()) {
                return;
            }
            int id = blockAt(e.getDot());
            if (id >= 0) {
                onBlockClicked.accept(id);
            }
        });
        setViewportView(pane);
        gutter = new LineNumbers();
        setRowHeaderView(gutter);
        setBorder(null);
        getViewport().setBackground(Theme.CODE_BG);
        getVerticalScrollBar().setUnitIncrement(16);
        getHorizontalScrollBar().setUnitIncrement(16);
    }

    private Style style(Color c, boolean bold, boolean italic) {
        Style s = pane.addStyle(null, null);
        StyleConstants.setForeground(s, c);
        StyleConstants.setBold(s, bold);
        StyleConstants.setItalic(s, italic);
        StyleConstants.setFontFamily(s, Theme.MONO_FONT.getFamily());
        StyleConstants.setFontSize(s, Theme.MONO_FONT.getSize());
        return s;
    }

    public String getText() {
        return pane.getText();
    }

    public void setOnBlockClicked(java.util.function.IntConsumer c) {
        onBlockClicked = c;
    }

    /** Smallest block range containing {@code offset}, or -1. */
    private int blockAt(int offset) {
        int best = -1, bestLen = Integer.MAX_VALUE;
        for (java.util.Map.Entry<Integer, int[]> e : ranges.entrySet()) {
            int[] r = e.getValue();
            if (offset >= r[0] && offset <= r[1] && r[1] - r[0] < bestLen) {
                best = e.getKey();
                bestLen = r[1] - r[0];
            }
        }
        return best;
    }

    /** Full-width band with a bar on the left, behind the selected block's lines. */
    private static final javax.swing.text.Highlighter.HighlightPainter BAND = (g, p0, p1, bounds, c) -> {
        try {
            @SuppressWarnings("deprecation")
            Rectangle a = c.modelToView(p0);
            @SuppressWarnings("deprecation")
            Rectangle b = c.modelToView(Math.max(p0, p1 - 1));
            if (a == null || b == null) {
                return;
            }
            int y0 = a.y, y1 = b.y + b.height;
            g.setColor(Theme.CODE_HL);
            g.fillRect(0, y0, c.getWidth(), y1 - y0);
            g.setColor(Theme.CODE_HL_BAR);
            Rectangle area = bounds.getBounds(); // highlights are clipped to the text area
            g.fillRect(area.x, y0, 3, y1 - y0);
        } catch (javax.swing.text.BadLocationException ignored) {
        }
    };

    /** Highlight the code of block {@code id} (or clear with -1) and scroll to it. */
    public void highlightBlock(int id) {
        highlighted = id;
        javax.swing.text.Highlighter hl = pane.getHighlighter();
        hlFrom = hlTo = -1;
        if (gutter != null) {
            gutter.repaint();
        }
        if (highlightTag != null) {
            hl.removeHighlight(highlightTag);
            highlightTag = null;
        }
        int[] r = ranges.get(id);
        if (r == null) {
            return;
        }
        try {
            // extend to whole lines for a cleaner band
            String text = pane.getText();
            int a = text.lastIndexOf('\n', Math.max(0, r[0] - 1)) + 1;
            if (r[0] > 0 && text.charAt(r[0] - 1) != '\n' && text.substring(a, r[0]).trim().length() > 0) {
                a = r[0];
            }
            highlightTag = hl.addHighlight(a, r[1], BAND);
            hlFrom = a;
            hlTo = Math.max(a, r[1] - 1);
            if (gutter != null) {
                gutter.repaint();
            }
            @SuppressWarnings("deprecation")
            Rectangle top = pane.modelToView(a);
            @SuppressWarnings("deprecation")
            Rectangle bottom = pane.modelToView(r[1]);
            if (top != null && bottom != null) {
                Rectangle vis = top.union(bottom);
                vis.x = 0;
                vis.width = 10;
                vis.grow(0, 20);
                pane.scrollRectToVisible(vis);
            }
        } catch (BadLocationException ignored) {
        }
    }

    public void setCode(String code, java.util.Map<Integer, int[]> ranges) {
        this.ranges = ranges == null ? new java.util.HashMap<Integer, int[]>() : ranges;
        setCode(code);
        if (highlighted >= 0) {
            highlightBlock(highlighted);
        }
    }

    /** Replace the code, keeping the scroll position. */
    public void setCode(String code) {
        Point view = getViewport().getViewPosition();
        settingCode = true;
        highlightTag = null;
        hlFrom = hlTo = -1;
        try {
            doc.remove(0, doc.getLength());
            doc.insertString(0, code, plain);
        } catch (BadLocationException ignored) {
        }
        highlight(code);
        settingCode = false;
        getRowHeader().getView().revalidate();
        getRowHeader().getView().repaint();
        SwingUtilities.invokeLater(() -> getViewport().setViewPosition(view));
    }

    private void highlight(String code) {
        Matcher m = TOKENS.matcher(code);
        while (m.find()) {
            Style s = null;
            int start = m.start(), len = m.end() - m.start();
            if (m.group("comment") != null) {
                s = m.group("comment").contains("WARNING") ? warn : comment;
            } else if (m.group("string") != null) {
                s = string;
            } else if (m.group("preproc") != null) {
                s = preproc;
            } else if (m.group("number") != null) {
                s = number;
            } else if (m.group("word") != null) {
                String w = m.group("word");
                start = m.start("word");
                len = w.length();
                if (KEYWORDS.contains(w)) {
                    s = keyword;
                } else if (TYPES.contains(w)) {
                    s = type;
                } else if (CONSTANTS.contains(w)) {
                    s = constant;
                } else if (m.group("call") != null) {
                    s = func;
                }
            }
            if (s != null) {
                doc.setCharacterAttributes(start, len, s, true);
            }
        }
    }

    /** Gutter with line numbers, aligned to the text pane's lines. */
    private final class LineNumbers extends JComponent {
        LineNumbers() {
            setFont(Theme.MONO_FONT.deriveFont(12f));
            setBackground(Theme.CRUST);
        }

        @Override
        public Dimension getPreferredSize() {
            int lines = doc.getDefaultRootElement().getElementCount();
            int digits = Math.max(2, String.valueOf(lines).length());
            return new Dimension(14 + digits * getFontMetrics(getFont()).charWidth('0'), pane.getHeight());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(Theme.CRUST);
            Rectangle clip = g.getClipBounds();
            g2.fillRect(clip.x, clip.y, clip.width, clip.height);
            g2.setColor(Theme.SURFACE0);
            g2.drawLine(getWidth() - 1, clip.y, getWidth() - 1, clip.y + clip.height);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            Element root = doc.getDefaultRootElement();
            for (int i = 0; i < root.getElementCount(); i++) {
                try {
                    @SuppressWarnings("deprecation")
                    Rectangle r = pane.modelToView(root.getElement(i).getStartOffset());
                    if (r == null || r.y + r.height < clip.y) {
                        continue;
                    }
                    if (r.y > clip.y + clip.height) {
                        break;
                    }
                    String n = String.valueOf(i + 1);
                    Element line = root.getElement(i);
                    boolean on = hlFrom >= 0 && line.getEndOffset() > hlFrom && line.getStartOffset() <= hlTo;
                    if (on) {
                        g2.setColor(Theme.CODE_HL);
                        g2.fillRect(0, r.y, getWidth() - 1, r.height);
                    }
                    g2.setFont(on ? getFont().deriveFont(Font.BOLD) : getFont());
                    g2.setColor(on ? (Theme.DARK ? Theme.TEXT : Theme.CODE_HL_BAR) : (Theme.DARK ? Theme.OVERLAY : Theme.SUBTEXT));
                    g2.drawString(n, getWidth() - 8 - fm.stringWidth(n),
                            r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2);
                } catch (BadLocationException ignored) {
                }
            }
        }
    }
}
