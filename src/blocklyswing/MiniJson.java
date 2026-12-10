/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small, dependency-free JSON reader/writer (Java 8).
 *
 * parse() returns:
 *   object  -> LinkedHashMap<String,Object>  (key order preserved)
 *   array   -> ArrayList<Object>
 *   string  -> String
 *   number  -> BigDecimal  (so "1023" stays "1023", not "1023.0")
 *   boolean -> Boolean
 *   null    -> null
 *
 * Replaces the old indexOf()-based scanning in BlockLoader, which broke on
 * numeric values ("default": 0), commas inside option strings, keys that
 * appear in nested objects, and escaped backslashes.
 */
public final class MiniJson {

    private final String s;
    private int i = 0;

    private MiniJson(String s) {
        this.s = s;
    }

    public static Object parse(String text) {
        MiniJson p = new MiniJson(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i < p.s.length()) {
            throw p.err("Unexpected trailing content");
        }
        return v;
    }

    // ── Reader ────────────────────────────────────────────────────────────────
    private Object value() {
        if (i >= s.length()) {
            throw err("Unexpected end of input");
        }
        char c = s.charAt(i);
        switch (c) {
            case '{': return object();
            case '[': return array();
            case '"': return string();
            case 't': word("true");  return Boolean.TRUE;
            case 'f': word("false"); return Boolean.FALSE;
            case 'n': word("null");  return null;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) {
                    return number();
                }
                throw err("Unexpected character '" + c + "'");
        }
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++; // {
        ws();
        if (peek() == '}') {
            i++;
            return m;
        }
        while (true) {
            ws();
            if (peek() != '"') {
                throw err("Expected string key");
            }
            String k = string();
            ws();
            expect(':');
            ws();
            m.put(k, value());
            ws();
            char c = next();
            if (c == '}') {
                return m;
            }
            if (c != ',') {
                throw err("Expected ',' or '}'");
            }
        }
    }

    private List<Object> array() {
        List<Object> a = new ArrayList<>();
        i++; // [
        ws();
        if (peek() == ']') {
            i++;
            return a;
        }
        while (true) {
            ws();
            a.add(value());
            ws();
            char c = next();
            if (c == ']') {
                return a;
            }
            if (c != ',') {
                throw err("Expected ',' or ']'");
            }
        }
    }

    private String string() {
        i++; // opening quote
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (i >= s.length()) {
                throw err("Unterminated string");
            }
            char c = s.charAt(i++);
            if (c == '"') {
                return sb.toString();
            }
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            char e = next();
            switch (e) {
                case 'n': sb.append('\n'); break;
                case 't': sb.append('\t'); break;
                case 'r': sb.append('\r'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case '/': sb.append('/'); break;
                case '\\': sb.append('\\'); break;
                case '"': sb.append('"'); break;
                case 'u':
                    if (i + 4 > s.length()) {
                        throw err("Bad \\u escape");
                    }
                    sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                default:
                    throw err("Bad escape \\" + e);
            }
        }
    }

    private BigDecimal number() {
        int start = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
            i++;
        }
        try {
            return new BigDecimal(s.substring(start, i));
        } catch (NumberFormatException ex) {
            throw err("Bad number");
        }
    }

    private void word(String w) {
        if (!s.startsWith(w, i)) {
            throw err("Expected " + w);
        }
        i += w.length();
    }

    private void ws() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                i++;
            } else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                // tolerate // comments in hand-edited block files
                while (i < s.length() && s.charAt(i) != '\n') {
                    i++;
                }
            } else {
                break;
            }
        }
    }

    private char peek() {
        return i < s.length() ? s.charAt(i) : '\0';
    }

    private char next() {
        if (i >= s.length()) {
            throw err("Unexpected end of input");
        }
        return s.charAt(i++);
    }

    private void expect(char c) {
        if (next() != c) {
            throw err("Expected '" + c + "'");
        }
    }

    private IllegalArgumentException err(String msg) {
        int line = 1, col = 1;
        for (int k = 0; k < Math.min(i, s.length()); k++) {
            if (s.charAt(k) == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        return new IllegalArgumentException(msg + " at line " + line + ", col " + col);
    }

    // ── Typed accessors (used by BlockLoader / workspace loader) ──────────────
    public static String str(Map<String, Object> m, String key, String def) {
        Object v = m.get(key);
        if (v == null) {
            return def;
        }
        if (v instanceof BigDecimal) {
            return ((BigDecimal) v).toPlainString();
        }
        return v.toString();
    }

    public static boolean bool(Map<String, Object> m, String key, boolean def) {
        Object v = m.get(key);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    public static int integer(Map<String, Object> m, String key, int def) {
        Object v = m.get(key);
        return v instanceof BigDecimal ? ((BigDecimal) v).intValue() : def;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object v) {
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object v) {
        return v instanceof List ? (List<Object>) v : new ArrayList<>();
    }

    // ── Writer ────────────────────────────────────────────────────────────────
    public static String quote(String v) {
        if (v == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int k = 0; k < v.length(); k++) {
            char c = v.charAt(k);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    /** Pretty JSON (2-space indent, key order kept; short lists of plain values on one line). */
    public static String write(Object v) {
        StringBuilder sb = new StringBuilder();
        write(sb, v, "");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder sb, Object v, String ind) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String) {
            sb.append(quote((String) v));
        } else if (v instanceof java.math.BigDecimal) {
            sb.append(((java.math.BigDecimal) v).toPlainString());
        } else if (v instanceof Number || v instanceof Boolean) {
            sb.append(v);
        } else if (v instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) v;
            if (m.isEmpty()) {
                sb.append("{}");
                return;
            }
            sb.append("{\n");
            int n = 0;
            for (Map.Entry<String, Object> e : m.entrySet()) {
                sb.append(ind).append("  ").append(quote(e.getKey())).append(": ");
                write(sb, e.getValue(), ind + "  ");
                sb.append(++n < m.size() ? ",\n" : "\n");
            }
            sb.append(ind).append('}');
        } else if (v instanceof List) {
            List<Object> l = (List<Object>) v;
            boolean flat = true;
            int len = 0;
            for (Object o : l) {
                flat &= !(o instanceof Map || o instanceof List);
                len += o == null ? 4 : o.toString().length() + 4;
            }
            if (l.isEmpty()) {
                sb.append("[]");
            } else if (flat && len < 100) {
                sb.append('[');
                for (int k = 0; k < l.size(); k++) {
                    write(sb, l.get(k), ind);
                    sb.append(k + 1 < l.size() ? ", " : "");
                }
                sb.append(']');
            } else {
                sb.append("[\n");
                for (int k = 0; k < l.size(); k++) {
                    sb.append(ind).append("  ");
                    write(sb, l.get(k), ind + "  ");
                    sb.append(k + 1 < l.size() ? ",\n" : "\n");
                }
                sb.append(ind).append(']');
            }
        } else {
            sb.append(quote(v.toString()));
        }
    }
}
