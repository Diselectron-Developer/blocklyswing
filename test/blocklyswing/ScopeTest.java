/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;
import static blocklyswing.TestSupport.*;

import java.util.Arrays;
import org.junit.Test;

public class ScopeTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(ScopeTest.class);
    }


    @Test
    public void parameterNamesAreParsed() {
        assertEquals(Arrays.asList("a", "b", "c", "name"),
                Workspace.paramNames("int a, float b[], String &c = \"x\", const char *name"));
        assertTrue(Workspace.paramNames("").isEmpty());
        assertTrue(Workspace.paramNames("void").isEmpty());
    }

    @Test
    public void scopedVariables() {
        Workspace ws = new Workspace();
        Block fn = nb("func_def");
        fn.paramValues.put("name", "blink");
        fn.paramValues.put("params", "int times, int ms");
        ws.roots.add(fn);
        Block rep = nb("repeat");
        rep.paramValues.put("times", "times");
        fn.putStmt("children", rep);
        Block d = nb("delay_ms");
        Block g = nb("var_get");
        g.paramValues.put("name", "ms");
        d.plug("ms", g);
        rep.putStmt("children", d);
        ws.roots.add(nb("array_init"));
        Block lp = nb("loop");
        ws.roots.add(lp);
        Block fe = nb("for_each");
        fe.paramValues.put("array", "pins");
        lp.putStmt("children", fe);
        Block aw = nb("analog_write");
        Block item = nb("var_get");
        item.paramValues.put("name", "item");
        aw.plug("value", item);
        fe.putStmt("children", aw);
        Block outside = nb("var_get");
        outside.paramValues.put("name", "item");
        Block d2 = nb("delay_ms");
        d2.plug("ms", outside);
        fe.setNext(d2);
        ws.validate();

        assertTrue("function param usable", g.warnings.isEmpty());
        assertTrue("for-each item usable inside", item.warnings.isEmpty());
        assertFalse("item not usable after the loop", outside.warnings.isEmpty());
        assertEquals(Arrays.asList("times", "ms"), ws.functionParams().get("blink"));
        String c = code(ws, Board.fallbackUno());
        assertTrue(c.contains("for (auto &item : pins) {"));
        assertTrue(c.contains("int pins[] = { 2, 3, 4 };"));
    }
}
