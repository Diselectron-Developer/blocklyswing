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
import java.util.regex.Matcher;
import java.util.prefs.Preferences;
import org.junit.Test;

/** Reading arduino-cli's output (formats taken from arduino-cli 1.1 and 0.x). */
public class ArduinoCliTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(ArduinoCliTest.class);
    }


    @Test
    public void portsFromCurrentFormat() {
        String json = "{\"detected_ports\":[{\"matching_boards\":[{\"name\":\"Arduino Uno\",\"fqbn\":\"arduino:avr:uno\"}],"
                + "\"port\":{\"address\":\"COM5\",\"label\":\"COM5\",\"protocol\":\"serial\",\"protocol_label\":\"Serial Port (USB)\"}},"
                + "{\"port\":{\"address\":\"COM7\",\"label\":\"COM7\",\"protocol\":\"serial\",\"protocol_label\":\"Serial Port (USB)\"}},"
                + "{\"port\":{\"address\":\"192.168.1.20\",\"label\":\"esp32-ota\",\"protocol\":\"network\"}}]}";
        List<ArduinoCli.Port> ps = ArduinoCli.parsePorts(json);
        assertEquals("network (OTA) ports are left out", 2, ps.size());
        assertEquals("COM5", ps.get(0).address);
        assertEquals("Arduino Uno", ps.get(0).boardName);
        assertEquals("arduino:avr:uno", ps.get(0).boardFqbn);
        assertNull(ps.get(1).boardName);
        assertEquals("COM5  (Arduino Uno)", ps.get(0).toString());
    }

    @Test
    public void portsFromOlderFormatAndEmpty() {
        String old = "[{\"port\":{\"address\":\"/dev/ttyUSB0\",\"label\":\"/dev/ttyUSB0\",\"protocol\":\"serial\"},"
                + "\"matching_boards\":[{\"name\":\"NodeMCU 1.0 (ESP-12E Module)\",\"fqbn\":\"esp8266:esp8266:nodemcuv2\"}]}]";
        assertEquals("NodeMCU 1.0 (ESP-12E Module)", ArduinoCli.parsePorts(old).get(0).boardName);
        // what arduino-cli 1.1.1 prints with nothing plugged in (and no internet)
        String none = "{\n  \"detected_ports\": [],\n  \"warnings\": [\"Error initializing instance: …\"]\n}";
        assertTrue(ArduinoCli.parsePorts(none).isEmpty());
    }

    @Test
    public void compilerErrorsAreRecognised() {
        Matcher m = ToolsPanel.DIAG.matcher(
                "C:\\Users\\me\\.blocklyswing\\build\\sketches\\blink\\blink.ino:11:3: error: 'strip' was not declared in this scope");
        assertTrue(m.matches());
        assertEquals("11", m.group(2));
        assertEquals("error", m.group(4));
        assertTrue(ToolsPanel.DIAG.matcher("/tmp/x/x.ino:4:1: fatal error: Adafruit_NeoPixel.h: No such file or directory").matches());
        assertEquals(ToolsPanel.Kind.WARNING, ToolsPanel.classify("/tmp/x/x.ino:7:5: warning: unused variable 'a'"));
        assertEquals(ToolsPanel.Kind.ERROR, ToolsPanel.classify("Compilation error: exit status 1"));
        assertEquals(ToolsPanel.Kind.ERROR, ToolsPanel.classify("Error during build: Platform 'arduino:avr' not found: platform not installed"));
        assertEquals(ToolsPanel.Kind.NORMAL, ToolsPanel.classify("Sketch uses 924 bytes (2%) of program storage space."));
    }

    @Test
    public void progressBarsSplitIntoLines() throws Exception {
        String raw = "Writing | ### | 10%\rWriting | ###### | 50%\r\nDone\n";
        List<String> lines = new ArrayList<>();
        ArduinoCli.readLines(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)), lines::add);
        assertEquals(3, lines.size());
        assertEquals("Writing | ###### | 50%", lines.get(1));
        assertEquals("Done", lines.get(2));
    }

    @Test
    public void commandLines() {
        java.io.File b = new java.io.File("out"), s = new java.io.File("blink");
        assertEquals("[compile, --fqbn, arduino:avr:nano:cpu=atmega328old, --build-path, out, --warnings, default, blink]",
                ArduinoCli.compileArgs("arduino:avr:nano:cpu=atmega328old", b, s).toString());
        assertEquals("[upload, -p, COM5, --fqbn, arduino:avr:uno, --input-dir, out, blink]",
                ArduinoCli.uploadArgs("arduino:avr:uno", "COM5", b, s).toString());
    }

    @Test
    public void sketchFolderNames() {
        assertEquals("button_modes", MainWindow.sketchName("button_modes"));
        assertEquals("sketch_1_blink", MainWindow.sketchName("1 blink"));
        assertEquals("Untitled_2", MainWindow.sketchName("Untitled 2"));
        assertEquals("sketch_", MainWindow.sketchName("සිංහල"));
    }

}
