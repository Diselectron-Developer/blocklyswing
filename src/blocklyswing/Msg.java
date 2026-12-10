/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Translatable UI text. Every string in the UI goes through
 * {@code Msg.t("key", "English default")}. To translate, copy
 * lang/messages_en.properties to lang/messages_xx.properties (UTF-8),
 * translate the values, and pick the language in View → Language.
 * Block labels are translated by editing the block JSON files.
 */
public final class Msg {

    private static final Properties P = new Properties();
    private static String lang = "en";

    private Msg() {
    }

    public static String t(String key, String def) {
        return P.getProperty(key, def);
    }

    /** {@code Msg.f("trash.items", "{0} items", 3)} */
    public static String f(String key, String def, Object... args) {
        String s = t(key, def);
        for (int i = 0; i < args.length; i++) {
            s = s.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return s;
    }

    /** Name of a language in that language, for the menu. */
    public static String languageName(String code) {
        switch (code) {
            case "en": return "English";
            case "si": return "\u0dc3\u0dd2\u0d82\u0dc4\u0dbd  (Sinhala)";
            case "ta": return "\u0ba4\u0bae\u0bbf\u0bb4\u0bcd  (Tamil)";
            default: return code;
        }
    }

    public static String language() {
        return lang;
    }

    public static void load(String language) {
        lang = language == null ? "en" : language;
        P.clear();
        if ("en".equals(lang)) {
            return;
        }
        File f = new File(dir(), "messages_" + lang + ".properties");
        try (InputStream in = f.isFile() ? new FileInputStream(f)
                : Msg.class.getResourceAsStream("/blocklyswing/i18n/messages_" + lang + ".properties")) {
            if (in != null) {
                P.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
        }
    }

    /** Languages found in the lang folder (always includes "en"). */
    public static List<String> available() {
        List<String> l = new ArrayList<>();
        l.add("en");
        File[] files = dir().listFiles((d, n) -> n.matches("messages_[A-Za-z_]+\\.properties"));
        if (files != null) {
            for (File f : files) {
                String code = f.getName().replace("messages_", "").replace(".properties", "");
                if (!l.contains(code)) {
                    l.add(code);
                }
            }
        }
        return l;
    }

    private static File dir() {
        return BlockLoader.locateBlocksDir("lang");
    }
}
