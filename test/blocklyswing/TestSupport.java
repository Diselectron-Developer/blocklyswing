/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shared helpers: tests run from the project folder (NetBeans default). */
final class TestSupport {

    private static Map<String, BlockDefinition> defs;
    private static List<Board> boards;

    private TestSupport() {
    }

    static Map<String, BlockDefinition> defs() {
        if (defs == null) {
            defs = BlockLoader.byType(BlockLoader.loadAll("blocks"));
            NameCheck.setDefinitions(defs.values());
        }
        return defs;
    }

    static Block nb(String type) {
        BlockDefinition d = defs().get(type);
        if (d == null) {
            throw new IllegalArgumentException("No block type " + type);
        }
        return new Block(d, 0, 0);
    }

    static Board board(String part) {
        if (boards == null) {
            boards = Board.loadAll(new File("boards"), new ArrayList<String>());
        }
        for (Board b : boards) {
            if (b.name.contains(part)) {
                return b;
            }
        }
        throw new IllegalArgumentException("No board " + part);
    }

    static String code(Workspace ws, Board b) {
        for (Block r : ws.roots) {
            r.layout();
        }
        return new CodeGenerator().generate(ws, b, false).code;
    }

    static Workspace load(String path) throws Exception {
        WorkspaceIO.Result r = WorkspaceIO.fromJson(
                new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8), defs());
        Workspace ws = new Workspace();
        ws.roots.addAll(r.roots);
        ws.variables.putAll(r.variables);
        return ws;
    }
}
