/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the pins of a board from its core's {@code variants/<name>/pins_arduino.h}.
 *
 * A tiny C preprocessor: {@code #define} (also with parameters), {@code #undef},
 * {@code #if / #ifdef / #ifndef / #elif / #else / #endif}, {@code #include "..."}
 * (relative files only) and {@code static const uint8_t NAME = value;}.
 * Unknown macros count as 0 / not defined, the way a compiler for this board
 * would see them when nothing else is set.
 */
final class PinHeader {

    /** What a variant header tells us. Lists are empty when the header doesn't say. */
    static final class Pins {
        final List<String> digital = new ArrayList<>();
        final List<String> analog = new ArrayList<>();
        final List<String> pwm = new ArrayList<>();
        boolean hasLedBuiltin;
        /** True when the digital pins came from the header (a count or D-names). */
        boolean digitalKnown;
        /** True when the PWM pins came from a digitalPinHasPWM() macro. */
        boolean pwmKnown;
        /** Every GPIO number the header gives a name to (A0, SDA, TX, T3…), sorted. */
        final java.util.TreeSet<Long> namedGpios = new java.util.TreeSet<>();
    }

    private final Map<String, String> macros = new LinkedHashMap<>();
    private final Map<String, String[]> fnParams = new HashMap<>();
    private final Map<String, String> fnBodies = new HashMap<>();
    /** static const uint8_t NAME = value; (in file order) */
    private final Map<String, String> consts = new LinkedHashMap<>();
    private int depth;

    private PinHeader() {
    }

    static Pins read(File header) {
        PinHeader p = new PinHeader();
        p.include(header, 0);
        return p.pins();
    }

    // ── Preprocessor ─────────────────────────────────────────────────────────
    private static final Pattern CONST = Pattern.compile(
            "^\\s*(?:static\\s+)?(?:const|constexpr)\\s+(?:uint8_t|int|uint16_t|unsigned\\s+char|pin_size_t)\\s+"
            + "([A-Za-z_]\\w*)\\s*=\\s*([^;]+);");
    private static final Pattern FN_DEFINE = Pattern.compile("^([A-Za-z_]\\w*)\\(([^)]*)\\)\\s*(.*)$");

    private void include(File f, int level) {
        if (level > 4 || f == null || !f.isFile()) {
            return;
        }
        List<String> lines;
        try {
            lines = joinContinuations(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        // stack of {active, alreadyTaken}
        List<boolean[]> stack = new ArrayList<>();
        for (String raw : lines) {
            String line = stripComments(raw).trim();
            if (line.isEmpty()) {
                continue;
            }
            boolean active = isActive(stack);
            if (line.startsWith("#")) {
                String d = line.substring(1).trim();
                String word = d.split("[\\s(]", 2)[0];
                String rest = d.substring(word.length()).trim();
                switch (word) {
                    case "if":
                        push(stack, active, active && eval(rest) != 0);
                        break;
                    case "ifdef":
                        push(stack, active, active && isDefined(rest));
                        break;
                    case "ifndef":
                        push(stack, active, active && !isDefined(rest));
                        break;
                    case "elif":
                        if (!stack.isEmpty()) {
                            boolean[] top = stack.get(stack.size() - 1);
                            boolean parent = isActive(stack.subList(0, stack.size() - 1));
                            boolean take = parent && !top[1] && eval(rest) != 0;
                            top[0] = take;
                            top[1] |= take;
                        }
                        break;
                    case "else":
                        if (!stack.isEmpty()) {
                            boolean[] top = stack.get(stack.size() - 1);
                            boolean parent = isActive(stack.subList(0, stack.size() - 1));
                            top[0] = parent && !top[1];
                            top[1] = true;
                        }
                        break;
                    case "endif":
                        if (!stack.isEmpty()) {
                            stack.remove(stack.size() - 1);
                        }
                        break;
                    case "define":
                        if (active) {
                            define(rest);
                        }
                        break;
                    case "undef":
                        if (active) {
                            macros.remove(rest);
                            fnBodies.remove(rest);
                            fnParams.remove(rest);
                        }
                        break;
                    case "include":
                        if (active && rest.startsWith("\"")) {
                            int e = rest.indexOf('"', 1);
                            if (e > 1) {
                                include(new File(f.getParentFile(), rest.substring(1, e)), level + 1);
                            }
                        }
                        break;
                    default:
                        break;
                }
                continue;
            }
            if (active) {
                Matcher m = CONST.matcher(line);
                if (m.find()) {
                    consts.put(m.group(1), m.group(2).trim());
                }
            }
        }
    }

    private static void push(List<boolean[]> stack, boolean parentActive, boolean take) {
        stack.add(new boolean[]{take, take || !parentActive});
    }

    private static boolean isActive(List<boolean[]> stack) {
        for (boolean[] s : stack) {
            if (!s[0]) {
                return false;
            }
        }
        return true;
    }

    private void define(String rest) {
        Matcher fm = FN_DEFINE.matcher(rest);
        if (fm.matches()) {
            String name = fm.group(1);
            String[] ps = fm.group(2).trim().isEmpty() ? new String[0] : fm.group(2).split("\\s*,\\s*");
            fnParams.put(name, ps);
            fnBodies.put(name, fm.group(3).trim());
            return;
        }
        String[] parts = rest.split("\\s+", 2);
        macros.put(parts[0], parts.length > 1 ? parts[1].trim() : "");
    }

    private boolean isDefined(String name) {
        name = name.trim();
        return macros.containsKey(name) || fnBodies.containsKey(name) || consts.containsKey(name);
    }

    private static List<String> joinContinuations(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inBlock = false;
        for (String l : text.split("\r?\n")) {
            // drop /* ... */ comments that span lines
            StringBuilder kept = new StringBuilder();
            int i = 0;
            while (i < l.length()) {
                if (inBlock) {
                    int e = l.indexOf("*/", i);
                    if (e < 0) {
                        i = l.length();
                    } else {
                        inBlock = false;
                        i = e + 2;
                    }
                } else {
                    int s = l.indexOf("/*", i);
                    int sl = l.indexOf("//", i);
                    if (sl >= 0 && (s < 0 || sl < s)) {
                        kept.append(l, i, sl);
                        i = l.length();
                    } else if (s >= 0) {
                        kept.append(l, i, s);
                        inBlock = true;
                        i = s + 2;
                    } else {
                        kept.append(l.substring(i));
                        i = l.length();
                    }
                }
            }
            String k = kept.toString();
            if (k.endsWith("\\")) {
                cur.append(k, 0, k.length() - 1).append(' ');
            } else {
                cur.append(k);
                out.add(cur.toString());
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    private static String stripComments(String s) {
        int i = s.indexOf("//");
        return i >= 0 ? s.substring(0, i) : s;
    }

    // ── Expressions ──────────────────────────────────────────────────────────
    /** Value of a C expression, or Long.MIN_VALUE when it can't be worked out. */
    long eval(String expr) {
        try {
            depth = 0;
            Parser p = new Parser(expand(expr, 0));
            long v = p.ternary();
            return p.pos < p.s.length() ? Long.MIN_VALUE : v;
        } catch (RuntimeException e) {
            return Long.MIN_VALUE;
        }
    }

    private static final Pattern IDENT = Pattern.compile("[A-Za-z_]\\w*");

    /** Replace macros, constants and function-like macro calls by their text. */
    private String expand(String s, int level) {
        if (level > 12) {
            throw new IllegalStateException("macro loop");
        }
        StringBuilder out = new StringBuilder();
        Matcher m = IDENT.matcher(s);
        int last = 0;
        while (m.find(last)) {
            out.append(s, last, m.start());
            String id = m.group();
            last = m.end();
            if (m.start() > 0 && Character.isLetterOrDigit(s.charAt(m.start() - 1))) {
                out.append(id); // part of a number such as 0xFF or 1UL
                continue;
            }
            if ("defined".equals(id)) {
                String rest = s.substring(last).trim();
                String name;
                int consumed;
                if (rest.startsWith("(")) {
                    int e = rest.indexOf(')');
                    name = rest.substring(1, e).trim();
                    consumed = s.indexOf(')', last) + 1;
                } else {
                    Matcher n = IDENT.matcher(rest);
                    if (!n.lookingAt()) {
                        throw new IllegalStateException("defined");
                    }
                    name = n.group();
                    consumed = s.indexOf(name, last) + name.length();
                }
                out.append(isDefined(name) ? " 1 " : " 0 ");
                last = consumed;
            } else if (fnBodies.containsKey(id) && nextNonSpace(s, last) == '(') {
                int open = s.indexOf('(', last);
                int close = matchParen(s, open);
                List<String> args = splitArgs(s.substring(open + 1, close));
                String body = fnBodies.get(id);
                String[] ps = fnParams.get(id);
                for (int i = 0; i < ps.length && i < args.size(); i++) {
                    body = body.replaceAll("\\b" + Pattern.quote(ps[i]) + "\\b",
                            Matcher.quoteReplacement("(" + args.get(i) + ")"));
                }
                out.append('(').append(expand(body, level + 1)).append(')');
                last = close + 1;
            } else if (macros.containsKey(id) && !macros.get(id).equals(id)) {
                out.append('(').append(expand(macros.get(id), level + 1)).append(')');
            } else if (consts.containsKey(id)) {
                out.append('(').append(expand(consts.get(id), level + 1)).append(')');
            } else {
                out.append(" 0 "); // unknown identifier: 0, as in #if
                unknown = true;
                if (nextNonSpace(s, last) == '(') { // unknown function call, e.g. esp_is_8285()
                    last = matchParen(s, s.indexOf('(', last)) + 1;
                }
            }
        }
        out.append(s.substring(last));
        return out.toString();
    }

    /** Set when an expression used a name nothing defined. */
    private boolean unknown;

    private static char nextNonSpace(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i < s.length() ? s.charAt(i) : 0;
    }

    private static int matchParen(String s, int open) {
        int d = 0;
        for (int i = open; i < s.length(); i++) {
            if (s.charAt(i) == '(') {
                d++;
            } else if (s.charAt(i) == ')' && --d == 0) {
                return i;
            }
        }
        throw new IllegalStateException("parens");
    }

    private static List<String> splitArgs(String s) {
        List<String> out = new ArrayList<>();
        int d = 0, start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') {
                d++;
            } else if (c == ')') {
                d--;
            } else if (c == ',' && d == 0) {
                out.add(s.substring(start, i).trim());
                start = i + 1;
            }
        }
        out.add(s.substring(start).trim());
        return out;
    }

    /** Recursive-descent evaluator for the C operators pin headers use. */
    private static final class Parser {
        final String s;
        int pos;

        Parser(String s) {
            this.s = s;
        }

        void ws() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) {
                pos++;
            }
        }

        boolean eat(String op) {
            ws();
            if (s.startsWith(op, pos)) {
                // don't split "||" into "|" or "==" into "="
                if ((op.equals("|") && s.startsWith("||", pos)) || (op.equals("&") && s.startsWith("&&", pos))
                        || ((op.equals("<") || op.equals(">")) && pos + 1 < s.length()
                        && (s.charAt(pos + 1) == '=' || s.charAt(pos + 1) == s.charAt(pos)))
                        || (op.equals("!") && s.startsWith("!=", pos))) {
                    return false;
                }
                pos += op.length();
                return true;
            }
            return false;
        }

        long ternary() {
            long c = or();
            if (eat("?")) {
                long a = ternary();
                if (!eat(":")) {
                    throw new IllegalStateException(":");
                }
                long b = ternary();
                return c != 0 ? a : b;
            }
            return c;
        }

        long or() {
            long v = and();
            while (eat("||")) {
                long r = and();
                v = (v != 0 || r != 0) ? 1 : 0;
            }
            return v;
        }

        long and() {
            long v = bitOr();
            while (eat("&&")) {
                long r = bitOr();
                v = (v != 0 && r != 0) ? 1 : 0;
            }
            return v;
        }

        long bitOr() {
            long v = bitAnd();
            while (eat("|")) {
                v |= bitAnd();
            }
            return v;
        }

        long bitAnd() {
            long v = eq();
            while (eat("&")) {
                v &= eq();
            }
            return v;
        }

        long eq() {
            long v = rel();
            while (true) {
                if (eat("==")) {
                    v = v == rel() ? 1 : 0;
                } else if (eat("!=")) {
                    v = v != rel() ? 1 : 0;
                } else {
                    return v;
                }
            }
        }

        long rel() {
            long v = shift();
            while (true) {
                if (eat("<=")) {
                    v = v <= shift() ? 1 : 0;
                } else if (eat(">=")) {
                    v = v >= shift() ? 1 : 0;
                } else if (eat("<")) {
                    v = v < shift() ? 1 : 0;
                } else if (eat(">")) {
                    v = v > shift() ? 1 : 0;
                } else {
                    return v;
                }
            }
        }

        long shift() {
            long v = add();
            while (true) {
                if (eat("<<")) {
                    v <<= add();
                } else if (eat(">>")) {
                    v >>= add();
                } else {
                    return v;
                }
            }
        }

        long add() {
            long v = mul();
            while (true) {
                if (eat("+")) {
                    v += mul();
                } else if (eat("-")) {
                    v -= mul();
                } else {
                    return v;
                }
            }
        }

        long mul() {
            long v = unary();
            while (true) {
                if (eat("*")) {
                    v *= unary();
                } else if (eat("/")) {
                    long d = unary();
                    v = d == 0 ? 0 : v / d;
                } else if (eat("%")) {
                    long d = unary();
                    v = d == 0 ? 0 : v % d;
                } else {
                    return v;
                }
            }
        }

        long unary() {
            if (eat("!")) {
                return unary() == 0 ? 1 : 0;
            }
            if (eat("-")) {
                return -unary();
            }
            if (eat("~")) {
                return ~unary();
            }
            if (eat("+")) {
                return unary();
            }
            return primary();
        }

        long primary() {
            ws();
            if (eat("(")) {
                // skip a cast such as (uint8_t)
                long v = ternary();
                if (!eat(")")) {
                    throw new IllegalStateException(")");
                }
                return v;
            }
            int start = pos;
            if (s.startsWith("0x", pos) || s.startsWith("0X", pos)) {
                pos += 2;
                while (pos < s.length() && Character.digit(s.charAt(pos), 16) >= 0) {
                    pos++;
                }
                long v = Long.parseLong(s.substring(start + 2, pos), 16);
                skipSuffix();
                return v;
            }
            while (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                pos++;
            }
            if (start == pos) {
                throw new IllegalStateException("number expected at " + pos);
            }
            long v = Long.parseLong(s.substring(start, pos));
            skipSuffix();
            return v;
        }

        void skipSuffix() {
            while (pos < s.length() && "uUlL".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
        }
    }

    // ── Pins ─────────────────────────────────────────────────────────────────
    private long value(String name) {
        unknown = false;
        long v = eval(name);
        return unknown ? Long.MIN_VALUE : v;
    }

    private Pins pins() {
        Pins p = new Pins();
        long nDigital = value("NUM_DIGITAL_PINS");
        long nAnalog = value("NUM_ANALOG_INPUTS");
        long a0 = value("A0");
        p.hasLedBuiltin = isDefined("LED_BUILTIN");
        for (String n : consts.keySet()) {
            long v = value(n);
            if (v >= 0 && v < 64 && !n.startsWith("LED") && !n.startsWith("RGB") && !n.startsWith("NUM")) {
                p.namedGpios.add(v);
            }
        }

        // Analog: A0, A1, … as the header names them (as many as NUM_ANALOG_INPUTS says)
        for (int i = 0; i < 64; i++) {
            String n = "A" + i;
            if (nAnalog != Long.MIN_VALUE && i >= nAnalog) {
                break;
            }
            if (isDefined(n) || (nAnalog != Long.MIN_VALUE && isDefined("PIN_A" + i))) {
                p.analog.add(n);
            }
        }

        // Digital: D-names if the board prints them (NodeMCU, Wemos), else 0 … N-1 below A0
        List<long[]> digital = new ArrayList<>(); // {pin number} kept in parallel with names
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            String n = "D" + i;
            if (consts.containsKey(n) || macros.containsKey(n)) {
                long v = value(n);
                if (v != Long.MIN_VALUE) {
                    names.add(n);
                    digital.add(new long[]{v});
                }
            }
        }
        if (names.isEmpty() && nDigital != Long.MIN_VALUE && nDigital > 0 && nDigital <= 200) {
            long top = (a0 != Long.MIN_VALUE && a0 > 0 && a0 < nDigital) ? a0 : nDigital;
            for (long i = 0; i < top; i++) {
                if (fnBodies.containsKey("isFlashInterfacePin") && eval("isFlashInterfacePin(" + i + ")") == 1) {
                    continue; // ESP8266 flash pins 6–11 can't be used
                }
                names.add(String.valueOf(i));
                digital.add(new long[]{i});
            }
        }
        if (!names.isEmpty()) {
            p.digitalKnown = true;
            p.digital.addAll(names);
            if (p.hasLedBuiltin) {
                p.digital.add("LED_BUILTIN");
            }
        }

        // PWM: ask digitalPinHasPWM(n) for each digital pin
        if (fnBodies.containsKey("digitalPinHasPWM") && !names.isEmpty()) {
            boolean ok = true;
            List<String> pwm = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                long r = eval("digitalPinHasPWM(" + digital.get(i)[0] + ")");
                if (r == Long.MIN_VALUE) {
                    ok = false;
                    break;
                }
                if (r != 0) {
                    pwm.add(names.get(i));
                }
            }
            if (ok) {
                p.pwmKnown = true;
                p.pwm.addAll(pwm);
            }
        }
        return p;
    }
}
