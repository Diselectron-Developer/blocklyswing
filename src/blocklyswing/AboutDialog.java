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
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.Image;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URI;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;

/** Help → About: name, version, the sponsor line and the licence. */
final class AboutDialog extends JDialog {

    AboutDialog(Window owner) {
        super(owner, Msg.f("about.title", "About {0}", AppInfo.NAME), ModalityType.APPLICATION_MODAL);
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(Theme.BASE);
        p.setBorder(BorderFactory.createEmptyBorder(22, 34, 14, 34));

        List<Image> icons = Icons.appIcons();
        Image big = null;
        for (Image i : icons) {
            if (i.getWidth(null) == 64) {
                big = i;
            }
        }
        if (big == null && !icons.isEmpty()) {
            big = icons.get(icons.size() - 1).getScaledInstance(64, 64, Image.SCALE_SMOOTH);
        }
        if (big != null) {
            add(p, new JLabel(new ImageIcon(big)), 0);
            p.add(Box.createVerticalStrut(8));
        }
        add(p, label(AppInfo.NAME, Theme.UI_BOLD.deriveFont(22f), Theme.TEXT), 2);
        add(p, label(Msg.f("about.version", "Version {0}", AppInfo.VERSION), Theme.UI_FONT.deriveFont(12f), Theme.SUBTEXT), 2);
        add(p, label(AppInfo.DESCRIPTION, Theme.UI_FONT.deriveFont(12f), Theme.SUBTEXT), 16);

        add(p, label(AppInfo.SPONSOR, Theme.UI_BOLD.deriveFont(18f), Theme.YELLOW), 2);
        JLabel link = label(AppInfo.SPONSOR_URL.replace("https://", ""), Theme.UI_FONT.deriveFont(13f), Theme.BLUE);
        link.setText("<html><u>" + link.getText() + "</u></html>");
        link.setMaximumSize(link.getPreferredSize()); // keep it centred
        link.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        link.setToolTipText(AppInfo.SPONSOR_URL);
        link.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                openSponsor();
            }
        });
        add(p, link, 16);

        add(p, label(AppInfo.DEVELOPER, Theme.UI_FONT.deriveFont(12f), Theme.TEXT), 2);
        add(p, label(AppInfo.COPYRIGHT, Theme.UI_FONT.deriveFont(12f), Theme.TEXT), 2);
        add(p, label(AppInfo.LICENSE, Theme.UI_FONT.deriveFont(12f), Theme.TEXT), 2);
        add(p, label("See the LICENSE and NOTICE files; copies must keep the sponsor line.", Theme.UI_FONT.deriveFont(11f), Theme.SUBTEXT), 10);
        add(p, label("\"digimetz\" is a trade name of its owner; the licence gives no right to use it.",
                Theme.UI_FONT.deriveFont(10f), Theme.OVERLAY), 12);

        JButton ok = Theme.button(Msg.t("about.close", "Close"), null, null);
        ok.addActionListener(e -> dispose());
        ok.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(ok);
        getContentPane().add(p, BorderLayout.CENTER);
        getRootPane().setDefaultButton(ok);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setResizable(false);
        pack();
        setLocationRelativeTo(owner);
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.fontFor(f, text));
        l.setForeground(c);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    private static void add(JPanel p, JComponent c, int gapAfter) {
        p.add(c);
        if (gapAfter > 0) {
            p.add(Box.createVerticalStrut(gapAfter));
        }
    }

    /** Opens digimetz.com in the browser; does nothing where that isn't possible. */
    static void openSponsor() {
        try {
            Desktop.getDesktop().browse(new URI(AppInfo.SPONSOR_URL));
        } catch (Exception | Error ignored) {
            // no browser here: nothing to do
        }
    }
}
