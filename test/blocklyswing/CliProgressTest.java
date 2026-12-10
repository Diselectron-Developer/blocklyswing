/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Progress from arduino-cli's output, and which lines verbose output adds. */
public class CliProgressTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(CliProgressTest.class);
    }

    @Test
    public void compileStagesOnlyGoForward() {
        CliProgress p = new CliProgress(CliProgress.Mode.COMPILE);
        int last = p.percent();
        String[] out = {"FQBN: arduino:avr:uno", "Detecting libraries used...",
            "/x/bin/avr-g++ -c -E a.cpp -o /dev/null", "Generating function prototypes...", "Compiling sketch...",
            "Compiling libraries...", "Compiling core...", "/x/bin/avr-gcc -c wiring.c -o wiring.c.o",
            "\"C:\\Program Files\\x\\avr-gcc.exe\" -c main.c", "Linking everything together...",
            "Sketch uses 924 bytes (2%) of program storage space. Maximum is 32256 bytes."};
        for (String l : out) {
            p.line(l);
            assertTrue(l + ": " + p.percent() + " < " + last, p.percent() >= last);
            last = p.percent();
        }
        assertEquals(98, p.percent());
        p.done();
        assertEquals(100, p.percent());
    }

    @Test
    public void commandsCreepButStayInTheirStage() {
        CliProgress p = new CliProgress(CliProgress.Mode.COMPILE);
        p.line("Compiling core...");
        for (int i = 0; i < 500; i++) {
            p.line("/x/bin/xtensa-esp32-elf-g++ -c f" + i + ".cpp");
        }
        assertTrue(p.percent() > 80 && p.percent() <= 88);
    }

    @Test
    public void avrdudeBarWhileItIsDrawn() throws Exception {
        CliProgress p = new CliProgress(CliProgress.Mode.UPLOAD);
        assertEquals(-1, p.percent());
        List<Integer> seen = new ArrayList<>();
        StringBuilder raw = new StringBuilder("Reading | ");
        for (int i = 0; i < 50; i++) {
            raw.append('#');
        }
        raw.append(" | 100% 0.01s\n\navrdude: writing flash (924 bytes):\nWriting | ");
        for (int i = 0; i < 50; i++) {
            raw.append('#');
        }
        raw.append(" | 100% 0.20s\n");
        ArduinoCli.readLines(new ByteArrayInputStream(raw.toString().getBytes(StandardCharsets.UTF_8)),
                l -> p.line(l), part -> {
                    if (p.partial(part)) {
                        seen.add(p.percent());
                    }
                });
        assertTrue("updates while the bar is drawn: " + seen.size(), seen.size() > 40);
        assertEquals(75, p.percent()); // written; verifying would take it further
        p.line("Reading | ##################################################");
        assertEquals(98, p.percent());
        assertEquals(Msg.t("pr.verifying", "Verifying"), p.phase());
    }

    @Test
    public void esptoolAndBossac() {
        CliProgress p = new CliProgress(CliProgress.Mode.UPLOAD);
        p.line("Connecting....");
        assertEquals(-1, p.percent());
        p.line("Writing at 0x00010000... (45 %)");
        assertEquals(44, p.percent());
        p.line("Hash of data verified.");
        assertEquals(98, p.percent());
        CliProgress b = new CliProgress(CliProgress.Mode.UPLOAD);
        b.line("[==============                ] 46% (106/232 pages)");
        assertEquals(45, b.percent());
    }

    @Test
    public void verboseOnlyLines() {
        assertTrue(CliProgress.compileVerboseOnly("Compiling core..."));
        assertTrue(CliProgress.compileVerboseOnly("Using library Servo at version 1.2.1 in folder: /x"));
        assertTrue(CliProgress.compileVerboseOnly("/home/u/.arduino15/packages/arduino/tools/avr-gcc/bin/avr-g++ -c x.cpp"));
        assertTrue(CliProgress.compileVerboseOnly("\"C:\\Users\\me\\AppData\\Local\\Arduino15\\tools\\avr-gcc.exe\" -c x.cpp"));
        assertTrue(CliProgress.compileVerboseOnly(""));
        // what the normal output shows must stay
        assertFalse(CliProgress.compileVerboseOnly("/tmp/s/s.ino: In function 'void loop()':"));
        assertFalse(CliProgress.compileVerboseOnly("/tmp/s/s.ino:11:3: error: 'strip' was not declared in this scope"));
        assertFalse(CliProgress.compileVerboseOnly("C:\\Users\\me\\s\\s.ino:11:3: warning: unused variable 'x'"));
        assertFalse(CliProgress.compileVerboseOnly("Sketch uses 924 bytes (2%) of program storage space."));
        assertFalse(CliProgress.compileVerboseOnly("Multiple libraries were found for \"Servo.h\""));
        assertFalse(CliProgress.compileVerboseOnly("   strip.show();"));

        assertTrue(CliProgress.uploadProgressLine("Writing at 0x00010000... (45 %)"));
        assertTrue(CliProgress.uploadProgressLine("Writing | ##### | 100% 0.52s"));
        assertFalse(CliProgress.uploadProgressLine("Hash of data verified."));
        assertTrue(CliProgress.forcedVerboseWorthShowing("avrdude: stk500_recv(): programmer is not responding"));
        assertTrue(CliProgress.forcedVerboseWorthShowing("avrdude: 924 bytes of flash written"));
        assertFalse(CliProgress.forcedVerboseWorthShowing("         Using Port                    : COM5"));
        assertTrue(CliProgress.needsVerboseForProgress("arduino:avr:nano:cpu=atmega328old"));
        assertFalse(CliProgress.needsVerboseForProgress("esp8266:esp8266:generic"));
    }

    @Test
    public void colourCodesAreRemoved() throws Exception {
        String raw = "\u001B[92mUsed platform\u001B[0m \u001B[92mVersion\u001B[0m \u001B[90mPath\u001B[0m\n"
                + "\u001B[93marduino:avr\u001B[0m   1.8.6   \u001B[90mC:\\Users\\x\\avr\\1.8.6\u001B[0m\n";
        List<String> got = new ArrayList<>();
        ArduinoCli.readLines(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)), got::add);
        assertEquals("[Used platform Version Path, arduino:avr   1.8.6   C:\\Users\\x\\avr\\1.8.6]", got.toString());
        assertEquals("plain", ArduinoCli.plain("plain"));
        assertEquals("bold", ArduinoCli.plain("\u001B[1;31mbold\u001B[K"));
    }

    @Test
    public void argsFollowTheSettings() {
        java.io.File b = new java.io.File("out"), s = new java.io.File("blink");
        assertEquals("[compile, --fqbn, arduino:avr:uno, --build-path, out, --warnings, all, -v, blink]",
                ArduinoCli.compileArgs("arduino:avr:uno", b, s, "all", true).toString());
        assertEquals("[upload, -p, COM5, --fqbn, arduino:avr:uno, --input-dir, out, -v, --verify, blink]",
                ArduinoCli.uploadArgs("arduino:avr:uno", "COM5", b, s, true, true).toString());
    }
}
