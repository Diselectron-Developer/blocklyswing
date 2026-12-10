/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything on the canvas: block stacks, variables, sticky notes and the
 * trash. Also checks blocks for problems and attaches warnings to them.
 */
public class Workspace {

    public static final int MAX_TRASH = 32;

    /** Free-floating sticky note on the canvas. */
    public static final class Note {
        public int x, y, w = 200, h = 110;
        public String text = "";

        public Note(int x, int y, String text) {
            this.x = x;
            this.y = y;
            this.text = text;
        }
    }

    public final List<Block> roots = new ArrayList<>();
    /** User-created variables: name → C type. Auto-declared as globals. */
    public final Map<String, String> variables = new LinkedHashMap<>();
    public final List<Note> notes = new ArrayList<>();
    /** Deleted stacks as JSON, newest first. */
    public final List<String> trash = new ArrayList<>();
    /** Board menu choices for this sketch (menu id → option id), e.g. eesz=4M2M. */
    public final Map<String, String> boardOptions = new LinkedHashMap<>();
    /** The sketch's board, for checks that depend on it (set by the canvas). */
    public Board board;

    public static final String[] VAR_TYPES = {"int", "long", "unsigned long", "float", "bool", "byte", "char", "String"};

    public List<Block> allBlocks() {
        List<Block> l = new ArrayList<>();
        for (Block r : roots) {
            r.collect(l);
        }
        return l;
    }

    public Block findById(int id) {
        for (Block b : allBlocks()) {
            if (b.id == id) {
                return b;
            }
        }
        return null;
    }

    // ── Variables ────────────────────────────────────────────────────────────
    /** Created variables plus names declared by declaration blocks. */
    public List<String> variableNames() {
        Set<String> s = new LinkedHashSet<>(variables.keySet());
        for (Block b : allBlocks()) {
            if (isDeclaration(b)) {
                String n = b.paramValues.get("name");
                if (n != null && !n.isEmpty()) {
                    s.add(n);
                }
            }
        }
        return new ArrayList<>(s);
    }

    /**
     * Names usable inside {@code b} because an enclosing block declares them:
     * function parameters, a for-loop counter, a for-each item.
     */
    public static List<String> scopeNames(Block b) {
        List<String> out = new ArrayList<>();
        for (Block e = enclosingAny(b); e != null; e = enclosingAny(e)) {
            String t = e.definition.type;
            if (e.definition.function) {
                out.addAll(paramNames(e.paramValues.get("params")));
            } else if ("for".equals(t)) {
                out.add(e.paramValues.get("var"));
            } else if ("for_each".equals(t)) {
                out.add(e.paramValues.get("item"));
            }
        }
        return out;
    }

    /** "int a, float b[], String &c = x" → [a, b, c] */
    public static List<String> paramNames(String params) {
        List<String> out = new ArrayList<>();
        if (params == null) {
            return out;
        }
        java.util.regex.Pattern id = java.util.regex.Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)\\s*(\\[[^\\]]*\\])?\\s*$");
        for (String part : params.split(",")) {
            String p = part.replaceAll("=.*", "").trim();
            // need a type and a name: "int a", "float *p", "String &s"
            if (p.isEmpty() || !(p.contains(" ") || p.contains("*") || p.contains("&"))) {
                continue;
            }
            java.util.regex.Matcher m = id.matcher(p);
            if (m.find()) {
                out.add(m.group(1));
            }
        }
        return out;
    }

    /** Parameters of every function, by function name (for the toolbox). */
    public Map<String, List<String>> functionParams() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        for (Block b : allBlocks()) {
            if (b.definition.function && !b.disabled) {
                m.put(b.paramValues.get("name"), paramNames(b.paramValues.get("params")));
            }
        }
        return m;
    }

    public static boolean isDeclaration(Block b) {
        return b.definition.global && b.param("name") != null;
    }

    /** Names declared by a declaration block (not auto-declared then). */
    public Set<String> declaredNames() {
        Set<String> s = new LinkedHashSet<>();
        for (Block b : allBlocks()) {
            if (isDeclaration(b) && !b.isEffectivelyDisabled()) {
                s.add(b.paramValues.get("name"));
            }
        }
        return s;
    }

    public List<Block> usesOfVariable(String name) {
        List<Block> l = new ArrayList<>();
        for (Block b : allBlocks()) {
            for (BlockDefinition.Param p : b.params()) {
                if (("variable".equals(p.type) || (isDeclaration(b) && "name".equals(p.name)))
                        && name.equals(b.paramValues.get(p.name))) {
                    l.add(b);
                    break;
                }
            }
        }
        return l;
    }

    /** Rename everywhere; returns the number of blocks changed. */
    public int renameVariable(String from, String to) {
        int n = 0;
        if (variables.containsKey(from)) {
            Map<String, String> copy = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : variables.entrySet()) {
                copy.put(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
            }
            variables.clear();
            variables.putAll(copy);
        }
        for (Block b : allBlocks()) {
            boolean changed = false;
            for (BlockDefinition.Param p : b.params()) {
                String v = b.paramValues.get(p.name);
                if (("variable".equals(p.type) || (isDeclaration(b) && "name".equals(p.name)))
                        && from.equals(v)) {
                    b.paramValues.put(p.name, to);
                    changed = true;
                } else if (v != null && isExpressionField(p, b)) { // "x > 0" → "count > 0"
                    String r = NameCheck.replaceName(v, from, to);
                    if (!r.equals(v)) {
                        b.paramValues.put(p.name, r);
                        changed = true;
                    }
                }
            }
            if (changed) {
                n++;
            }
        }
        return n;
    }

    // ── Functions ────────────────────────────────────────────────────────────
    public List<String> functionNames() {
        List<String> l = new ArrayList<>();
        for (Block b : allBlocks()) {
            if (b.definition.function) {
                String n = b.paramValues.get("name");
                if (n != null && !n.isEmpty() && !l.contains(n)) {
                    l.add(n);
                }
            }
        }
        return l;
    }

    // ── Trash ────────────────────────────────────────────────────────────────
    public void toTrash(Block stackTop, String board) {
        List<Block> one = new ArrayList<>();
        one.add(stackTop);
        trash.add(0, WorkspaceIO.toJson(one, board));
        while (trash.size() > MAX_TRASH) {
            trash.remove(trash.size() - 1);
        }
    }

    // ── Validation ───────────────────────────────────────────────────────────
    /** Recompute every block's warnings. */
    public void validate() {
        List<Block> all = allBlocks();
        for (Block b : all) {
            b.warnings.clear();
            b.undeclared.clear();
            b.blockers.clear();
            b.needsInit.clear();
        }
        Set<String> vars = new LinkedHashSet<>(variableNames());
        List<String> funcs = functionNames();

        int setups = 0, loops = 0;
        Map<String, Integer> funcCount = new LinkedHashMap<>();
        for (Block r : roots) {
            if (r.disabled) {
                continue;
            }
            String t = r.definition.type;
            if ("setup".equals(t) && ++setups > 1) {
                r.warnings.add(Msg.t("w.setupTwice", "Only one setup() is allowed — this one is ignored"));
            }
            if ("loop".equals(t) && ++loops > 1) {
                r.warnings.add(Msg.t("w.loopTwice", "Only one loop() is allowed — this one is ignored"));
            }
            if (r.definition.function) {
                String n = r.paramValues.get("name");
                int c = funcCount.containsKey(n) ? funcCount.get(n) + 1 : 1;
                funcCount.put(n, c);
                if (c > 1) {
                    r.warnings.add(Msg.f("w.fnTwice", "Another function is already named '{0}'", n));
                }
            }
            if (!r.definition.isHat() && !r.isExpression() && !allGlobal(r)) {
                r.warnings.add(Msg.t("w.loose", "Not inside setup(), loop() or a function — this code won't run"));
            }
            if (r.isExpression()) {
                r.warnings.add(Msg.t("w.unplugged", "Not plugged into anything — drop it into a socket"));
            }
        }

        for (Block b : all) {
            if (b.isEffectivelyDisabled()) {
                b.warnings.clear();
                continue;
            }
            String t = b.definition.type;
            if (("break".equals(t) || "continue".equals(t)) && !insideLoop(b, "break".equals(t))) {
                b.warnings.add("break".equals(t)
                        ? Msg.t("w.break", "'break' only works inside a loop or switch")
                        : Msg.f("w.loopOnly", "'{0}' only works inside a loop", t));
            }
            if ("return".equals(t)) {
                Block f = enclosing(b, true);
                String val = b.inputs.containsKey("value") ? "x" : b.paramValues.get("value");
                boolean hasValue = val != null && !val.trim().isEmpty();
                if (f == null && hasValue) {
                    b.warnings.add(Msg.t("w.returnTop", "setup() and loop() can't return a value — use it inside a function"));
                } else if (f != null && hasValue && "void".equals(f.paramValues.get("rtype"))) {
                    b.warnings.add(Msg.t("w.returnVoid", "This function returns void — remove the value or change its return type"));
                }
            }
            for (BlockDefinition.Param p : b.params()) {
                String v = b.paramValues.get(p.name);
                if ("variable".equals(p.type) && !vars.contains(v) && !scopeNames(b).contains(v)) {
                    b.warnings.add(Msg.f("w.noVar", "Variable '{0}' doesn't exist — create it in Variables", v));
                    b.undeclared.add(v == null ? "" : v);
                }
                if ("function".equals(p.type) && !funcs.contains(v)) {
                    b.warnings.add(Msg.f("w.noFn", "No function named '{0}'", v));
                }
            }
        }
        checkExpressions(all, vars, funcs);
        checkObjectsAndCalls(all);
        checkLibraries(all);
    }

    /** Field types whose text is C++ that may use variables. */
    static boolean isExpressionField(BlockDefinition.Param p, Block b) {
        return "expression".equals(p.type)
                || "free".equals(p.type) && "args".equals(p.name); // a function call's arguments
    }

    /** Names typed into expression fields ("x > 0") must be declared somewhere. */
    private void checkExpressions(List<Block> all, Set<String> vars, List<String> funcs) {
        Set<String> known = new java.util.HashSet<>(vars);
        known.addAll(funcs);
        known.addAll(NameCheck.declaredByBlocks(all));
        for (Block b : all) {
            if (b.isEffectivelyDisabled()) {
                continue;
            }
            List<String> scoped = null;
            for (BlockDefinition.Param p : b.params()) {
                if (!isExpressionField(p, b) || b.inputs.containsKey(p.name)) {
                    continue; // a plugged-in block is checked on its own
                }
                for (String id : NameCheck.identifiers(b.paramValues.get(p.name))) {
                    if (known.contains(id)) {
                        continue;
                    }
                    if (scoped == null) {
                        scoped = scopeNames(b);
                    }
                    if (!scoped.contains(id) && b.undeclared.add(id)) {
                        b.warnings.add(Msg.f("w.undeclared", "'{0}' isn't declared — right-click to declare it or pick another name", id));
                    }
                }
            }
        }
    }

    /**
     * Blocks that use lcd / strip / dht / server need the block that creates
     * it; a value can't come from a function that returns nothing (void).
     */
    private void checkObjectsAndCalls(List<Block> all) {
        Set<String> made = NameCheck.declaredByBlocks(all);
        Map<String, String> returns = new java.util.HashMap<>();
        for (Block b : all) {
            if (b.definition.function && !b.isEffectivelyDisabled()) {
                returns.put(b.paramValues.get("name"), b.paramValues.get("rtype"));
            }
        }
        for (Block b : all) {
            if (b.isEffectivelyDisabled()) {
                continue;
            }
            for (String obj : NameCheck.objectsUsed(b)) {
                if (!made.contains(obj)) {
                    BlockDefinition p = NameCheck.provider(obj);
                    String msg = Msg.f("w.needsInit", "Needs a '{0}' block (it creates '{1}'): right-click to add one", NameCheck.shortLabel(p), obj);
                    b.needsInit.put(obj, p);
                    b.blockers.add(msg);
                    b.warnings.add(msg);
                }
            }
            if ("func_call_value".equals(b.definition.type)) {
                String fn = b.paramValues.get("name");
                if (fn != null && "void".equals(returns.get(fn))) {
                    String msg = Msg.f("w.voidValue", "'{0}' returns nothing (void): give it a return type, or use the plain call block", fn);
                    b.blockers.add(msg);
                    b.warnings.add(msg);
                }
            }
        }
    }

    /** The type a variable was declared with ("int", "float", "Servo"…), or null. */
    public String typeOf(String name) {
        if (name == null) {
            return null;
        }
        if (variables.containsKey(name)) {
            return variables.get(name);
        }
        for (Block b : allBlocks()) {
            if (isDeclaration(b) && name.equals(b.paramValues.get("name"))) {
                String t = b.definition.codeTemplate;
                int k = t.indexOf("{name}");
                String before = k > 0 ? t.substring(0, k).trim() : "";
                before = before.replaceAll("^(?:const|static|volatile)\\s+", "");
                return before.isEmpty() || before.contains("{") ? null : before;
            }
        }
        return null;
    }

    /**
     * Everything usable at {@code b}, with its type ([name, type or ""]):
     * the variables, then the block's function parameters and loop
     * counters. For dropdowns and suggestions.
     */
    public List<String[]> namesAt(Block b) {
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String v : variableNames()) {
            if (seen.add(v)) {
                String t = typeOf(v);
                out.add(new String[]{v, t == null ? "" : t});
            }
        }
        if (b != null) {
            for (Block e = enclosingAny(b); e != null; e = enclosingAny(e)) {
                String t = e.definition.type;
                if (e.definition.function) {
                    String params = e.paramValues.get("params");
                    if (params != null) {
                        for (String part : params.split(",")) {
                            List<String> one = paramNames(part);
                            if (!one.isEmpty() && seen.add(one.get(0))) {
                                String type = part.replaceAll("=.*", "").trim();
                                type = type.substring(0, Math.max(0, type.lastIndexOf(one.get(0)))).replaceAll("[\\s&*]+$", "").trim();
                                out.add(new String[]{one.get(0), type});
                            }
                        }
                    }
                } else if ("for".equals(t) && e.paramValues.get("var") != null && seen.add(e.paramValues.get("var"))) {
                    out.add(new String[]{e.paramValues.get("var"), "int"});
                } else if ("for_each".equals(t) && e.paramValues.get("item") != null && seen.add(e.paramValues.get("item"))) {
                    String arr = typeOf(e.paramValues.get("array"));
                    out.add(new String[]{e.paramValues.get("item"), arr == null ? "" : arr.replace("[]", "")});
                }
            }
        }
        return out;
    }

    /** Warn on blocks whose library isn't installed (only when Arduino was found). */
    private void checkLibraries(List<Block> all) {
        ArduinoEnv env = ArduinoEnv.current;
        if (env == null || !env.found() || board == null) {
            return;
        }
        for (Block b : all) {
            if (b.isEffectivelyDisabled()) {
                continue;
            }
            java.util.Set<String> unnamed = new java.util.LinkedHashSet<>();
            for (String lib : env.missingLibraries(b.definition, board, unnamed)) {
                b.warnings.add(Msg.f("w.noLib2", "The \"{0}\" library isn't installed: Verify offers to install it (or Sketch → Install missing libraries)", lib));
            }
            for (String h : unnamed) {
                b.warnings.add(Msg.f("w.noHeader", "{0} wasn't found in your Arduino libraries or this board's core", h));
            }
        }
    }

    private boolean allGlobal(Block root) {
        for (Block b = root; b != null; b = b.next) {
            if (!b.definition.global) {
                return false;
            }
        }
        return true;
    }

    /** Nearest enclosing loop (or switch, for break). Stops at functions. */
    private static boolean insideLoop(Block b, boolean allowSwitch) {
        for (Block e = enclosingAny(b); e != null; e = enclosingAny(e)) {
            if (e.definition.loop || (allowSwitch && "switch".equals(e.definition.mutator))) {
                return true;
            }
            if (e.definition.function || e.definition.isHat()) {
                return false;
            }
        }
        return false;
    }

    /** Enclosing function definition (if {@code fn}) of b, or null. */
    private static Block enclosing(Block b, boolean fn) {
        for (Block e = enclosingAny(b); e != null; e = enclosingAny(e)) {
            if (e.definition.function) {
                return e;
            }
        }
        return null;
    }

    /** The block whose slot (or socket) holds b's chain. */
    static Block enclosingAny(Block b) {
        Block h = b;
        while (h.parent != null && h.parentInput == null && h.parentStmt == null) {
            h = h.parent;
        }
        return h.parent;
    }
}
