/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.file.Files;
import java.util.prefs.Preferences;
import org.junit.Test;

/** The data folder and the settings file that replaces the registry. */
public class AppDataTest {

    /** Lets NetBeans 8.2's Ant script run these JUnit 4 tests (it has no ant-junit4). */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(AppDataTest.class);
    }

    @Test
    public void settingsSurviveARestart() throws Exception {
        File dir = Files.createTempDirectory("bsdata").toFile();
        File f = new File(dir, "settings.properties");
        Preferences p = new AppData.FilePrefs(f).node("/blocklyswing");
        p.put("language", "si");
        p.putBoolean("darkTheme", false);
        p.putInt("logFontSize", 15);
        p.put("recent", "C:\\a b\\x.bsw\nD:\\සිංහල.bsw\n");
        p.node("boards").put("fav", "arduino:avr:nano");
        p.flush();
        assertTrue(f.isFile());

        Preferences q = new AppData.FilePrefs(f).node("/blocklyswing"); // as after a restart
        assertEquals("si", q.get("language", "en"));
        assertFalse(q.getBoolean("darkTheme", true));
        assertEquals(15, q.getInt("logFontSize", 0));
        assertEquals("C:\\a b\\x.bsw\nD:\\සිංහල.bsw\n", q.get("recent", ""));
        assertEquals("arduino:avr:nano", q.node("boards").get("fav", ""));
        assertArrayEquals(new String[]{"boards"}, q.childrenNames());
        java.util.List<String> keys = java.util.Arrays.asList(q.keys());
        assertTrue(keys.containsAll(java.util.Arrays.asList("language", "darkTheme", "logFontSize", "recent")));
        assertEquals(4, keys.size());

        q.remove("language");
        q.flush();
        assertEquals("en", new AppData.FilePrefs(f).node("/blocklyswing").get("language", "en"));
        assertFalse(new File(dir, "settings.properties.tmp").exists());
    }

    @Test
    public void oldSettingsAreCopiedOnce() throws Exception {
        File dir = Files.createTempDirectory("bsdata").toFile();
        Preferences old = new AppData.FilePrefs(new File(dir, "old.properties")).node("/v2");
        Preferences now = new AppData.FilePrefs(new File(dir, "settings.properties")).node("/blocklyswing");
        old.put("darkTheme", "false");
        old.put("recent", "C:\\a.bsw\n");
        assertTrue(AppData.copySettings(old, now));
        assertFalse(now.getBoolean("darkTheme", true));
        assertEquals("C:\\a.bsw\n", now.get("recent", ""));
        now.put("darkTheme", "true");
        assertFalse(AppData.copySettings(old, now)); // only into empty settings: newer ones are kept
        assertTrue(now.getBoolean("darkTheme", false));
    }

    @Test
    public void testsUseTheirOwnFolder() {
        String forced = System.getProperty("blocklyswing.data");
        if (forced != null) { // set by the Ant test run (test-sys-prop.blocklyswing.data)
            assertEquals(new File(forced).getAbsoluteFile(), AppData.dir());
            assertFalse(AppData.fellBack());
        }
        assertTrue(AppData.build().isDirectory());
        assertTrue(AppData.dir().getPath(), AppData.autosave().getPath().startsWith(AppData.dir().getPath()));
    }
}
