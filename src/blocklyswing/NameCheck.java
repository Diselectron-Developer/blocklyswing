/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the names an expression typed into a block uses ("x > 0" → x), so
 * names nobody declared can be flagged before compiling.
 * <p>
 * Kept lenient so it never blocks a sketch that would compile: it skips
 * C++ keywords and Arduino names, ALL_CAPS constants (HIGH, WL_CONNECTED…),
 * function calls, anything after '.', '->' or '::', text in quotes, and
 * every name the blocks' own code declares (a NeoPixel strip, a Servo…).
 */
final class NameCheck {

    private NameCheck() {
    }

    /** Words that are never variables. */
    static final Set<String> KNOWN = new HashSet<>(Arrays.asList(
            // C / C++
            "and", "and_eq", "asm", "auto", "bitand", "bitor", "bool", "break", "case", "catch", "char", "class",
            "compl", "const", "constexpr", "continue", "default", "delete", "do", "double", "else", "enum",
            "explicit", "extern", "false", "float", "for", "friend", "goto", "if", "inline", "int", "long",
            "mutable", "namespace", "new", "not", "not_eq", "nullptr", "operator", "or", "or_eq", "private",
            "protected", "public", "register", "return", "short", "signed", "sizeof", "static", "struct",
            "switch", "template", "this", "throw", "true", "try", "typedef", "typename", "union", "unsigned",
            "using", "virtual", "void", "volatile", "while", "xor", "xor_eq", "static_cast", "const_cast",
            "reinterpret_cast", "dynamic_cast", "decltype", "alignof", "noexcept",
            // Arduino types and objects
            "boolean", "byte", "word", "String", "size_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t",
            "int8_t", "int16_t", "int32_t", "int64_t", "Serial", "Serial1", "Serial2", "Serial3", "SerialUSB",
            "Wire", "Wire1", "SPI", "WiFi", "EEPROM", "SD", "ESP", "Ethernet", "Keyboard", "Mouse", "LittleFS",
            "SPIFFS", "WiFiClient", "WiFiServer", "Servo", "LiquidCrystal_I2C", "Adafruit_NeoPixel",
            "millis", "micros", "random", "map", "constrain", "min", "max", "abs", "sq", "sqrt", "pow"));

    /** HIGH, LED_BUILTIN, WL_CONNECTED, A0, D5…: constants and pin names, never checked. */
    private static final Pattern CONSTANT = Pattern.compile("[A-Z_][A-Z0-9_]*");

    /** The names in {@code expr} that must be declared somewhere, in order, without repeats. */
    static List<String> identifiers(String expr) {
        Set<String> out = new LinkedHashSet<>();
        if (expr == null) {
            return new ArrayList<>(out);
        }
        int n = expr.length();
        int i = 0;
        while (i < n) {
            char c = expr.charAt(i);
            if (c == '"' || c == '\'') { // text or a character: skip to the closing quote
                i++;
                while (i < n && expr.charAt(i) != c) {
                    i += expr.charAt(i) == '\\' ? 2 : 1;
                }
                i++;
                continue;
            }
            if (Character.isDigit(c)) { // 12, 0x1F, 10UL, 1.5f, 1e3
                while (i < n && (Character.isLetterOrDigit(expr.charAt(i)) || expr.charAt(i) == '_' || expr.charAt(i) == '.')) {
                    i++;
                }
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int s = i;
                while (i < n && (Character.isLetterOrDigit(expr.charAt(i)) || expr.charAt(i) == '_')) {
                    i++;
                }
                String id = expr.substring(s, i);
                if (!afterMember(expr, s) && !callOrQualifier(expr, i) && !KNOWN.contains(id)
                        && !CONSTANT.matcher(id).matches()) {
                    out.add(id);
                }
                continue;
            }
            i++;
        }
        return new ArrayList<>(out);
    }

    /** obj.x, p->x, Ns::x */
    private static boolean afterMember(String e, int start) {
        int k = start - 1;
        while (k >= 0 && Character.isWhitespace(e.charAt(k))) {
            k--;
        }
        if (k < 0) {
            return false;
        }
        char c = e.charAt(k);
        return c == '.' || c == '>' && k > 0 && e.charAt(k - 1) == '-' || c == ':' && k > 0 && e.charAt(k - 1) == ':';
    }

    /** f(…) and Name::… */
    private static boolean callOrQualifier(String e, int end) {
        int k = end;
        while (k < e.length() && Character.isWhitespace(e.charAt(k))) {
            k++;
        }
        return k < e.length() && (e.charAt(k) == '(' || e.startsWith("::", k) || e.charAt(k) == '<' && looksLikeTemplate(e, k));
    }

    /** "Type<...>" rather than "a < b": a closing '>' before any space-separated operator. */
    private static boolean looksLikeTemplate(String e, int lt) {
        int gt = e.indexOf('>', lt);
        return gt > lt && e.substring(lt + 1, gt).matches("[A-Za-z0-9_:, *]+") && !e.substring(lt + 1, gt).contains(" ");
    }

    // ── Names the blocks' code declares ──────────────────────────────────────
    private static final Pattern DECL = Pattern.compile(
            "(?:^|[;{}(,\\n])\\s*(?:(?:const|static|volatile|unsigned|signed|long|short)\\s+)*"
            + "([A-Za-z_][A-Za-z0-9_:]*(?:<[^<>;]*>)?)\\s*[*&]?\\s+[*&]?\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*(?=[=;(\\[{,)])");
    private static final Pattern DEFINE = Pattern.compile("#\\s*define\\s+([A-Za-z_][A-Za-z0-9_]*)");
    private static final Set<String> NOT_TYPES = new HashSet<>(Arrays.asList(
            "return", "else", "case", "goto", "delete", "new", "throw", "sizeof", "do", "if", "while", "for", "switch"));

    /** Every name declared in some C++ text (variables, objects, functions, parameters, #defines). */
    static Set<String> declaredIn(String code) {
        Set<String> s = new HashSet<>();
        Matcher m = DECL.matcher(code);
        while (m.find()) {
            if (!NOT_TYPES.contains(m.group(1))) {
                s.add(m.group(2));
            }
        }
        Matcher d = DEFINE.matcher(code);
        while (d.find()) {
            s.add(d.group(1));
        }
        return s;
    }

    /** Names the code of these blocks declares (their code, globals and helpers, filled in). */
    static Set<String> declaredByBlocks(Collection<Block> blocks) {
        StringBuilder all = new StringBuilder();
        for (Block b : blocks) {
            if (b.isEffectivelyDisabled()) {
                continue;
            }
            Map<String, String> v = b.paramValues;
            all.append(BlockDefinition.fill(b.definition.codeTemplate, v)).append('\n');
            for (String g : b.definition.globals) {
                all.append(BlockDefinition.fill(g, v)).append('\n');
            }
            for (String h : b.definition.helpers) {
                all.append(BlockDefinition.fill(h, v)).append('\n');
            }
        }
        // board-chosen types ("{@webServer} server(80);") and per-block ids: any word will do for finding names
        return declaredIn(all.toString().replaceAll("\\{@[A-Za-z_]+\\}", "BoardType").replace("{__id}", "0"));
    }

    // ── Objects made by an init block (lcd, strip, dht, server) ──────────────
    private static volatile Map<String, BlockDefinition> providers = java.util.Collections.emptyMap();

    /** Learn which block creates which object, from the blocks' globals ("LiquidCrystal_I2C lcd(…)" → lcd_init). */
    static void setDefinitions(Collection<BlockDefinition> defs) {
        Map<String, BlockDefinition> m = new java.util.HashMap<>();
        for (BlockDefinition d : defs) {
            if (d.globals.isEmpty()) {
                continue;
            }
            Map<String, String> v = new java.util.HashMap<>();
            for (BlockDefinition.Param p : d.params) {
                v.put(p.name, p.defaultVal == null ? "" : p.defaultVal);
            }
            StringBuilder g = new StringBuilder();
            for (String s : d.globals) {
                g.append(BlockDefinition.fill(s, v)).append('\n');
            }
            for (String id : declaredIn(g.toString().replaceAll("\\{@[A-Za-z_]+\\}", "BoardType"))) {
                m.putIfAbsent(id, d); // first one wins: HC-05 for "bt" (works on every board)
            }
        }
        providers = m;
    }

    /** The block that creates {@code object}, or null. */
    static BlockDefinition provider(String object) {
        return providers.get(object);
    }

    private static final Pattern MEMBER_USE = Pattern.compile("\\b([A-Za-z_][A-Za-z0-9_]*)\\s*\\.");
    /** An object handed to a function: btLinked(bt, 0), car_forward(leftMotor, rightMotor, 200). */
    private static final Pattern ARG_USE = Pattern.compile("[(,]\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*(?=[,)])");

    /** Objects a block's code uses like {@code lcd.clear()} that are made by some init block. */
    static Set<String> objectsUsed(Block b) {
        Set<String> s = new LinkedHashSet<>();
        // the code, and its helper functions (eyesShow(…) draws with "eyes")
        String code = BlockDefinition.fill(b.definition.codeTemplate, b.paramValues) + "\n" + String.join("\n", b.definition.helpers);
        for (Pattern pat : new Pattern[]{MEMBER_USE, ARG_USE}) {
            Matcher m = pat.matcher(code);
            while (m.find()) {
                BlockDefinition p = providers.get(m.group(1));
                if (p != null && p != b.definition) {
                    s.add(m.group(1));
                }
            }
        }
        return s;
    }

    /** "LCD I2C {addr} size …" → "LCD I2C": a block's name for messages. */
    static String shortLabel(BlockDefinition d) {
        String l = d.label;
        int brace = l.indexOf('{');
        String s = (brace > 0 ? l.substring(0, brace) : l).trim();
        s = s.replaceAll("\\s+(on|size|for|with|at)$", "").trim();
        return s.isEmpty() ? d.type : s;
    }

    // ── Suggestions ──────────────────────────────────────────────────────────
    /** The closest known name to a misspelt one (same letters in another case, or 1–2 letters off), or null. */
    static String closest(String name, Collection<String> candidates) {
        String best = null;
        int bestD = Integer.MAX_VALUE;
        for (String c : candidates) {
            if (c == null || c.isEmpty() || c.equals(name)) {
                continue;
            }
            int d = c.equalsIgnoreCase(name) ? 0 : distance(name, c);
            int limit = name.length() <= 4 ? 1 : 2; // short names: one typo; longer: two
            if (d <= limit && d < bestD) {
                best = c;
                bestD = d;
            }
        }
        return best;
    }

    /** Edits to turn a into b (case ignored); swapping two neighbouring letters counts as one. */
    static int distance(String a, String b) {
        String x = a.toLowerCase(), y = b.toLowerCase();
        int[][] d = new int[x.length() + 1][y.length() + 1];
        for (int i = 0; i <= x.length(); i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= y.length(); j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= x.length(); i++) {
            for (int j = 1; j <= y.length(); j++) {
                int cost = x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && x.charAt(i - 1) == y.charAt(j - 2) && x.charAt(i - 2) == y.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1); // "tset" → "test"
                }
            }
        }
        return d[x.length()][y.length()];
    }

    /** {@code expr} with whole-word {@code from} replaced by {@code to} (not inside quotes, not after '.'). */
    static String replaceName(String expr, String from, String to) {
        StringBuilder sb = new StringBuilder();
        int n = expr.length();
        int i = 0;
        while (i < n) {
            char c = expr.charAt(i);
            if (c == '"' || c == '\'') {
                int s = i++;
                while (i < n && expr.charAt(i) != c) {
                    i += expr.charAt(i) == '\\' ? 2 : 1;
                }
                i = Math.min(n, i + 1);
                sb.append(expr, s, i);
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int s = i;
                while (i < n && (Character.isLetterOrDigit(expr.charAt(i)) || expr.charAt(i) == '_')) {
                    i++;
                }
                String id = expr.substring(s, i);
                sb.append(id.equals(from) && !afterMember(expr, s) ? to : id);
                continue;
            }
            if (Character.isDigit(c)) {
                int s = i;
                while (i < n && (Character.isLetterOrDigit(expr.charAt(i)) || expr.charAt(i) == '_' || expr.charAt(i) == '.')) {
                    i++;
                }
                sb.append(expr, s, i);
                continue;
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }
}
