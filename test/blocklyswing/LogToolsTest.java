/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Output log tools: find, copy errors, save text, text size. */
public class LogToolsTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(LogToolsTest.class);
    }

    private static final List<String> LOG = Arrays.asList(
            "> arduino-cli compile --fqbn arduino:avr:uno -v /s",
            "Compiling sketch...",
            "/s/s.ino: In function 'void setup()':",
            "/s/s.ino:9:7: warning: unused variable 'count' [-Wunused-variable]",
            "    9 |   int count = 0;",
            "      |       ^~~~~",
            "/s/s.ino: In function 'void loop()':",
            "/s/s.ino:11:3: error: 'strip' was not declared in this scope",
            "   11 |   strip.show();",
            "      |   ^~~~~",
            "/s/s.ino:11:3: note: suggested alternative: 'String'",
            "",
            "Used library Version Path",
            "Compilation error: exit status 1");

    @Test
    public void copyErrorsKeepsProblemsWithTheirCode() {
        String r = ToolsPanel.errorReport(LOG);
        assertEquals("/s/s.ino: In function 'void setup()':\n"
                + "/s/s.ino:9:7: warning: unused variable 'count' [-Wunused-variable]\n"
                + "    9 |   int count = 0;\n"
                + "      |       ^~~~~\n"
                + "/s/s.ino: In function 'void loop()':\n"
                + "/s/s.ino:11:3: error: 'strip' was not declared in this scope\n"
                + "   11 |   strip.show();\n"
                + "      |   ^~~~~\n"
                + "/s/s.ino:11:3: note: suggested alternative: 'String'\n"
                + "Compilation error: exit status 1\n", r);
        assertEquals("", ToolsPanel.errorReport(Arrays.asList("Sketch uses 924 bytes", "Done compiling.")));
        assertEquals("avrdude: stk500_getsync() attempt 1 of 10: not in sync: resp=0x00\n",
                ToolsPanel.errorReport(Arrays.asList("avrdude: Version 6.3", "avrdude: stk500_getsync() attempt 1 of 10: not in sync: resp=0x00")));
    }

    @Test
    public void findIgnoresCaseUnlessAsked() {
        List<int[]> m = new ArrayList<>();
        assertEquals(3, FindBar.find("Strip strip STRIP", "strip", false, m));
        assertArrayEquals(new int[]{6, 11}, m.get(1));
        m.clear();
        assertEquals(1, FindBar.find("Strip strip STRIP", "strip", true, m));
        m.clear();
        assertEquals(2, FindBar.find("aaaa", "aa", false, m)); // no overlaps
        assertEquals(0, FindBar.find("abc", "", false, new ArrayList<>()));
    }

    @Test
    public void saveTextWithAndWithoutHiddenLines() {
        ToolsPanel tp = new ToolsPanel();
        tp.setVerbose(false, false);
        tp.log("> arduino-cli compile", ToolsPanel.Kind.DIM);
        tp.log("Compiling core...", ToolsPanel.Kind.NORMAL, ToolsPanel.VERBOSE_COMPILE);
        tp.log("/x/avr-gcc -c a.c", ToolsPanel.Kind.NORMAL, ToolsPanel.VERBOSE_COMPILE);
        tp.log("Done compiling.", ToolsPanel.Kind.OK);
        assertEquals("> arduino-cli compile\nDone compiling.\n", tp.logText(false));
        assertEquals("> arduino-cli compile\nCompiling core...\n/x/avr-gcc -c a.c\nDone compiling.\n", tp.logText(true));
        assertEquals(2, tp.hiddenCount());
        tp.setVerbose(true, false);
        assertEquals(0, tp.hiddenCount());
        tp.clearOutput();
        assertEquals("", tp.logText(true));
    }

    @Test
    public void textSizeStaysInRange() {
        java.util.prefs.Preferences prefs = AppData.prefs();
        int mine = prefs.getInt("logFontSize", Theme.MONO_FONT.getSize()); // put back afterwards: don't change the user's setting
        ToolsPanel tp = new ToolsPanel();
        tp.setFontSize(100);
        assertEquals(ToolsPanel.FONT_MAX, tp.fontSize());
        tp.setFontSize(1);
        assertEquals(ToolsPanel.FONT_MIN, tp.fontSize());
        tp.setFontSize(mine);
    }
}
