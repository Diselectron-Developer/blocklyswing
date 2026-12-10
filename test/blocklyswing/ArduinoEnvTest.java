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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

/** Reading an Arduino install (test/fixtures holds trimmed copies of real cores). */
public class ArduinoEnvTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(ArduinoEnvTest.class);
    }


    private static ArduinoEnv env;
    private static List<Board> all;

    @BeforeClass
    public static void scan() {
        env = ArduinoEnv.scan("test/fixtures/arduino15", "test/fixtures/sketchbook", "test/fixtures/no-ide");
        all = Board.merge(Board.loadAll(new File("boards"), new ArrayList<String>()), env, "BlocklySwing boards");
    }

    @After
    public void noEnv() {
        ArduinoEnv.current = null;
    }

    private static Board find(String fqbnOrName) {
        for (Board b : all) {
            if (b.baseFqbn().equals(fqbnOrName) && !b.custom || b.name.equals(fqbnOrName)) {
                return b;
            }
        }
        fail("no board " + fqbnOrName);
        return null;
    }

    @Test
    public void findsCoresAndBoards() {
        assertTrue(env.found());
        assertEquals(3, env.platforms.size());
        assertEquals("Arduino AVR Boards", env.platforms.get(0).name);
        assertTrue(env.boardCount() > 25);
    }

    @Test
    public void ourBoardsComeFirstAndGainMenus() {
        Board nano = find("Arduino Nano");
        assertTrue(nano.custom);
        assertSame(all.get(1), nano);
        assertEquals(Arrays.asList("cpu"), new ArrayList<>(nano.installed.menus.keySet()));
        assertEquals("Processor", nano.installed.menus.get("cpu").label);
        // our file fixes cpu=atmega328, which is also Arduino's default: no options in the fqbn
        assertEquals("arduino:avr:nano", nano.fqbnWith(null));
        Map<String, String> old = new LinkedHashMap<>();
        old.put("cpu", "atmega328old");
        assertEquals("arduino:avr:nano:cpu=atmega328old", nano.fqbnWith(old));
    }

    @Test
    public void installedTwinIsNotListedTwice() {
        int unos = 0;
        for (Board b : all) {
            if (b.baseFqbn().equals("arduino:avr:uno")) {
                unos++;
            }
        }
        assertEquals(1, unos);
    }

    @Test
    public void pinsFromVariantHeaders() {
        Board leo = find("arduino:avr:leonardo");
        assertFalse(leo.custom);
        assertEquals("Arduino AVR Boards", leo.group);
        assertEquals(Arrays.asList("3", "5", "6", "9", "10", "11", "13"), leo.pwm);
        assertEquals(12, leo.analog.size());
        assertTrue(leo.hideCategories.contains("WiFi"));

        Board d1 = find("esp8266:esp8266:d1_mini");
        assertEquals(Arrays.asList("D0", "D1", "D2", "D3", "D4", "D5", "D6", "D7", "D8", "LED_BUILTIN"), d1.digital);
        assertEquals(Arrays.asList("A0"), d1.analog);
        assertEquals("ESP8266WebServer", d1.header("webserverClass"));
        assertFalse(d1.hideCategories.contains("WiFi"));

        Board generic = find("esp8266:esp8266:generic");
        assertFalse("flash pins 6–11 are left out", generic.digital.contains("6") || generic.digital.contains("11"));
    }

    @Test
    public void otherEspChipsGetTheirOwnPins() {
        Board s3 = find("esp32:esp32:esp32s3");
        assertTrue(s3.digital.contains("1") && s3.digital.contains("20"));
        assertFalse("classic ESP32 pins don't apply to S3", s3.digital.contains("34"));
        assertEquals("ESP32Servo.h", s3.servoHeader);
        assertTrue(s3.menus().size() > 5);
    }

    @Test
    public void optionsKeepOnlyChanges() {
        Board node = find("ESP8266 NodeMCU");
        assertEquals("esp8266:esp8266:nodemcuv2", node.fqbnWith(null));
        Map<String, String> o = new LinkedHashMap<>();
        o.put("xtal", "160");
        o.put("eesz", "4M2M"); // the default: left out
        o.put("nonsense", "x"); // not a menu: ignored
        assertEquals("esp8266:esp8266:nodemcuv2:xtal=160", node.fqbnWith(o));
    }

    @Test
    public void optionsAreSavedWithTheSketch() {
        Board node = find("ESP8266 NodeMCU");
        Workspace ws = new Workspace();
        ws.roots.add(nb("loop"));
        ws.boardOptions.put("xtal", "160");
        String json = WorkspaceIO.toJson(ws, node.name, node.fqbnWith(ws.boardOptions));
        WorkspaceIO.Result r = WorkspaceIO.fromJson(json, defs());
        assertEquals("160", r.boardOptions.get("xtal"));
        assertEquals("esp8266:esp8266:nodemcuv2:xtal=160", r.fqbn);
        assertTrue(new CodeGenerator().generate(ws, node, false).code
                .contains("// Board: esp8266:esp8266:nodemcuv2:xtal=160\n"));
    }

    @Test
    public void missingLibrariesAreFlagged() {
        ArduinoEnv.current = env;
        Board uno = find("Arduino Uno");
        Workspace ws = new Workspace();
        ws.board = uno;
        Block setup = nb("setup");
        ws.roots.add(setup);
        Block lcd = nb("lcd_init");
        setup.putStmt("children", lcd);
        Block neo = nb("neo_init");
        lcd.setNext(neo);
        Block ee = nb("eeprom_write");
        neo.setNext(ee);
        ws.validate();
        assertTrue("LiquidCrystal_I2C is in the sketchbook", lcd.warnings.isEmpty());
        assertTrue("EEPROM comes with the AVR core", ee.warnings.isEmpty());
        assertEquals(1, neo.warnings.size());
        assertTrue(neo.warnings.get(0).contains("Adafruit NeoPixel"));
    }

    @Test
    public void noArduinoMeansNoLibraryWarnings() {
        ArduinoEnv.current = ArduinoEnv.scan("test/fixtures/nowhere", "test/fixtures/nowhere", "test/fixtures/nowhere");
        assertFalse(ArduinoEnv.current.found());
        Workspace ws = new Workspace();
        ws.board = Board.fallbackUno();
        Block setup = nb("setup");
        ws.roots.add(setup);
        Block neo = nb("neo_init");
        setup.putStmt("children", neo);
        ws.validate();
        assertTrue(neo.warnings.isEmpty());
    }

    @Test
    public void pinHeaderPreprocessor() {
        PinHeader.Pins uno = PinHeader.read(new File(
                "test/fixtures/arduino15/packages/arduino/hardware/avr/1.8.6/variants/standard/pins_arduino.h"));
        assertEquals("the #else branch (not ATmega8)", Arrays.asList("3", "5", "6", "9", "10", "11"), uno.pwm);
        PinHeader.Pins nano = PinHeader.read(new File(
                "test/fixtures/arduino15/packages/arduino/hardware/avr/1.8.6/variants/eightanaloginputs/pins_arduino.h"));
        assertEquals("#include + #undef", 8, nano.analog.size());
    }

    @Test
    public void versionsCompareNumerically() {
        assertTrue(ArduinoEnv.compareVersions("1.8.10", "1.8.9") > 0);
        assertTrue(ArduinoEnv.compareVersions("3.0.7", "3.1.0") < 0);
    }
}
