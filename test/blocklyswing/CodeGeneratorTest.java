/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;
import static blocklyswing.TestSupport.*;

import org.junit.Before;
import org.junit.Test;

public class CodeGeneratorTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(CodeGeneratorTest.class);
    }


    private Workspace ws;
    private Block loop, iff, sw, dw, br, vg, ret, call, ev;
    private CodeGenerator.Result res;

    @Before
    public void build() {
        ws = new Workspace();
        ws.variables.put("count", "int");
        loop = nb("loop");
        ws.roots.add(loop);
        iff = nb("if");
        iff.addElseIf();
        iff.setElse(true);
        Block gt = nb("logic_gt");
        vg = nb("var_get");
        vg.paramValues.put("name", "count");
        gt.plug("a", vg);
        gt.paramValues.put("b", "10");
        iff.plug("condition", gt);
        iff.paramValues.put("condition1", "count == 5");
        Block s1 = nb("serial_println");
        s1.paramValues.put("value", "\"big\"");
        iff.putStmt("children", s1);
        Block s2 = nb("serial_println");
        s2.paramValues.put("value", "\"five\"");
        iff.putStmt("do1", s2);
        Block inc = nb("var_increment");
        inc.paramValues.put("name", "count");
        iff.putStmt("else", inc);
        loop.putStmt("children", iff);
        sw = nb("switch");
        sw.paramValues.put("value", "count");
        sw.addCase();
        Block d1 = nb("delay_ms");
        d1.paramValues.put("ms", "1");
        sw.putStmt("case1", d1);
        iff.setNext(sw);
        dw = nb("do_while");
        dw.paramValues.put("condition", "count < 3");
        br = nb("break");
        dw.putStmt("children", br);
        dw.comment = "keep going\nuntil three";
        sw.setNext(dw);
        Block rp = nb("repeat");
        rp.disabled = true;
        dw.setNext(rp);
        call = nb("func_call");
        call.paramValues.put("name", "blink");
        call.paramValues.put("args", "3");
        rp.setNext(call);
        Block fn = nb("func_def");
        fn.paramValues.put("name", "blink");
        fn.paramValues.put("params", "int n");
        ws.roots.add(fn);
        ret = nb("return");
        fn.putStmt("children", ret);
        ev = nb("every_ms");
        ev.paramValues.put("ms", "500");
        call.setNext(ev);
        for (Block r : ws.roots) {
            r.layout();
        }
        ws.validate();
        res = new CodeGenerator().generate(ws, board("Uno"), true);
    }

    @Test
    public void blockDefinitionsLoadCleanly() {
        assertTrue(BlockLoader.getWarnings().toString(), BlockLoader.getWarnings().isEmpty());
    }

    @Test
    public void ifElseIfElse() {
        assertTrue(res.code.contains("  if (count > 10) {\n    Serial.println(\"big\");\n  } else if (count == 5) {\n"
                + "    Serial.println(\"five\");\n  } else {\n    count++;\n  }"));
    }

    @Test
    public void switchWithCases() {
        assertTrue(res.code.contains("  switch (count) {\n    case 1:\n      delay(1);\n      break;\n    case 2:\n"
                + "      break;\n    default:\n      break;\n  }"));
    }

    @Test
    public void doWhileWithComment() {
        assertTrue(res.code.contains("  // keep going\n  // until three\n  do {\n    break;\n  } while (count < 3);"));
    }

    @Test
    public void disabledBlocksAreSkipped() {
        assertFalse(res.code.contains("_i"));
    }

    @Test
    public void globalsPrototypesAndTimers() {
        assertTrue(res.code.contains("int count = 0;"));
        assertTrue(res.code.contains("void blink(int n);"));
        assertTrue(res.code.contains("static unsigned long _t" + ev.codeId + " = 0;"));
    }

    @Test
    public void warnings() {
        assertEquals(1, ret.warnings.size());
        assertTrue(br.warnings.isEmpty() && vg.warnings.isEmpty() && call.warnings.isEmpty());
        Block lone = nb("break");
        Block setup = nb("setup");
        ws.roots.add(setup);
        setup.putStmt("children", lone);
        Block bad = nb("var_get");
        bad.paramValues.put("name", "nope");
        ws.roots.add(bad);
        ws.validate();
        assertEquals("break outside loop", 1, lone.warnings.size());
        assertEquals("unknown var + loose expression", 2, bad.warnings.size());
    }

    @Test
    public void codeRangesPointAtBlocks() {
        int[] r = res.ranges.get(sw.id);
        assertNotNull(r);
        assertTrue(res.code.substring(r[0], r[1]).startsWith("switch (count)"));
        int[] r2 = res.ranges.get(vg.id);
        assertEquals("count", res.code.substring(r2[0], r2[1]));
    }

    @Test
    public void parenthesesOnlyWhereNeeded() {
        Block eq = nb("logic_eq");
        eq.plug("b", nb("bit_and"));
        assertEquals("(x == (x & 0xFF))", eq.generateCode());
        Block aw = nb("analog_write");
        aw.plug("value", nb("math_add"));
        assertEquals("analogWrite(9, x + 1);", aw.generateCode());
        Block ch = nb("var_change");
        ch.plug("delta", nb("math_mul"));
        ch.paramValues.put("name", "n");
        assertEquals("n += x * 2;", ch.generateCode());
    }
}
