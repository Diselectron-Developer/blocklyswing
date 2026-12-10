/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Assume;
import org.junit.Test;

/**
 * Every block on every board, plus a custom growing block made like the
 * Block Editor makes them: placed in a small sketch (SampleSketch: variables
 * x / y, an array "pins", a function, its init block), it must
 * generate code with nothing left unfilled, pass the checks, save and open
 * again unchanged, and (where g++ is installed) compile against the
 * stand-in Arduino headers in test/fixtures/arduino-stubs.
 */
public class AllBlocksTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(AllBlocksTest.class);
    }

    static Map<String, BlockDefinition> D;

    @Test
    public void everyBlockOnEveryBoard() throws Exception {
        D = new LinkedHashMap<>(TestSupport.defs());
        BlockDefinition mine = CustomBlocksTest.choose(); // a custom growing block from the Block Editor
        D.put(mine.type, mine);
        List<Board> boards = Board.loadAll(new File("boards"), new ArrayList<String>());
        assertFalse(boards.isEmpty());
        File out = Files.createTempDirectory("allblocks").toFile();
        List<String> problems = new ArrayList<>();
        Map<File, String> sources = new LinkedHashMap<>();
        final Map<File, String> arch = new LinkedHashMap<>(); // board folder → -DARDUINO_ARCH_…
        List<String> types = new ArrayList<>(D.keySet());
        Collections.sort(types);
        for (Board board : boards) {
            File dir = new File(out, board.name.replaceAll("[^A-Za-z0-9]+", "_"));
            dir.mkdirs();
            arch.put(dir, archDefine(board));
            for (String t : types) {
                BlockDefinition def = D.get(t);
                if (!board.showsCategory(def.category) || def.category.equals("Otto") != board.name.startsWith("Otto")) {
                    continue;
                }
                String where = board.name + " / " + t + ": ";
                Workspace ws = SampleSketch.build(D, def);
                String code;
                try {
                    ws.validate();
                    code = new CodeGenerator().generate(ws, board, false).code;
                } catch (RuntimeException e) {
                    problems.add(where + "threw " + e);
                    continue;
                }
                if (code.matches("(?s).*\\{[A-Za-z_@][A-Za-z0-9_]*\\}.*")) {
                    problems.add(where + "a {placeholder} is left in the code");
                }
                for (Block b : ws.allBlocks()) {
                    if (!b.undeclared.isEmpty()) {
                        problems.add(where + b.definition.type + " undeclared " + b.undeclared);
                    }
                    if (!b.blockers.isEmpty()) {
                        problems.add(where + b.definition.type + " " + b.blockers);
                    }
                }
                String j1 = WorkspaceIO.toJson(ws, board.name);
                WorkspaceIO.Result r = WorkspaceIO.fromJson(j1, D);
                Workspace again = new Workspace();
                again.roots.addAll(r.roots);
                again.variables.putAll(r.variables);
                if (!WorkspaceIO.toJson(again, board.name).equals(j1)) {
                    problems.add(where + "save → open → save differs");
                }
                if (BswSeal.check(BswSeal.seal(j1)) != BswSeal.Status.OK) {
                    problems.add(where + "signature");
                }
                sources.put(new File(dir, t + ".cpp"), "#include <Arduino.h>\n" + code);
            }
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
        assertTrue("blocks × boards checked: " + sources.size(), sources.size() > 500);

        // compile them all (when g++ is there)
        Assume.assumeTrue("g++ not installed: compile check skipped", hasGpp());
        for (Map.Entry<File, String> e : sources.entrySet()) {
            Files.write(e.getKey().toPath(), e.getValue().getBytes(StandardCharsets.UTF_8));
        }
        String stubs = new File("test/fixtures/arduino-stubs").getAbsolutePath();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors()));
        List<Future<String>> results = new ArrayList<>();
        for (final File f : sources.keySet()) {
            results.add(pool.submit(() -> {
                Process p = new ProcessBuilder("g++", "-std=gnu++11", "-fsyntax-only", "-w", arch.get(f.getParentFile()), "-I" + stubs, f.getPath())
                        .redirectErrorStream(true).start();
                String log = new String(readAll(p.getInputStream()), StandardCharsets.UTF_8);
                return p.waitFor() == 0 ? null : f.getParentFile().getName() + "/" + f.getName() + ":\n" + firstError(log);
            }));
        }
        List<String> failed = new ArrayList<>();
        for (Future<String> fu : results) {
            String s = fu.get(120, TimeUnit.SECONDS);
            if (s != null) {
                failed.add(s);
            }
        }
        pool.shutdown();
        assertTrue(failed.size() + " don't compile:\n" + String.join("\n", failed), failed.isEmpty());
    }

    /** What the real core defines, so #if ARDUINO_ARCH_ESP32 parts are checked on the right board. */
    static String archDefine(Board b) {
        String[] f = b.fqbn.split(":");
        String a = f.length >= 2 ? f[1] : "avr";
        return "-DARDUINO_ARCH_" + a.toUpperCase();
    }

    private static boolean hasGpp() {
        try {
            Process p = new ProcessBuilder("g++", "--version").redirectErrorStream(true).start();
            readAll(p.getInputStream());
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0;) {
            o.write(buf, 0, n);
        }
        return o.toByteArray();
    }

    private static String firstError(String log) {
        for (String l : log.split("\n")) {
            if (l.contains("error")) {
                return l;
            }
        }
        return log.length() > 300 ? log.substring(0, 300) : log;
    }
}
