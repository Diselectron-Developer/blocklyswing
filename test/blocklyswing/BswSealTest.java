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
import org.junit.Test;

/** .bsw signatures: edits outside BlocklySwing are noticed. */
public class BswSealTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(BswSealTest.class);
    }

    private static final String JSON = "{\n  \"app\": \"BlocklySwing\",\n  \"version\": 1,\n  \"board\": \"Arduino Uno\",\n"
            + "  \"stacks\": [{\"x\": 10, \"y\": 20, \"blocks\": [{\"type\": \"delay\", \"params\": {\"MS\": \"1000\"}}]}]\n}\n";

    @Test
    public void sealedFileChecksOut() {
        String s = BswSeal.seal(JSON);
        assertTrue(s.startsWith("{\n  \"sig\": \"v1:"));
        assertEquals(BswSeal.Status.OK, BswSeal.check(s));
        assertEquals(JSON, BswSeal.strip(s));
        assertEquals(s, BswSeal.seal(s)); // signing again gives the same file
    }

    @Test
    public void anyEditBreaksIt() {
        String s = BswSeal.seal(JSON);
        assertEquals(BswSeal.Status.BROKEN, BswSeal.check(s.replace("1000", "100")));
        assertEquals(BswSeal.Status.BROKEN, BswSeal.check(s.replace("\"x\": 10", "\"x\": 11")));
        assertEquals(BswSeal.Status.BROKEN, BswSeal.check(s.replace("v1:", "v1:0")));
        // re-signing with a plain checksum doesn't help
        String fake = s.replaceFirst("v1:[0-9a-f]{64}", "v1:" + new String(new char[64]).replace('\0', 'a'));
        assertEquals(BswSeal.Status.BROKEN, BswSeal.check(fake));
    }

    @Test
    public void lineEndingsAndBomDontCount() {
        String s = BswSeal.seal(JSON);
        assertEquals(BswSeal.Status.OK, BswSeal.check(s.replace("\n", "\r\n")));
        assertEquals(BswSeal.Status.OK, BswSeal.check("﻿" + s));
        assertEquals(BswSeal.Status.OK, BswSeal.check(s + "\n\n"));
    }

    @Test
    public void unsignedFilesAreRecognised() {
        assertEquals(BswSeal.Status.MISSING, BswSeal.check(JSON));
        // an old file with a block setting that happens to be called "sig"
        String old = "{\n  \"stacks\": [{\"blocks\": [{\"type\": \"x\", \"params\": {\n    \"sig\": \"abc\",\n    \"n\": \"1\"}}]}]\n}\n";
        assertEquals(BswSeal.Status.MISSING, BswSeal.check(old));
        assertEquals(BswSeal.Status.OK, BswSeal.check(BswSeal.seal(old)));
    }

    @Test
    public void oneLineJson() {
        String one = "{\"app\":\"BlocklySwing\",\"stacks\":[]}";
        String s = BswSeal.seal(one);
        assertTrue(s.startsWith("{\"sig\":\"v1:"));
        assertEquals(BswSeal.Status.OK, BswSeal.check(s));
        assertEquals(BswSeal.Status.BROKEN, BswSeal.check(s.replace("[]", "[ ]")));
    }

    @Test
    public void examplesAreSigned() throws Exception {
        for (File f : Examples.allFiles(new File("examples"))) {
            String t = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            assertEquals(f.getName(), BswSeal.Status.OK, BswSeal.check(t));
        }
    }
}
