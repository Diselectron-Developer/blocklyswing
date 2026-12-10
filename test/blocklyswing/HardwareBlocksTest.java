/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import static org.junit.Assert.*;
import static blocklyswing.TestSupport.*;

import org.junit.Test;

public class HardwareBlocksTest {

    /** Lets any Ant runner (with or without ant-junit4) run these JUnit 4 tests. */
    public static junit.framework.Test suite() {
        return new junit.framework.JUnit4TestAdapter(HardwareBlocksTest.class);
    }


    @Test
    public void lcdNeoPixelSensorsOnUno() {
        Workspace ws = new Workspace();
        Block setup = nb("setup");
        Block loop = nb("loop");
        ws.roots.add(setup);
        ws.roots.add(loop);
        Block li = nb("lcd_init");
        setup.putStmt("children", li);
        Block ni = nb("neo_init");
        li.setNext(ni);
        ni.setNext(nb("dht_init"));
        Block iff = nb("if");
        iff.plug("condition", nb("button_pressed"));
        loop.putStmt("children", iff);
        Block lp = nb("lcd_print");
        lp.plug("value", nb("ultrasonic"));
        iff.putStmt("children", lp);
        Block fill = nb("neo_fill");
        lp.setNext(fill);
        Block show = nb("neo_show");
        fill.setNext(show);
        Block lp2 = nb("lcd_print");
        lp2.plug("value", nb("dht_temp"));
        show.setNext(lp2);
        String c = code(ws, board("Uno"));

        String inc = "#include <LiquidCrystal_I2C.h>";
        assertEquals("include once", c.indexOf(inc), c.lastIndexOf(inc));
        assertTrue(c.contains("#include <Wire.h>") && c.contains("#include <Adafruit_NeoPixel.h>") && c.contains("#include <DHT.h>"));
        assertTrue(c.contains("LiquidCrystal_I2C lcd(0x27, 16, 2);"));
        assertTrue(c.contains("Adafruit_NeoPixel strip(8, 6, NEO_GRB + NEO_KHZ800);"));
        assertTrue(c.contains("DHT dht(4, DHT11);"));
        assertTrue("uses lcd.begin()", c.contains("lcd.begin();") && !c.contains("lcd.init"));
        assertEquals("helper once", 2, c.split("bool buttonPressed\\(uint8_t pin\\) \\{", -1).length);
        assertTrue(c.contains("long readDistanceCm(int trigPin, int echoPin) {"));
        assertTrue(c.contains("if (buttonPressed(2)) {"));
        assertTrue(c.contains("lcd.print(readDistanceCm(9, 10));"));
    }

    @Test
    public void wifiOnlyOnEspBoards() {
        assertFalse(board("Uno").showsCategory("WiFi"));
        assertTrue(board("ESP32").showsCategory("WiFi"));
        assertTrue(board("8266").showsCategory("WiFi"));
    }

    private String webSketch(Board b) {
        Workspace w = new Workspace();
        Block s = nb("setup");
        Block l = nb("loop");
        w.roots.add(s);
        w.roots.add(l);
        Block wc = nb("wifi_connect");
        s.putStmt("children", wc);
        Block on = nb("web_on");
        on.paramValues.put("func", "handleRoot");
        wc.setNext(on);
        on.setNext(nb("web_begin"));
        l.putStmt("children", nb("web_handle"));
        Block fn = nb("func_def");
        fn.paramValues.put("name", "handleRoot");
        w.roots.add(fn);
        fn.putStmt("children", nb("web_send"));
        return code(w, b);
    }

    @Test
    public void webServerUsesBoardHeaders() {
        String e32 = webSketch(board("ESP32"));
        assertTrue(e32.contains("#include <WiFi.h>") && e32.contains("#include <WebServer.h>"));
        assertTrue(e32.contains("WebServer server(80);"));
        assertTrue(e32.contains("server.on(\"/\", handleRoot);"));
        String e8266 = webSketch(board("8266"));
        assertTrue(e8266.contains("#include <ESP8266WiFi.h>") && e8266.contains("#include <ESP8266WebServer.h>"));
        assertTrue(e8266.contains("ESP8266WebServer server(80);"));
    }
}
