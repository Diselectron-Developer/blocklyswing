/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Assume;
import org.junit.Test;

/**
 * The examples folder: every example is signed, built in, has a title and
 * description in English, Sinhala and Tamil, opens without a single warning,
 * makes complete code that compiles for its board (where g++ is installed),
 * and together they use every block BlocklySwing has.
 */
public class ExamplesTest {

    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(ExamplesTest.class);
    }

    private static final File DIR = new File("examples");

    @Test
    public void everyExampleIsListedSignedAndTranslated() throws Exception {
        List<String> warnings = new ArrayList<>();
        Map<String, List<Examples.Example>> all = Examples.load(DIR, warnings);
        assertTrue(warnings.toString(), warnings.isEmpty());
        int n = 0;
        for (Map.Entry<String, List<Examples.Example>> en : all.entrySet()) {
            assertTrue("folders are numbered: " + en.getKey(), en.getKey().matches("\\d\\d .+"));
            for (Examples.Example e : en.getValue()) {
                n++;
                assertTrue(e.file + " is built in", e.builtin);
                for (String lang : ExampleDialog.LANGS) {
                    assertFalse(e.file + " title " + lang, e.title.getOrDefault(lang, "").trim().isEmpty());
                    assertFalse(e.file + " description " + lang, e.description.getOrDefault(lang, "").trim().isEmpty());
                }
            }
        }
        assertTrue("examples: " + n, n >= 50);
        assertEquals("Basics", Examples.folderName("01 Basics"));
    }

    @Test
    public void everyExampleIsCleanAndCompiles() throws Exception {
        Map<String, BlockDefinition> defs = TestSupport.defs();
        List<Board> boards = Board.loadAll(new File("boards"), new ArrayList<String>());
        List<String> problems = new ArrayList<>();
        Map<File, String[]> sources = new LinkedHashMap<>(); // file → {code, -D arch}
        File out = Files.createTempDirectory("examples").toFile();
        for (File f : Examples.allFiles(DIR)) {
            String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            WorkspaceIO.Result r = WorkspaceIO.fromJson(json, defs);
            String where = f.getParentFile().getName() + "/" + f.getName() + ": ";
            if (!r.warnings.isEmpty()) {
                problems.add(where + r.warnings);
            }
            Board board = null;
            for (Board b : boards) {
                if (b.name.equals(r.board)) {
                    board = b;
                }
            }
            if (board == null) {
                problems.add(where + "unknown board " + r.board);
                continue;
            }
            Workspace ws = new Workspace();
            ws.roots.addAll(r.roots);
            ws.variables.putAll(r.variables);
            ws.validate();
            for (Block b : ws.allBlocks()) {
                if (!b.isEffectivelyDisabled() && !board.showsCategory(b.definition.category)) {
                    problems.add(where + b.definition.type + " isn't offered on " + board.name);
                }
                for (String w : b.warnings) {
                    problems.add(where + b.definition.type + ": " + w);
                }
            }
            String code = new CodeGenerator().generate(ws, board, false).code;
            if (code.matches("(?s).*\\{[A-Za-z_@][A-Za-z0-9_]*\\}.*")) {
                problems.add(where + "a {placeholder} is left in the code");
            }
            sources.put(new File(out, f.getName().replace(".bsw", ".cpp")),
                    new String[]{"#include <Arduino.h>\n" + code, AllBlocksTest.archDefine(board)});
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());

        Assume.assumeTrue("g++ not installed: compile check skipped", hasGpp());
        String stubs = new File("test/fixtures/arduino-stubs").getAbsolutePath();
        List<String> failed = new ArrayList<>();
        for (Map.Entry<File, String[]> e : sources.entrySet()) {
            Files.write(e.getKey().toPath(), e.getValue()[0].getBytes(StandardCharsets.UTF_8));
            Process p = new ProcessBuilder("g++", "-std=gnu++11", "-fsyntax-only", "-w", e.getValue()[1], "-I" + stubs,
                    e.getKey().getPath()).redirectErrorStream(true).start();
            String log = read(p.getInputStream());
            if (p.waitFor() != 0) {
                failed.add(e.getKey().getName() + ":\n" + log.substring(0, Math.min(600, log.length())));
            }
        }
        assertTrue(String.join("\n", failed), failed.isEmpty());
    }

    @Test
    public void togetherTheyUseEveryBlock() throws Exception {
        Set<String> used = new LinkedHashSet<>();
        for (File f : Examples.allFiles(DIR)) {
            String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            for (Block b : allBlocks(WorkspaceIO.fromJson(json, TestSupport.defs()).roots)) {
                used.add(b.definition.type);
            }
        }
        List<String> missing = new ArrayList<>();
        for (String t : TestSupport.defs().keySet()) {
            if (!used.contains(t)) {
                missing.add(t);
            }
        }
        assertTrue("blocks no example uses: " + missing, missing.isEmpty());
    }

    @Test
    public void savedExamplesReadBackAndTamperedOnesAreLeftOut() throws Exception {
        File dir = Files.createTempDirectory("myexamples").toFile();
        File folder = new File(dir, "My examples");
        folder.mkdirs();
        Map<String, String> t = new LinkedHashMap<>(), d = new LinkedHashMap<>();
        t.put("en", "My blink");
        t.put("si", "මගේ දැල්වීම");
        d.put("en", "Blinks.");
        Workspace ws = new Workspace();
        ws.roots.add(new Block(TestSupport.defs().get("loop"), 0, 0));
        String json = Examples.withInfo(WorkspaceIO.toJson(ws, "Arduino Uno"), t, d, false);
        File good = new File(folder, "my_blink.bsw");
        Files.write(good.toPath(), BswSeal.seal(json).getBytes(StandardCharsets.UTF_8));
        // and one edited with a text editor afterwards
        File bad = new File(folder, "edited.bsw");
        Files.write(bad.toPath(), BswSeal.seal(json).replace("My blink", "Hacked").getBytes(StandardCharsets.UTF_8));

        List<String> warnings = new ArrayList<>();
        Map<String, List<Examples.Example>> all = Examples.load(dir, warnings);
        assertEquals(1, all.get("My examples").size());
        assertEquals(1, warnings.size());
        Examples.Example e = all.get("My examples").get(0);
        assertEquals("My blink", e.title.get("en"));
        assertFalse(e.builtin);
        assertEquals("", e.description.getOrDefault("ta", "")); // Tamil falls back to English in the menu
        assertNotNull(Examples.info(json));
        // the example entry doesn't disturb opening it as a sketch
        WorkspaceIO.Result r = WorkspaceIO.fromJson(json, TestSupport.defs());
        assertTrue(r.warnings.toString(), r.warnings.isEmpty());
        assertEquals(1, r.roots.size());
        assertTrue(Examples.inside(good, dir));
        assertFalse(Examples.inside(new File("blocks/01_control.json"), dir));
    }

    private static List<Block> allBlocks(List<Block> roots) {
        Workspace ws = new Workspace();
        ws.roots.addAll(roots);
        return ws.allBlocks();
    }

    private static boolean hasGpp() {
        try {
            Process p = new ProcessBuilder("g++", "--version").redirectErrorStream(true).start();
            read(p.getInputStream());
            return p.waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    private static String read(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) {
            b.write(buf, 0, n);
        }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }
}
