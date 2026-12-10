/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A small sketch built around one block, as a user would use it: variables
 * x and y, an array "pins", a function "myFunction", setup() and loop(), the
 * block where it belongs (an expression goes into Serial.println), and any
 * init block it needs. Used by the Block Editor's preview / Test and by the
 * all-blocks test.
 */
final class SampleSketch {

    private SampleSketch() {
    }

    static Workspace build(Map<String, BlockDefinition> defs, BlockDefinition def) {
        Workspace ws = new Workspace();
        Block x = new Block(defs.get("var_int"), 0, 0);
        x.paramValues.put("name", "x");
        Block y = new Block(defs.get("var_int"), 0, 0);
        y.paramValues.put("name", "y");
        Block setup = new Block(defs.get("setup"), 0, 0);
        Block loop = new Block(defs.get("loop"), 0, 0);
        ws.roots.addAll(Arrays.asList(x, y, new Block(defs.get("array_init"), 0, 0),
                new Block(defs.get("func_def"), 0, 0), setup, loop));
        String t = def.type;
        Block target = new Block(def, 0, 0);
        for (BlockDefinition.Param p : target.params()) { // reference fields: point them at what exists
            String v = target.paramValues.get(p.name);
            if (v != null && !v.isEmpty()) {
                continue;
            }
            if ("variable".equals(p.type)) {
                target.paramValues.put(p.name, t.startsWith("array_") || t.equals("for_each") ? "pins" : "x");
            } else if ("function".equals(p.type)) {
                target.paramValues.put(p.name, "myFunction");
            }
        }
        String body = loop.statementNames().get(0);
        if (t.equals("setup") || t.equals("loop")) {
            return ws;
        } else if (def.function) {
            target.paramValues.put("name", "other");
            ws.roots.add(target);
        } else if (def.isHat()) {
            ws.roots.add(target);
        } else if (Workspace.isDeclaration(target) && target.param("name") != null) {
            target.paramValues.put("name", "t_" + t);
            ws.roots.add(target);
        } else if (t.equals("break") || t.equals("continue")) {
            Block rep = new Block(defs.get("repeat"), 0, 0);
            loop.putStmt(body, rep);
            rep.putStmt(rep.statementNames().get(0), target);
        } else if (t.equals("return")) {
            Block f = new Block(defs.get("func_def"), 0, 0);
            f.paramValues.put("name", "giveInt");
            f.paramValues.put("rtype", "int");
            ws.roots.add(f);
            f.putStmt(f.statementNames().get(0), target);
        } else if (def.isExpression()) {
            Block pr = new Block(defs.get("serial_println"), 0, 0);
            pr.plug("value", target);
            loop.putStmt(body, pr);
        } else {
            loop.putStmt(body, target);
        }
        if (t.equals("func_call_value")) { // a value needs a function that returns one
            Block f = new Block(defs.get("func_def"), 0, 0);
            f.paramValues.put("name", "giveInt");
            f.paramValues.put("rtype", "int");
            f.putStmt(f.statementNames().get(0), new Block(defs.get("return"), 0, 0));
            ws.roots.add(f);
            target.paramValues.put("name", "giveInt");
        }
        ws.validate(); // the init blocks it needs, as the quick fix adds them
        Set<BlockDefinition> inits = new LinkedHashSet<>();
        for (Block b : ws.allBlocks()) {
            inits.addAll(b.needsInit.values());
        }
        List<Block> made = new java.util.ArrayList<>();
        for (BlockDefinition pd : inits) {
            made.add(new Block(pd, 0, 0));
        }
        if (t.equals("car_drive") && defs.containsKey("motor_l298n")) { // the car's two motors
            for (String side : new String[]{"left", "right"}) {
                Block m = new Block(defs.get("motor_l298n"), 0, 0);
                m.paramValues.put("name", target.paramValues.get(side));
                if (side.equals("right")) {
                    m.paramValues.put("in1", "12");
                    m.paramValues.put("in2", "13");
                    m.paramValues.put("en", "6");
                }
                made.add(m);
            }
        }
        for (Block ib : made) {
            String slot = setup.statementNames().get(0);
            Block first = setup.stmts.get(slot);
            setup.putStmt(slot, ib);
            if (first != null) {
                ib.setNext(first);
            }
        }
        ws.validate();
        return ws;
    }
}
