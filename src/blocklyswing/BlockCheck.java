/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Block Editor's rules for a block's JSON: errors stop it being saved,
 * warnings are advice. Kept apart from the window so it can be tested.
 */
final class BlockCheck {

    final List<String> errors = new ArrayList<>();
    final List<String> warnings = new ArrayList<>();

    static final Set<String> SHAPES = new HashSet<>(Arrays.asList("statement", "expression", "hat", "terminal"));
    static final Set<String> PARAM_TYPES = new LinkedHashSet<>(Arrays.asList("number", "text", "string", "expression",
            "dropdown", "pin", "checkbox", "colour", "variable", "function", "constant", "free"));
    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList("children", "branches", "last", "__id"));
    private static final Pattern ID = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern MARK = Pattern.compile("\\{([^{}]*)\\}");

    /** {@code taken}: block types already used by other blocks (built-in or yours). */
    static BlockCheck of(Map<String, Object> b, Set<String> taken) {
        BlockCheck c = new BlockCheck();
        c.run(b, taken);
        return c;
    }

    boolean ok() {
        return errors.isEmpty();
    }

    private void err(String key, String en, Object... a) {
        errors.add(Msg.f(key, en, a));
    }

    private void warn(String key, String en, Object... a) {
        warnings.add(Msg.f(key, en, a));
    }

    private void run(Map<String, Object> b, Set<String> taken) {
        String type = MiniJson.str(b, "type", "").trim();
        if (type.isEmpty()) {
            err("bc.noType", "Give the block an id (letters, digits, _).");
        } else if (!ID.matcher(type).matches()) {
            err("bc.badType", "The id '{0}' can only have letters, digits and _ (not first).", type);
        } else if (taken.contains(type)) {
            err("bc.takenType", "The id '{0}' is already used by another block.", type);
        }
        String label = MiniJson.str(b, "label", "").trim();
        if (label.isEmpty()) {
            err("bc.noLabel", "The label is empty: it's what the block shows.");
        }
        String shape = MiniJson.str(b, "shape", "statement");
        if (!SHAPES.contains(shape)) {
            err("bc.badShape", "Unknown shape '{0}'.", shape);
        }
        String code = MiniJson.str(b, "code", "");
        String mutator = MiniJson.str(b, "mutator", "");

        // params
        Set<String> params = new LinkedHashSet<>();
        for (Object o : MiniJson.arr(b.get("params"))) {
            Map<String, Object> p = MiniJson.obj(o);
            if (p == null) {
                continue;
            }
            String n = MiniJson.str(p, "name", "").trim();
            String pt = MiniJson.str(p, "type", "expression");
            if (!ID.matcher(n).matches()) {
                err("bc.badParam", "A field name '{0}' can only have letters, digits and _.", n);
            } else if (RESERVED.contains(n)) {
                err("bc.reservedParam", "'{0}' is used by BlocklySwing itself: pick another field name.", n);
            } else if (!params.add(n)) {
                err("bc.dupParam", "Two fields are called '{0}'.", n);
            }
            if (!PARAM_TYPES.contains(pt)) {
                err("bc.badParamType", "Field '{0}' has an unknown type '{1}'.", n, pt);
            }
            if ("dropdown".equals(pt) && MiniJson.arr(p.get("options")).isEmpty()) {
                err("bc.noOptions", "The dropdown '{0}' needs at least one option.", n);
            }
        }

        // statement slots
        Set<String> slots = new LinkedHashSet<>();
        List<String> rowLabels = new ArrayList<>();
        for (Object o : MiniJson.arr(b.get("rows"))) {
            Map<String, Object> r = MiniJson.obj(o);
            if (r == null) {
                continue;
            }
            rowLabels.add(MiniJson.str(r, "label", ""));
            String st = MiniJson.str(r, "statement", "");
            if (!st.isEmpty()) {
                if (!ID.matcher(st).matches()) {
                    err("bc.badSlot", "A slot name '{0}' can only have letters, digits and _.", st);
                } else if (!slots.add(st) || params.contains(st)) {
                    err("bc.dupSlot", "The name '{0}' is used twice.", st);
                }
                if (!code.contains("{" + st + "}")) {
                    warn("bc.slotUnused", "The slot '{0}' isn't in the code, so blocks put there do nothing.", st);
                }
            }
        }
        if (rowLabels.isEmpty() && (code.contains("{children}") || "hat".equals(shape))) {
            slots.add("children");
        }
        if ("expression".equals(shape) && !slots.isEmpty()) {
            err("bc.exprSlot", "A value block can't hold other blocks: remove its slots, or make it a statement.");
        }
        if ("hat".equals(shape) && slots.isEmpty() && !"branches".equals(mutator)) {
            err("bc.hatSlot", "A top block (like setup) needs a slot: put {children} in its code.");
        }

        // growing branches
        Set<String> allowed = new HashSet<>(params);
        allowed.addAll(slots);
        allowed.add("children");
        allowed.add("__id");
        if ("branches".equals(mutator)) {
            Map<String, Object> br = MiniJson.obj(b.get("branches"));
            if (br == null) {
                err("bc.noBranches", "Growing branches are on, but not set up.");
            } else {
                Set<String> bp = new HashSet<>();
                for (Object o : MiniJson.arr(br.get("params"))) {
                    Map<String, Object> p = MiniJson.obj(o);
                    String n = p == null ? "" : MiniJson.str(p, "name", "").trim();
                    if (!ID.matcher(n).matches() || params.contains(n) || !bp.add(n)) {
                        err("bc.badBranchParam", "Branch field '{0}' needs a new name (letters, digits, _).", n);
                    }
                }
                String st = MiniJson.str(br, "statement", "");
                String bl = MiniJson.str(br, "label", "");
                String bc = MiniJson.str(br, "code", "");
                if (bl.trim().isEmpty()) {
                    err("bc.branchLabel", "Each branch needs a label (e.g. else if {cond#}).");
                }
                if (bc.trim().isEmpty()) {
                    err("bc.branchCode", "Each branch needs code (e.g. \" else if ({cond#}) {\\n{do#}}\").");
                }
                if (!code.contains("{branches}")) {
                    err("bc.noBranchesMark", "Put {branches} in the block's code where the branches go.");
                }
                Set<String> inBranch = new HashSet<>(allowed);
                for (String p : bp) {
                    inBranch.add(p + "#");
                }
                if (!st.isEmpty()) {
                    inBranch.add(st + "#");
                }
                unknown(bl, inBranch, "bc.unknownBranch");
                unknown(bc, inBranch, "bc.unknownBranch");
                Map<String, Object> last = MiniJson.obj(br.get("last"));
                if (last != null) {
                    String ls = MiniJson.str(last, "statement", "");
                    Set<String> inLast = new HashSet<>(allowed);
                    if (!ls.isEmpty()) {
                        inLast.add(ls);
                    }
                    if (MiniJson.str(last, "label", "").trim().isEmpty()) {
                        err("bc.lastLabel", "The last branch needs a label (e.g. else).");
                    }
                    if (!code.contains("{last}")) {
                        err("bc.noLastMark", "Put {last} in the block's code where the last branch goes.");
                    }
                    unknown(MiniJson.str(last, "code", ""), inLast, "bc.unknownBranch");
                }
            }
            allowed.add("branches");
            allowed.add("last");
        } else if (!mutator.isEmpty() && !"if".equals(mutator) && !"switch".equals(mutator)) {
            err("bc.badMutator", "Unknown kind of growing block '{0}'.", mutator);
        }

        // placeholders
        unknown(label, allowed, "bc.unknownLabel");
        for (String rl : rowLabels) {
            unknown(rl, allowed, "bc.unknownLabel");
        }
        if (code.trim().isEmpty() && !"if".equals(mutator) && !"switch".equals(mutator)) {
            err("bc.noCode", "The code is empty: write the Arduino code this block makes.");
        }
        unknown(code, allowed, "bc.unknownCode");
        for (String key : new String[]{"globals", "helpers", "includes"}) {
            for (Object o : MiniJson.arr(b.get(key))) {
                unknown(String.valueOf(o), allowed, "bc.unknownCode");
            }
        }
        String branchCode = "";
        Map<String, Object> brm = MiniJson.obj(b.get("branches"));
        if (brm != null) {
            branchCode = MiniJson.str(brm, "code", "");
            Map<String, Object> lm = MiniJson.obj(brm.get("last"));
            branchCode += lm == null ? "" : MiniJson.str(lm, "code", "");
        }
        for (String p : params) {
            boolean used = code.contains("{" + p + "}") || branchCode.contains("{" + p + "}");
            for (String key : new String[]{"globals", "helpers"}) {
                for (Object o : MiniJson.arr(b.get(key))) {
                    used |= String.valueOf(o).contains("{" + p + "}");
                }
            }
            if (!used) {
                warn("bc.paramUnused", "The field '{0}' isn't used in the code.", p);
            }
        }
        if ("expression".equals(shape) && code.trim().endsWith(";")) {
            warn("bc.exprSemicolon", "A value block's code usually has no ';' at the end (it goes inside other code).");
        }
        if ("statement".equals(shape) && !code.trim().isEmpty() && slots.isEmpty() && !"branches".equals(mutator)
                && !code.trim().endsWith(";") && !code.trim().endsWith("}")) {
            warn("bc.stmtSemicolon", "A statement's code usually ends with ';'.");
        }
    }

    /** Every {name} in {@code text} must be allowed ({@code {@board}} names are fine). */
    private void unknown(String text, Set<String> allowed, String key) {
        Matcher m = MARK.matcher(text);
        Set<String> seen = new HashSet<>();
        while (m.find()) {
            String n = m.group(1);
            if (n.startsWith("@") || allowed.contains(n) || !seen.add(n)) {
                continue;
            }
            if (!ID.matcher(n.replace("#", "")).matches()) {
                continue; // C++ braces like "{ 1, 2 }" are not placeholders
            }
            errors.add(Msg.f(key, "{{0}} isn't a field or slot of this block.", n));
        }
    }
}
