/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Small symbols drawn in code (check, warning, arrow). Used instead of
 * characters like ✓ ⚠ ▶, which the Windows UI font may not contain — Java 8
 * would show them as boxes.
 */
public final class SymbolIcon implements Icon {

    public static final SymbolIcon CHECK = new SymbolIcon(0);
    public static final SymbolIcon BLANK = new SymbolIcon(1);
    public static final SymbolIcon WARNING = new SymbolIcon(2);
    public static final SymbolIcon PLAY = new SymbolIcon(3);
    public static final SymbolIcon STAR = new SymbolIcon(4);
    public static final SymbolIcon STAR_EMPTY = new SymbolIcon(5);
    public static final SymbolIcon CHEVRON = new SymbolIcon(6);
    public static final SymbolIcon UPLOAD = new SymbolIcon(7);
    public static final SymbolIcon MONITOR = new SymbolIcon(8);
    public static final SymbolIcon VERIFY = new SymbolIcon(9);
    public static final SymbolIcon REFRESH = new SymbolIcon(10);
    /** A padlock (built-in, read-only): drawn, so it shows with any font. */
    public static final SymbolIcon LOCK = new SymbolIcon(11);
    /** A red cross: an error line. */
    public static final SymbolIcon CROSS = new SymbolIcon(12);

    private final int kind;

    private SymbolIcon(int kind) {
        this.kind = kind;
    }

    public int getIconWidth() {
        return 16;
    }

    public int getIconHeight() {
        return 16;
    }

    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        switch (kind) {
            case 0:
                g2.setColor(Theme.GREEN);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(new int[]{x + 3, x + 7, x + 13}, new int[]{y + 8, y + 12, y + 4}, 3);
                break;
            case 2:
                BlockRenderer.drawIcon(g2, "warning", x, y, false);
                break;
            case 3:
                g2.setColor(c != null ? c.getForeground() : Color.WHITE);
                g2.fillPolygon(new int[]{x + 5, x + 12, x + 5}, new int[]{y + 3, y + 8, y + 13}, 3);
                break;
            case 4:
            case 5: {
                java.awt.geom.Path2D.Double star = new java.awt.geom.Path2D.Double();
                for (int i = 0; i < 10; i++) {
                    double r = i % 2 == 0 ? 6.5 : 2.8, a = -Math.PI / 2 + i * Math.PI / 5;
                    double px = x + 8 + r * Math.cos(a), py = y + 8.6 + r * Math.sin(a);
                    if (i == 0) {
                        star.moveTo(px, py);
                    } else {
                        star.lineTo(px, py);
                    }
                }
                star.closePath();
                if (kind == 4) {
                    g2.setColor(Theme.YELLOW);
                    g2.fill(star);
                } else {
                    g2.setColor(Theme.OVERLAY);
                    g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(star);
                }
                break;
            }
            case 6:
                g2.setColor(c != null ? c.getForeground() : Color.WHITE);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(new int[]{x + 4, x + 8, x + 12}, new int[]{y + 6, y + 10, y + 6}, 3);
                break;
            case 7: // arrow to the right (upload)
                g2.setColor(Theme.BLUE);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 2, y + 8, x + 13, y + 8);
                g2.drawPolyline(new int[]{x + 9, x + 13, x + 9}, new int[]{y + 4, y + 8, y + 12}, 3);
                break;
            case 8: // magnifier (serial monitor, as in the Arduino IDE)
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawOval(x + 2, y + 2, 8, 8);
                g2.drawLine(x + 9, y + 9, x + 13, y + 13);
                break;
            case 9: // check in a circle (verify)
                g2.setColor(Theme.GREEN);
                g2.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawOval(x + 1, y + 1, 13, 13);
                g2.drawPolyline(new int[]{x + 4, x + 7, x + 11}, new int[]{y + 8, y + 11, y + 5}, 3);
                break;
            case 10: { // circular arrow (refresh ports)
                g2.setColor(c != null && !c.isEnabled() ? Theme.OVERLAY : Theme.SUBTEXT);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawArc(x + 2, y + 2, 11, 11, 70, 290);
                g2.fillPolygon(new int[]{x + 9, x + 14, x + 13}, new int[]{y + 1, y + 2, y + 7}, 3);
                break;
            }
            case 11: { // padlock
                g2.setColor(Theme.YELLOW);
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawArc(x + 5, y + 2, 7, 8, 0, 180);
                g2.drawLine(x + 5, y + 6, x + 5, y + 8);
                g2.drawLine(x + 12, y + 6, x + 12, y + 8);
                g2.fillRoundRect(x + 3, y + 8, 11, 7, 2, 2);
                break;
            }
            case 12: // red cross (error)
                g2.setColor(Theme.RED);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 4, y + 4, x + 12, y + 12);
                g2.drawLine(x + 12, y + 4, x + 4, y + 12);
                break;
            default:
                break; // blank: keeps menu text aligned
        }
        g2.dispose();
    }
}
