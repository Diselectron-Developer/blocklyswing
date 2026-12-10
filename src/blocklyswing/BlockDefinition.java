/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Immutable description of a block type, loaded from a JSON file.
 *
 * Shape → connection flags:
 * <pre>
 *   shape        prev  next  example
 *   "hat"        no    no    setup(), loop(), function definitions
 *   "statement"  yes   yes   delay, if, while
 *   "terminal"   yes   no    break, return
 *   "expression" no    no    analogRead(), A + B   (plugs into sockets)
 * </pre>
 * A block is a "container" when one of its rows has a statement slot.
 * Simple containers use {children} in the code; multi-slot blocks list
 * "rows", e.g. do/while:
 * <pre>
 *   "rows": [ {"label":"do", "statement":"children"}, {"label":"while {condition}"} ]
 * </pre>
 * "mutator": "if" / "switch" make the block grow extra branches at runtime.
 */
public class BlockDefinition {

    public static class Param {

        /** "number", "pin", "text", "string", "constant", "expression",
         *  "dropdown", "checkbox", "variable", "function" */
        public final String name;
        public final String type;
        public final String defaultVal;
        public final String label;
        public final List<String> options;
        /** For expression sockets: "Number", "Boolean", "String" or null = any. */
        public final String check;
        /** For "pin" params: which board pin list to offer ("digital", "analog", "pwm"). */
        public final String pinKind;

        public Param(String name, String type, String defaultVal, String label,
                List<String> options, String check) {
            this(name, type, defaultVal, label, options, check, null);
        }

        public Param(String name, String type, String defaultVal, String label,
                List<String> options, String check, String pinKind) {
            this.name = name;
            this.type = type == null ? "expression" : type;
            this.defaultVal = defaultVal == null ? "" : defaultVal;
            this.label = (label == null || label.isEmpty()) ? name : label;
            this.options = options == null ? Collections.<String>emptyList() : options;
            this.check = (check == null || check.isEmpty()) ? null : check;
            this.pinKind = pinKind == null ? "digital" : pinKind;
        }

        public Param(String name, String type, String defaultVal, String label, List<String> options) {
            this(name, type, defaultVal, label, options, null);
        }
    }

    /** One header row; {@code statement} names the slot under it (or null). */
    public static class Row {
        public final String template;
        public final String statement;

        public Row(String template, String statement) {
            this.template = template;
            this.statement = statement;
        }
    }

    public final String type;
    public final String label;
    public final String category;
    public final Color color;
    public final String shape;
    public final boolean hasPrev;
    public final boolean hasNext;
    public final boolean container;
    public final boolean global;      // allowed as a top-level global declaration
    public final boolean loop;        // break/continue are valid inside
    public final boolean function;    // a function definition (return is valid inside)
    public final String output;       // expression output type, null = any
    public final String mutator;      // null, "if", "switch"
    public final String tooltip;
    public final List<Param> params;
    public final List<Row> rows;
    public final String codeTemplate;
    /** Library support: headers, global objects and helper functions this block needs. */
    public List<String> includes = new ArrayList<>();
    public List<String> globals = new ArrayList<>();
    public List<String> helpers = new ArrayList<>();
    /** Library Manager names of the libraries its headers come from (offered for install when missing). */
    public List<String> libraries = new ArrayList<>();
    /** For "mutator": "branches" (custom growing blocks): what each extra branch adds. */
    public Branches branches;
    /** The JSON this block was read from (null for blocks made in code). */
    public Map<String, Object> source;
    /** From the user's own library (or a sketch), not one of BlocklySwing's built-in blocks. */
    public boolean custom;
    /** Its category's colour (the block's own colour may differ). */
    public Color categoryColor;

    /**
     * Branches a custom block can grow with its gear, like else-if / case.
     * In {@code label}, {@code statement}, {@code code} and the param names,
     * "#" is the branch number: "else if {cond#}" → "else if {cond2}".
     * The block's own code places them with {branches} and {last}.
     */
    public static class Branches {
        public final String label, statement, code, add;
        public final List<Param> params;
        public final int start;
        public final String lastLabel, lastStatement, lastCode;
        public final boolean lastOn;

        public Branches(String label, String statement, String code, List<Param> params, int start, String add,
                String lastLabel, String lastStatement, String lastCode, boolean lastOn) {
            this.label = label;
            this.statement = statement == null || statement.isEmpty() ? null : statement;
            this.code = code == null ? "" : code;
            this.params = params;
            this.start = Math.max(0, start);
            this.add = add;
            this.lastLabel = lastLabel == null || lastLabel.isEmpty() ? null : lastLabel;
            this.lastStatement = lastStatement == null || lastStatement.isEmpty() ? null : lastStatement;
            this.lastCode = lastCode == null ? "" : lastCode;
            this.lastOn = lastOn;
        }

        /** "{cond#}" → "{cond3}", "do#" → "do3". */
        public static String number(String s, int i) {
            return s == null ? null : s.replace("#", String.valueOf(i));
        }
    }

    public BlockDefinition(String type, String label, String category, Color color,
            String shape, boolean hasPrev, boolean hasNext, boolean container,
            boolean global, String tooltip, List<Param> params, String codeTemplate) {
        this(type, label, category, color, shape, hasPrev, hasNext, global, false, false,
                null, null, tooltip, params, null, codeTemplate);
    }

    public BlockDefinition(String type, String label, String category, Color color,
            String shape, boolean hasPrev, boolean hasNext, boolean global, boolean loop,
            boolean function, String output, String mutator, String tooltip,
            List<Param> params, List<Row> rows, String codeTemplate) {
        this.type = type;
        this.label = label;
        this.category = category;
        this.color = color;
        this.shape = shape;
        this.hasPrev = hasPrev;
        this.hasNext = hasNext;
        this.global = global;
        this.loop = loop;
        this.function = function;
        this.output = (output == null || output.isEmpty()) ? null : output;
        this.mutator = (mutator == null || mutator.isEmpty()) ? null : mutator;
        this.tooltip = tooltip;
        this.params = params;
        this.codeTemplate = codeTemplate == null ? "" : codeTemplate;
        if (rows == null || rows.isEmpty()) {
            boolean kids = this.codeTemplate.contains("{children}") || "hat".equals(shape);
            rows = new ArrayList<>();
            rows.add(new Row(label, kids ? "children" : null));
        }
        this.rows = rows;
        boolean c = this.mutator != null;
        for (Row r : rows) {
            if (r.statement != null) {
                c = true;
            }
        }
        this.container = c;
    }

    public boolean isExpression() {
        return "expression".equals(shape);
    }

    public boolean isHat() {
        return "hat".equals(shape);
    }

    public Param param(String name) {
        for (Param p : params) {
            if (p.name.equals(name)) {
                return p;
            }
        }
        return null;
    }

    public boolean hasExpressionParam() {
        for (Param p : params) {
            if ("expression".equals(p.type)) {
                return true;
            }
        }
        return false;
    }

    /** Statement slot names, in row order. */
    public List<String> statementNames() {
        List<String> l = new ArrayList<>();
        for (Row r : rows) {
            if (r.statement != null) {
                l.add(r.statement);
            }
        }
        return l;
    }

    /**
     * Can an expression with output type {@code out} go into a socket that
     * checks {@code check}? Arduino C treats numbers and booleans alike, so
     * only String vs non-String is a real mismatch.
     */
    public static boolean compatible(String check, String out) {
        if (check == null || out == null) {
            return true;
        }
        boolean cs = "String".equals(check), os = "String".equals(out);
        return cs == os;
    }

    static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)\\}");

    /**
     * Fill a template in a single pass (a value containing "{x}" is never
     * substituted again). Unknown placeholders are left as-is.
     */
    public static String fill(String template, Map<String, String> values) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String v = values.get(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(v != null ? v : m.group(0)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public String generateCode(Map<String, String> values, String childrenCode) {
        java.util.Map<String, String> v = new java.util.LinkedHashMap<>(values);
        if (childrenCode != null && !v.containsKey("children")) {
            v.put("children", childrenCode);
        }
        return fill(codeTemplate, v);
    }

    /** Dropdown options may carry a description: "1 (forward)" → value "1". */
    public static String optionValue(String option) {
        if (option == null) {
            return "";
        }
        int k = option.indexOf(" (");
        return (k > 0 && option.endsWith(")")) ? option.substring(0, k) : option;
    }

    @Override
    public String toString() {
        return "BlockDefinition[" + type + "]";
    }
}
