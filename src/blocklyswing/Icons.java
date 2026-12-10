/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import java.awt.Image;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads PNG icons bundled in /blocklyswing/icons (inside the jar).
 * Toolbar icons are 18 px (name.png) with 36 px versions (name@2x.png) for
 * HiDPI; icons/light/ holds darker versions used by the light theme.
 * App icons are app_16 … app_256. Replace the PNGs to
 * re-skin the app — no code changes needed.
 */
public final class Icons {

    private static final Map<String, ImageIcon> CACHE = new HashMap<>();

    private Icons() {
    }

    /** @return the icon, or null if the PNG is missing (callers fall back to text). */
    public static ImageIcon get(String name) {
        if (CACHE.containsKey(name)) {
            return CACHE.get(name);
        }
        ImageIcon icon = null;
        Image img = Theme.DARK ? null : load("/blocklyswing/icons/light/" + name + ".png");
        if (img == null) {
            img = load("/blocklyswing/icons/" + name + ".png");
        }
        if (img != null) {
            icon = new ImageIcon(img);
        }
        CACHE.put(name, icon);
        return icon;
    }

    public static List<Image> appIcons() {
        List<Image> list = new ArrayList<>();
        for (int s : new int[]{16, 20, 24, 32, 40, 48, 64, 128, 256}) {
            Image img = load("/blocklyswing/icons/app_" + s + ".png");
            if (img != null) {
                list.add(img);
            }
        }
        return list;
    }

    private static Image load(String path) {
        try (InputStream in = Icons.class.getResourceAsStream(path)) {
            return in == null ? null : ImageIO.read(in);
        } catch (IOException e) {
            return null;
        }
    }
}
