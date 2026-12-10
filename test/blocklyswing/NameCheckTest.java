/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;
import static blocklyswing.TestSupport.*;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

/** Names typed into blocks must be declared; suggestions; renames. */
public class NameCheckTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(NameCheckTest.class);
    }

    @Test
    public void namesInExpressions() {
        assertEquals(Arrays.asList("x"), NameCheck.identifiers("x > 0"));
        assertEquals(Arrays.asList("count", "limit"), NameCheck.identifiers("count >= limit && count != 0"));
        // calls, members, constants, keywords, numbers and text are not variables
        assertEquals(Collections.emptyList(), NameCheck.identifiers("digitalRead(BUTTON_PIN) == HIGH"));
        assertEquals(Collections.emptyList(), NameCheck.identifiers("Serial.available() > 0 && WiFi.status() == WL_CONNECTED"));
        assertEquals(Collections.emptyList(), NameCheck.identifiers("millis() - 1000UL > 0x1F + 1.5f + 1e3"));
        assertEquals(Collections.emptyList(), NameCheck.identifiers("\"x > y\" + 'c' + true + sizeof(int)"));
        assertEquals(Arrays.asList("p", "obj"), NameCheck.identifiers("p->value + obj.member + Ns::thing"));
        assertEquals(Arrays.asList("val"), NameCheck.identifiers("(unsigned long)val * 2"));
        assertEquals(Arrays.asList("pins", "i"), NameCheck.identifiers("pins[i] + A0 + LED_BUILTIN"));
        assertEquals(Collections.emptyList(), NameCheck.identifiers(""));
        assertEquals(Collections.emptyList(), NameCheck.identifiers(null));
    }

    @Test
    public void declarationsInCode() {
        assertTrue(NameCheck.declaredIn("Adafruit_NeoPixel strip(8, 6, NEO_GRB + NEO_KHZ800);").contains("strip"));
        assertTrue(NameCheck.declaredIn("Servo myServo;\nint pins[] = {2, 3};").containsAll(Arrays.asList("myServo", "pins")));
        assertTrue(NameCheck.declaredIn("void blink(int times, float rate) {").containsAll(Arrays.asList("blink", "times", "rate")));
        assertTrue(NameCheck.declaredIn("#define LIMIT 10\nconst unsigned long t0 = 0;").containsAll(Arrays.asList("LIMIT", "t0")));
        assertFalse(NameCheck.declaredIn("return x;\nelse y = 1;").contains("x"));
    }

    @Test
    public void libraryObjectsFromBlocksAreKnown() {
        java.util.List<Block> all = new java.util.ArrayList<>();
        for (BlockDefinition d : defs().values()) {
            all.add(new Block(d, 0, 0)); // every block with its defaults
        }
        java.util.Set<String> known = NameCheck.declaredByBlocks(all);
        assertTrue(known.toString(), known.contains("strip") && known.contains("server"));
        for (Block b : all) {
            for (BlockDefinition.Param p : b.params()) {
                if (Workspace.isExpressionField(p, b)) {
                    for (String id : NameCheck.identifiers(b.paramValues.get(p.name))) {
                        // only the x / y placeholders should ever be unknown in a default
                        assertTrue(b.definition.type + "." + p.name + ": " + id, known.contains(id) || id.equals("x") || id.equals("y"));
                    }
                }
            }
        }
    }

    @Test
    public void suggestionsAndRenames() {
        assertEquals("test", NameCheck.closest("tset", Arrays.asList("test", "other")));
        assertEquals("count", NameCheck.closest("Count", Arrays.asList("count")));
        assertEquals("ledState", NameCheck.closest("ledStat", Arrays.asList("ledState")));
        assertNull(NameCheck.closest("x", Arrays.asList("test")));
        assertEquals("count > 0 && obj.x == \"x\" && count2", NameCheck.replaceName("x > 0 && obj.x == \"x\" && count2", "x", "count"));
    }

    @Test
    public void yourSketchIsFlaggedThenFixed() {
        Workspace ws = new Workspace();
        Block decl = nb("var_int");
        decl.paramValues.put("name", "test");
        ws.roots.add(decl);
        Block lp = nb("loop");
        ws.roots.add(lp);
        Block iff = nb("if");
        iff.paramValues.put("condition", "x > 0");
        lp.putStmt("children", iff);
        Block set = nb("var_assign");
        set.paramValues.put("name", "test");
        set.paramValues.put("value", "tset + 1");
        iff.putStmt("children", set);
        ws.validate();
        assertEquals(Collections.singleton("x"), iff.undeclared);
        assertEquals(Collections.singleton("tset"), set.undeclared);
        assertEquals("int", ws.typeOf("test"));

        iff.paramValues.put("condition", "test > 0");
        set.paramValues.put("value", "test + 1");
        ws.validate();
        assertTrue(iff.undeclared.isEmpty());
        assertTrue(set.undeclared.isEmpty());

        // rename reaches into typed expressions too
        ws.renameVariable("test", "count");
        assertEquals("count > 0", iff.paramValues.get("condition"));
        assertEquals("count + 1", set.paramValues.get("value"));
        assertEquals("count", decl.paramValues.get("name"));

        // a plugged-in block replaces the typed text: the text isn't checked
        iff.paramValues.put("condition", "nothing > 0");
        iff.plug("condition", nb("logic_boolean"));
        ws.validate();
        assertTrue(iff.undeclared.isEmpty());
    }

    @Test
    public void functionParametersAndLoopCountersAreKnown() {
        Workspace ws = new Workspace();
        Block fn = nb("func_def");
        fn.paramValues.put("name", "blink");
        fn.paramValues.put("params", "int times, float rate");
        ws.roots.add(fn);
        Block f = nb("for");
        fn.putStmt("children", f);
        Block d = nb("delay_ms");
        d.paramValues.put("ms", "rate * times * i");
        f.putStmt("children", d);
        ws.validate();
        assertTrue(d.undeclared.toString(), d.undeclared.isEmpty());
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String[] n : ws.namesAt(d)) {
            names.add(n[0] + ":" + n[1]);
        }
        assertTrue(names.toString(), names.containsAll(Arrays.asList("i:int", "times:int", "rate:float")));
    }

    @Test
    public void examplesAreClean() throws Exception {
        for (File f : Examples.allFiles(new File("examples"))) {
            Workspace ws = load(f.getPath());
            ws.validate();
            for (Block b : ws.allBlocks()) {
                assertTrue(f.getName() + " " + b.definition.type + " " + b.undeclared, b.undeclared.isEmpty());
            }
        }
    }

    @Test
    public void pickingAVariableReplacesThePlaceholder() {
        assertEquals(0, BlockCanvas.wordIndex("x > 0", "x"));
        assertEquals(13, BlockCanvas.wordIndex("maxx + p.x + x", "x")); // skips maxx and p.x
        Block iff = nb("if");
        iff.undeclared.add("x");
        assertEquals("myVar > 0", BlockCanvas.putName(iff, "x > 0", "myVar"));
        Block plain = nb("delay_ms");
        assertEquals("speed", BlockCanvas.putName(plain, "1000", "speed"));
    }

    @Test
    public void newBlocksUseTheSketchVariables() {
        BlockCanvas c = new BlockCanvas();
        c.setDefinitions(defs());
        Block i = nb("var_int");
        i.paramValues.put("name", "myVar");
        Block s = nb("var_float");
        s.paramValues.put("name", "speed");
        c.loadWorkspace(Arrays.asList(i, s));

        Block iff = nb("if");
        c.usePlaceholderVariables(iff);
        assertEquals("myVar > 0", iff.paramValues.get("condition"));
        Block and = nb("logic_and");
        c.usePlaceholderVariables(and);
        assertEquals("myVar", and.paramValues.get("a"));
        assertEquals("speed", and.paramValues.get("b")); // y → the second variable

        // only number-like variables in maths; text blocks take any
        BlockCanvas t = new BlockCanvas();
        t.setDefinitions(defs());
        t.getWorkspace().variables.put("name", "String"); // the only variable is text
        Block add = nb("math_add");
        t.usePlaceholderVariables(add);
        assertEquals("x", add.paramValues.get("a")); // no number variable: placeholder stays
        Block pr = nb("serial_println");
        t.usePlaceholderVariables(pr);
        assertEquals("name", pr.paramValues.get("value"));
    }

    @Test
    public void blocksThatNeedAnInitBlockSaySo() {
        defs();
        assertEquals("lcd_init", NameCheck.provider("lcd").type);
        assertEquals("neo_init", NameCheck.provider("strip").type);
        assertEquals("dht_init", NameCheck.provider("dht").type);
        assertEquals("web_begin", NameCheck.provider("server").type);

        BlockCanvas c = new BlockCanvas();
        c.setDefinitions(defs());
        Block setup = nb("setup");
        Block loop = nb("loop");
        Block clear = nb("lcd_clear");
        loop.putStmt("children", clear);
        c.loadWorkspace(Arrays.asList(setup, loop));
        Workspace ws = c.getWorkspace();
        ws.validate();
        assertEquals(Collections.singleton("lcd"), clear.needsInit.keySet());
        assertEquals(1, clear.blockers.size());

        c.addInitBlock(clear.needsInit.get("lcd")); // the quick fix
        ws.validate();
        assertTrue(clear.blockers.isEmpty());
        assertEquals("lcd_init", setup.stmts.get("children").definition.type);
    }

    @Test
    public void aValueFromAVoidFunctionIsRefused() {
        Workspace ws = new Workspace();
        Block fn = nb("func_def");
        fn.paramValues.put("name", "doIt"); // void
        Block loop = nb("loop");
        Block pr = nb("serial_println");
        Block call = nb("func_call_value");
        call.paramValues.put("name", "doIt");
        pr.plug("value", call);
        loop.putStmt("children", pr);
        ws.roots.addAll(Arrays.asList(fn, loop));
        ws.validate();
        assertEquals(1, call.blockers.size());
        fn.paramValues.put("rtype", "int");
        ws.validate();
        assertTrue(call.blockers.isEmpty());
    }
}
