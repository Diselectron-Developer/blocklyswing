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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.junit.Test;

/** Block Editor groundwork: block JSON written and read back, growing branches, checks, library, embedding. */
public class CustomBlocksTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(CustomBlocksTest.class);
    }

    /** Everything about a definition, as text, to compare two of them. */
    static String describe(BlockDefinition d) {
        StringBuilder s = new StringBuilder();
        s.append(d.type).append('|').append(d.label).append('|').append(d.category).append('|').append(d.color).append('|')
                .append(d.shape).append('|').append(d.hasPrev).append(d.hasNext).append(d.container).append(d.global)
                .append(d.loop).append(d.function).append('|').append(d.output).append('|').append(d.mutator).append('|')
                .append(d.tooltip).append('|').append(d.codeTemplate).append('|').append(d.includes).append(d.globals)
                .append(d.helpers).append('\n');
        for (BlockDefinition.Param p : d.params) {
            s.append(" p ").append(p.name).append(',').append(p.type).append(',').append(p.defaultVal).append(',')
                    .append(p.label).append(',').append(p.options).append(',').append(p.check).append(',').append(p.pinKind).append('\n');
        }
        for (BlockDefinition.Row r : d.rows) {
            s.append(" r ").append(r.template).append(',').append(r.statement).append('\n');
        }
        return s.toString();
    }

    @Test
    public void everyBuiltInBlockIsWrittenAndReadBackExactly() {
        int n = 0;
        for (BlockDefinition d : defs().values()) {
            assertNotNull(d.type + " keeps its JSON", d.source);
            String written = MiniJson.write(d.source);
            BlockDefinition again = BlockLoader.parseBlock(MiniJson.obj(MiniJson.parse(written)), d.category, d.categoryColor, "test");
            assertEquals(describe(d), describe(again));
            assertEquals(written, MiniJson.write(again.source));
            n++;
        }
        assertTrue(n > 130);
    }

    @Test
    public void shippedBlockAndBoardFilesAreSigned() throws Exception {
        for (String dir : new String[]{"blocks", "boards"}) {
            for (File f : new File(dir).listFiles((d, name) -> name.endsWith(".json"))) {
                String t = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                assertEquals(dir + "/" + f.getName(), BswSeal.Status.OK, BswSeal.check(t));
            }
        }
    }

    /** A custom growing block: "choose {value}", branches "is {v#}" → {do#}, last "otherwise". */
    static Map<String, Object> chooseJson() {
        return MiniJson.obj(MiniJson.parse("{\"type\": \"my_choose\", \"label\": \"choose {value}\", \"category\": \"My blocks\","
                + " \"shape\": \"statement\", \"mutator\": \"branches\","
                + " \"params\": [{\"name\": \"value\", \"type\": \"expression\", \"default\": \"x\"}],"
                + " \"branches\": {\"label\": \"is {v#}\", \"statement\": \"do\", \"code\": \"  if ({value} == {v#}) {\\n{do#}  }\\n\","
                + "   \"add\": \"choice\", \"start\": 1, \"params\": [{\"name\": \"v\", \"type\": \"number\", \"default\": \"1\"}],"
                + "   \"last\": {\"label\": \"otherwise\", \"statement\": \"other\", \"code\": \"  // otherwise\\n{other}\", \"on\": false}},"
                + " \"code\": \"{\\n{branches}{last}}\"}"));
    }

    static BlockDefinition choose() {
        BlockDefinition d = BlockLoader.parseBlock(chooseJson(), "My blocks", CustomLibrary.DEFAULT_COLOR, "test");
        d.custom = true;
        return d;
    }

    @Test
    public void growingBranchesWork() {
        BlockDefinition d = choose();
        Block b = new Block(d, 0, 0);
        assertEquals(1, b.elseIfCount); // starts with one branch
        assertEquals(Arrays.asList("do1"), b.statementNames());
        b.addBranch();
        b.paramValues.put("v2", "5");
        b.setLast(true);
        assertEquals(Arrays.asList("do1", "do2", "other"), b.statementNames());
        Block led = nb("delay_ms");
        b.putStmt("do2", led);
        String code = b.code(false);
        assertTrue(code, code.contains("if (x == 1) {"));
        assertTrue(code, code.contains("if (x == 5) {\n  delay(1000);"));
        assertTrue(code, code.contains("// otherwise"));

        // saved and opened again: same branches and values
        Map<String, BlockDefinition> defs = new LinkedHashMap<>(defs());
        defs.put(d.type, d);
        Workspace ws = new Workspace();
        Block loop = nb("loop");
        loop.putStmt("children", b);
        ws.roots.add(loop);
        String j = WorkspaceIO.toJson(ws, "Arduino Uno");
        assertTrue(j.contains("\"branches\": 2, \"last\": true"));
        Block again = WorkspaceIO.fromJson(j, defs).roots.get(0).stmts.get("children");
        assertEquals(2, again.elseIfCount);
        assertTrue(again.hasElse);
        assertEquals("5", again.paramValues.get("v2"));
        assertEquals(code, again.code(false));

        // removing the last branch gives back what was in it
        List<Block> out = b.removeBranch();
        assertEquals(Collections.singletonList(led), out);
        assertFalse(b.paramValues.containsKey("v2"));
        assertTrue(b.setLast(false).isEmpty());
        assertTrue(BlockCheck.of(chooseJson(), Collections.<String>emptySet()).ok());
    }

    @Test
    public void editorChecksCatchMistakes() {
        Set<String> taken = new HashSet<>(Arrays.asList("delay_ms", "mine"));
        Map<String, Object> ok = MiniJson.obj(MiniJson.parse("{\"type\": \"blink2\", \"label\": \"blink {pin}\", \"shape\": \"statement\","
                + " \"params\": [{\"name\": \"pin\", \"type\": \"pin\", \"default\": \"13\"}], \"code\": \"digitalWrite({pin}, !digitalRead({pin}));\"}"));
        assertTrue(BlockCheck.of(ok, taken).errors.toString(), BlockCheck.of(ok, taken).ok());
        assertTrue(BlockCheck.of(ok, taken).warnings.isEmpty());

        assertFalse(BlockCheck.of(with(ok, "type", "delay_ms"), taken).ok());   // clashes with built-in
        assertFalse(BlockCheck.of(with(ok, "type", "2bad"), taken).ok());       // not an id
        assertFalse(BlockCheck.of(with(ok, "label", ""), taken).ok());
        assertFalse(BlockCheck.of(with(ok, "code", "digitalWrite({pn}, 1);"), taken).ok()); // unknown {pn}
        assertFalse(BlockCheck.of(with(ok, "code", ""), taken).ok());
        assertFalse(BlockCheck.of(with(ok, "label", "blink {nope}"), taken).ok());
        Map<String, Object> dd = with(ok, "params", MiniJson.parse("[{\"name\": \"mode\", \"type\": \"dropdown\"}]"));
        assertFalse(BlockCheck.of(dd, taken).ok());                              // dropdown without options
        Map<String, Object> exprSlot = with(with(ok, "shape", "expression"), "code", "{children}");
        assertFalse(BlockCheck.of(exprSlot, taken).ok());                        // a value can't hold blocks
        Map<String, Object> noMark = with(chooseJson(), "code", "{\n}");
        assertFalse(BlockCheck.of(noMark, taken).ok());                          // {branches} missing
        assertFalse(BlockCheck.of(with(ok, "code", "digitalWrite(13, 1);"), taken).warnings.isEmpty()); // pin unused
        assertTrue(BlockCheck.of(with(ok, "code", "int a[] = { 1, 2 }; digitalWrite({pin}, a[0]);"), taken).ok()); // C++ braces fine
    }

    private static Map<String, Object> with(Map<String, Object> m, String k, Object v) {
        Map<String, Object> c = CustomLibrary.copy(m);
        c.put(k, v);
        return c;
    }

    @Test
    public void libraryIsSignedAndKeptSafe() throws Exception {
        File dir = Files.createTempDirectory("lib").toFile();
        File f = new File(dir, "library.json");
        CustomLibrary lib = CustomLibrary.empty();
        lib.categories.put("Robot", new java.awt.Color(0x123456));
        Map<String, Object> b = chooseJson();
        b.put("category", "Robot");
        lib.put(b);
        lib.save(f);

        CustomLibrary again = CustomLibrary.load(f);
        assertTrue(again.warnings.isEmpty());
        assertEquals(MiniJson.write(lib.toJson()), MiniJson.write(again.toJson()));
        List<String> probs = new ArrayList<>();
        BlockDefinition d = again.definitions(probs).get(0);
        assertTrue(probs.isEmpty());
        assertTrue(d.custom);
        assertEquals(new java.awt.Color(0x123456), d.color);

        again.renameCategory("Robot", "Bots");
        assertEquals("Bots", again.block("my_choose").get("category"));
        assertTrue(again.categories.containsKey("Bots") && !again.categories.containsKey("Robot"));

        String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        Files.write(f.toPath(), text.replace("choose {value}", "choose {value}!").getBytes(StandardCharsets.UTF_8));
        CustomLibrary tampered = CustomLibrary.load(f);
        assertTrue(tampered.blocks.isEmpty());
        assertEquals(1, tampered.warnings.size());
        assertTrue(new File(dir, "library.json.rejected").isFile()); // kept, not lost
        assertFalse(f.exists());
    }

    @Test
    public void sketchesCarryTheirCustomBlocks() {
        BlockDefinition d = choose();
        Workspace ws = new Workspace();
        Block loop = nb("loop");
        loop.putStmt("children", new Block(d, 0, 0));
        ws.roots.add(loop);
        String j = WorkspaceIO.toJson(ws, "Arduino Uno", "arduino:avr:uno");
        assertTrue(j.contains("\"customBlocks\""));
        assertNotNull(MiniJson.parse(j)); // still valid JSON
        CustomLibrary emb = WorkspaceIO.embeddedBlocks(j);
        assertEquals(1, emb.blocks.size());
        assertEquals("my_choose", emb.blocks.get(0).get("type"));
        assertTrue(emb.categories.containsKey("My blocks"));

        // on a computer without the block: the copy is enough to open it
        Map<String, BlockDefinition> defs = new LinkedHashMap<>(defs());
        for (BlockDefinition x : emb.definitions(new ArrayList<String>())) {
            defs.put(x.type, x);
        }
        Block back = WorkspaceIO.fromJson(j, defs).roots.get(0).stmts.get("children");
        assertEquals("my_choose", back.definition.type);

        // the copy is covered by the signature
        String sealed = BswSeal.seal(j);
        assertEquals(BswSeal.Status.OK, BswSeal.check(sealed));
        assertEquals(BswSeal.Status.BROKEN, BswSeal.check(sealed.replace("// otherwise", "// hacked")));

        // no custom blocks: nothing added
        Workspace plain = new Workspace();
        plain.roots.add(nb("loop"));
        assertFalse(WorkspaceIO.toJson(plain, "Arduino Uno", null).contains("customBlocks"));
    }

    @Test
    public void importRenamesClashes() {
        CustomLibrary lib = CustomLibrary.empty();
        lib.put(chooseJson());
        CustomLibrary in = new CustomLibrary();
        in.categories.put("Imported", java.awt.Color.RED);
        Map<String, Object> other = chooseJson();
        other.put("label", "pick {value}");       // same id, different block
        Map<String, Object> clash = chooseJson();
        clash.put("type", "delay_ms");             // a built-in's id
        in.blocks.add(other);
        in.blocks.add(clash);
        in.blocks.add(chooseJson());               // identical: skipped
        BlockEditor.importInto(lib, in, new HashSet<>(Arrays.asList("delay_ms")));
        assertNotNull(lib.block("my_choose_2"));
        assertNotNull(lib.block("delay_ms_2"));
        assertNull(lib.block("delay_ms"));
        assertEquals(3, lib.blocks.size());
        assertTrue(lib.categories.containsKey("Imported"));
    }

    @Test
    public void customBlocksWorkEverywhereBlocksGo() throws Exception {
        BlockDefinition d = choose();
        Workspace ws = new Workspace();
        Block loop = nb("loop");
        Block c = new Block(d, 0, 0);
        c.paramValues.put("value", "millis() % 3");
        c.addBranch();
        c.setLast(true);
        c.putStmt("do1", nb("delay_ms"));
        loop.putStmt("children", c);
        ws.roots.add(nb("setup"));
        ws.roots.add(loop);
        ws.validate();
        assertTrue(c.warnings.toString(), c.warnings.isEmpty());
        // flowchart, images and PDF draw it like any other block
        assertFalse(Flowchart.shapes(Flowchart.build(ws)).isEmpty());
        assertNotNull(Flowchart.toImage(ws, Flowchart.Palette.DARK, 1.0));
        assertTrue(new String(Flowchart.toPdf(ws, Flowchart.Palette.LIGHT, true), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
        // copied (Duplicate / copy-paste): same branches
        Block copy = c.copy(false);
        assertEquals(c.elseIfCount, copy.elseIfCount);
        assertEquals(c.hasElse, copy.hasElse);
        assertEquals(c.code(false), copy.code(false));
    }
}
