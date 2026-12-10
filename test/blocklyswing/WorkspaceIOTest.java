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
import org.junit.Test;

public class WorkspaceIOTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(WorkspaceIOTest.class);
    }


    private static String norm(String c) {
        return c.replaceAll("_t\\d+", "_t").replaceAll("_i\\d+", "_i");
    }

    @Test
    public void examplesRoundTrip() throws Exception {
        for (File f : Examples.allFiles(new File("examples"))) {
            Workspace ws = load(f.getPath());
            assertFalse(f.getName(), ws.roots.isEmpty());
            String json = WorkspaceIO.toJson(ws, "Arduino Uno");
            WorkspaceIO.Result r = WorkspaceIO.fromJson(json, defs());
            assertTrue(r.warnings.toString(), r.warnings.isEmpty());
            Workspace w2 = new Workspace();
            w2.roots.addAll(r.roots);
            w2.variables.putAll(r.variables);
            assertEquals(f.getName(), norm(code(ws, Board.fallbackUno())), norm(code(w2, Board.fallbackUno())));
            assertEquals("Arduino Uno", r.board);
        }
    }

    @Test
    public void unknownBlockTypeWarnsInsteadOfFailing() {
        String json = "{\"app\":\"BlocklySwing\",\"version\":2,\"stacks\":[{\"x\":0,\"y\":0,\"blocks\":["
                + "{\"type\":\"loop\",\"params\":{}},{\"type\":\"no_such_block\",\"params\":{}}]}]}";
        WorkspaceIO.Result r = WorkspaceIO.fromJson(json, defs());
        assertFalse(r.warnings.isEmpty());
    }
}
