/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Finding Arduino installations (test/fixtures/installs holds empty look-alikes). */
public class ArduinoFinderTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(ArduinoFinderTest.class);
    }

    private static final File ROOT = new File("test/fixtures/installs");

    @Test
    public void findsEachKindBestFirst() {
        List<ArduinoFinder.Install> all = ArduinoFinder.scan(Arrays.asList(ROOT));
        assertEquals(3, all.size());
        assertEquals("the one with board cores first", ArduinoFinder.Kind.IDE1_PORTABLE, all.get(0).kind);
        assertEquals(ArduinoFinder.Kind.IDE2, all.get(1).kind);
        assertEquals("2.3.4", all.get(1).version);
        assertNotNull("IDE 2 brings arduino-cli", all.get(1).cli);
        assertEquals(ArduinoFinder.Kind.CLI, all.get(2).kind);
    }

    @Test
    public void portableIdeKeepsEverythingInside() {
        ArduinoFinder.Install ide = ArduinoFinder.identify(new File(ROOT, "arduino-1.8.19"));
        assertEquals("1.8.19", ide.version);
        assertEquals(new File(ROOT, "arduino-1.8.19/portable"), ide.dataDir);
        assertEquals(new File(ROOT, "arduino-1.8.19/portable/sketchbook"), ide.sketchbook);
        assertEquals("bundled AVR + portable ESP8266", 2, ide.cores());
        ArduinoEnv env = ArduinoEnv.scan(ide.dataDir.getPath(), ide.sketchbook.getPath(), ide.ideDir.getPath());
        assertTrue(env.found());
        assertEquals(2, env.platforms.size());
        assertEquals("Arduino AVR Boards", env.platforms.get(env.platforms.size() - 1).name);
    }

    @Test
    public void otherFoldersAreIgnored() {
        assertNull(ArduinoFinder.identify(new File(ROOT, "not-arduino-stuff")));
    }

    @Test
    public void windowsInstalledProgramsList() {
        String reg = "HKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\Arduino\n"
                + "    DisplayName    REG_SZ    Arduino\n"
                + "    UninstallString    REG_SZ    \"C:\\Program Files (x86)\\Arduino\\uninstall.exe\"\n"
                + "    DisplayIcon    REG_SZ    C:\\Program Files (x86)\\Arduino\\arduino.exe,0\n"
                + "    InstallLocation    REG_SZ    D:\\Tools\\Arduino IDE\n";
        List<File> dirs = ArduinoFinder.parseRegistryFolders(reg);
        assertEquals(3, dirs.size());
        assertEquals(new File("C:\\Program Files (x86)\\Arduino"), dirs.get(0));
        assertEquals(new File("C:\\Program Files (x86)\\Arduino"), dirs.get(1));
        assertEquals(new File("D:\\Tools\\Arduino IDE"), dirs.get(2));
    }
}
