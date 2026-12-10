/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * A target board, loaded from boards/*.json. Add a board by dropping in a
 * file — no code changes:
 * <pre>
 * { "name": "ESP32 Dev Module", "fqbn": "esp32:esp32:esp32",
 *   "servoHeader": "ESP32Servo.h",
 *   "includes": [], "defines": ["#define LED_BUILTIN 2"],
 *   "pins": { "digital": ["2","4","5"], "analog": ["34","35"], "pwm": ["2","4"] },
 *   "categories": null }
 * </pre>
 * "categories" (optional) limits which toolbox categories are shown.
 * "fqbn" is kept for a future compile/upload feature.
 */
public final class Board {

    public final String id, name, fqbn, servoHeader;
    public final List<String> includes, defines, digital, analog, pwm, categories;
    /** Board-specific names used by library blocks, e.g. "wifi" → "WiFi.h". */
    public final java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
    /** Toolbox categories to hide on this board (e.g. WiFi on an Uno). */
    public final List<String> hideCategories = new ArrayList<>();

    /** The matching board of an installed Arduino core (menus, platform), or null. */
    public ArduinoEnv.InstalledBoard installed;
    /** From a BlocklySwing boards/*.json file (true) or only from Arduino (false). */
    public boolean custom = true;
    /** Group shown in the board picker: "BlocklySwing boards" or the core's name. */
    public String group = "";
    /** Options fixed by our JSON's fqbn, e.g. cpu=atmega328 for the Nano. */
    public final java.util.Map<String, String> preset = new java.util.LinkedHashMap<>();

    public Board(String id, String name, String fqbn, String servoHeader, List<String> includes,
            List<String> defines, List<String> digital, List<String> analog, List<String> pwm,
            List<String> categories) {
        this.id = id;
        this.name = name;
        this.fqbn = fqbn;
        this.servoHeader = servoHeader;
        this.includes = includes;
        this.defines = defines;
        this.digital = digital;
        this.analog = analog;
        this.pwm = pwm;
        this.categories = categories;
    }

    /** Pins for a "pin" param: kind is "digital" (default), "analog" or "pwm". */
    public List<String> pins(String kind) {
        if ("analog".equals(kind)) {
            return analog;
        }
        if ("pwm".equals(kind)) {
            return pwm.isEmpty() ? digital : pwm;
        }
        return digital;
    }

    public boolean showsCategory(String cat) {
        return (categories == null || categories.contains(cat)) && !hideCategories.contains(cat);
    }

    /** "@wifi" → this board's value for "wifi" (or null if the board has none). */
    public String header(String key) {
        return headers.get(key);
    }

    @Override
    public String toString() {
        return name;
    }

    /** Stable key for favourites: our file id, or the installed board's fqbn. */
    public String key() {
        return custom ? "json:" + id : fqbn;
    }

    /** vendor:arch:board without options. */
    public String baseFqbn() {
        return baseOf(fqbn);
    }

    static String baseOf(String fqbn) {
        if (fqbn == null) {
            return "";
        }
        String[] p = fqbn.split(":");
        return p.length >= 3 ? p[0] + ":" + p[1] + ":" + p[2] : fqbn;
    }

    /** Option menus of the installed board (CPU speed, flash size…); empty when not installed. */
    public java.util.Collection<ArduinoEnv.Menu> menus() {
        return installed == null ? java.util.Collections.<ArduinoEnv.Menu>emptyList() : installed.menus.values();
    }

    /**
     * Options that differ from Arduino's defaults: the sketch's choice, else
     * our preset. Arduino fills in the rest, so the fqbn stays short.
     */
    public java.util.Map<String, String> effectiveOptions(java.util.Map<String, String> chosen) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (ArduinoEnv.Menu m : menus()) {
            String v = chosenOption(m, chosen);
            if (v != null && !v.equals(m.defaultOption())) {
                out.put(m.id, v); // only what differs from Arduino's default
            }
        }
        if (installed == null) {
            out.putAll(preset); // Arduino not found: keep what our file says
        }
        return out;
    }

    /** The option shown as selected in a menu (sketch choice, preset or default). */
    public String chosenOption(ArduinoEnv.Menu m, java.util.Map<String, String> chosen) {
        String v = chosen == null ? null : chosen.get(m.id);
        if (v == null || !m.options.containsKey(v)) {
            v = preset.get(m.id);
        }
        return v != null && m.options.containsKey(v) ? v : m.defaultOption();
    }

    /** Full fqbn for compile/upload, e.g. esp8266:esp8266:nodemcuv2:xtal=80,eesz=4M2M. */
    public String fqbnWith(java.util.Map<String, String> chosen) {
        String base = baseFqbn();
        if (base.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(base);
        java.util.Map<String, String> opts = effectiveOptions(chosen);
        char sep = ':';
        for (java.util.Map.Entry<String, String> e : opts.entrySet()) {
            sb.append(sep).append(e.getKey()).append('=').append(e.getValue());
            sep = ',';
        }
        return sb.toString();
    }

    // ── Merging with what Arduino has installed ──────────────────────────────
    /**
     * Our boards first (linked to their installed twin, which adds option
     * menus), then every other installed board. A board we have no file for
     * borrows the settings of one of ours with the same architecture
     * (servo header, library headers, hidden categories) and gets its pins
     * from the core's variant header.
     */
    public static List<Board> merge(List<Board> own, ArduinoEnv env, String ownGroup) {
        List<Board> out = new ArrayList<>();
        java.util.Map<String, ArduinoEnv.InstalledBoard> byFqbn = new java.util.HashMap<>();
        if (env != null) {
            for (ArduinoEnv.Platform p : env.platforms) {
                for (ArduinoEnv.InstalledBoard ib : p.boards) {
                    byFqbn.put(ib.fqbn(), ib);
                }
            }
        }
        java.util.Set<String> covered = new java.util.HashSet<>();
        for (Board b : own) {
            b.custom = true;
            b.group = ownGroup;
            b.preset.clear();
            String[] parts = b.fqbn.split(":");
            if (parts.length >= 4) {
                for (String kv : parts[3].split(",")) {
                    int e = kv.indexOf('=');
                    if (e > 0) {
                        b.preset.put(kv.substring(0, e), kv.substring(e + 1));
                    }
                }
            }
            b.installed = byFqbn.get(b.baseFqbn());
            if (b.installed != null) {
                covered.add(b.baseFqbn());
            }
            out.add(b);
        }
        if (env == null) {
            return out;
        }
        java.util.Map<String, PinHeader.Pins> pinCache = new java.util.HashMap<>();
        for (ArduinoEnv.Platform p : env.platforms) {
            Board exact = null, sameArch = null;
            for (Board b : own) {
                String[] f = b.fqbn.split(":");
                if (f.length >= 2 && f[1].equals(p.arch)) {
                    if (exact == null && f[0].equals(p.vendor)) {
                        exact = b;
                    }
                    if (sameArch == null) {
                        sameArch = b;
                    }
                }
            }
            Board template = exact != null ? exact : sameArch;
            for (ArduinoEnv.InstalledBoard ib : p.boards) {
                if (ib.hidden || covered.contains(ib.fqbn())) {
                    continue;
                }
                File h = ib.pinsHeader();
                PinHeader.Pins pins = null;
                if (h != null) {
                    pins = pinCache.get(h.getPath());
                    if (pins == null) {
                        pins = PinHeader.read(h);
                        pinCache.put(h.getPath(), pins);
                    }
                }
                out.add(fromInstalled(ib, pins, template));
            }
        }
        return out;
    }

    private static Board fromInstalled(ArduinoEnv.InstalledBoard ib, PinHeader.Pins pins, Board t) {
        Board base = t != null ? t : fallbackUno();
        boolean esp = ib.platform.arch.startsWith("esp");
        List<String> digital = pins != null && pins.digitalKnown ? pins.digital : base.digital;
        String templateVariant = t != null && t.installed != null ? t.installed.variant : null;
        if (pins != null && !pins.digitalKnown && esp && !pins.namedGpios.isEmpty()
                && ib.variant != null && !ib.variant.equals(templateVariant)) {
            // another ESP chip (S2, S3, C3…): its header names the usable GPIOs
            digital = new ArrayList<>();
            for (long g : pins.namedGpios) {
                digital.add(String.valueOf(g));
            }
            digital.add("LED_BUILTIN");
        }
        List<String> analog = pins != null && !pins.analog.isEmpty() ? pins.analog
                : (pins != null && pins.digitalKnown ? new ArrayList<String>() : base.analog);
        List<String> pwm;
        if (pins != null && pins.pwmKnown) {
            pwm = pins.pwm;
        } else if (pins != null && (pins.digitalKnown || digital != base.digital)) {
            pwm = new ArrayList<>();
            if (esp) { // every GPIO can do PWM on ESP chips
                for (String d : digital) {
                    if (!"LED_BUILTIN".equals(d)) {
                        pwm.add(d);
                    }
                }
            }
        } else {
            pwm = base.pwm;
        }
        List<String> defines = new ArrayList<>(base.defines); // e.g. a guarded LED_BUILTIN
        String id = (ib.platform.vendor + "_" + ib.platform.arch + "_" + ib.id).replaceAll("[^A-Za-z0-9_]", "_");
        Board b = new Board(id, ib.name, ib.fqbn(), base.servoHeader, new ArrayList<>(base.includes), defines,
                new ArrayList<>(digital), new ArrayList<>(analog), new ArrayList<>(pwm), base.categories);
        b.headers.putAll(base.headers);
        b.hideCategories.addAll(base.hideCategories);
        if (t == null && !esp) {
            if (!b.hideCategories.contains("WiFi")) {
                b.hideCategories.add("WiFi");
            }
        }
        if (!"esp32".equals(ib.platform.arch) && !b.hideCategories.contains(ESP32_BT)) {
            b.hideCategories.add(ESP32_BT); // classic Bluetooth / BLE blocks need an ESP32
        }
        b.installed = ib;
        b.custom = false;
        b.group = ib.platform.name;
        return b;
    }

    // ── Loading ──────────────────────────────────────────────────────────────
    public static List<Board> loadAll(File dir, List<String> warnings) {
        List<Board> out = new ArrayList<>();
        File[] files = dir.isDirectory() ? dir.listFiles((d, n) -> n.toLowerCase().endsWith(".json")) : null;
        if (files != null) {
            Arrays.sort(files, Comparator.comparing(File::getName));
            for (File f : files) {
                try {
                    String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                    if (!json.isEmpty() && json.charAt(0) == '﻿') {
                        json = json.substring(1);
                    }
                    if (BswSeal.check(json) != BswSeal.Status.OK) { // only files BlocklySwing shipped
                        warnings.add("boards/" + f.getName() + ": " + Msg.t("seal.blocksFile", "changed outside BlocklySwing, so it isn't loaded"));
                        continue;
                    }
                    out.add(parse(f.getName().replaceAll("(?i)\\.json$", ""), json));
                } catch (IOException | IllegalArgumentException e) {
                    warnings.add("boards/" + f.getName() + ": " + e.getMessage());
                }
            }
        }
        if (out.isEmpty()) {
            out.add(fallbackUno());
        }
        return out;
    }

    static Board parse(String id, String json) {
        Map<String, Object> m = MiniJson.obj(MiniJson.parse(json));
        if (m == null) {
            throw new IllegalArgumentException("top level must be an object");
        }
        Map<String, Object> pins = MiniJson.obj(m.get("pins"));
        if (pins == null) {
            pins = new java.util.HashMap<>();
        }
        Object cats = m.get("categories");
        Board b = new Board(id, MiniJson.str(m, "name", id), MiniJson.str(m, "fqbn", ""),
                MiniJson.str(m, "servoHeader", "Servo.h"),
                strings(m.get("includes")), strings(m.get("defines")),
                strings(pins.get("digital")), strings(pins.get("analog")), strings(pins.get("pwm")),
                cats == null ? null : strings(cats));
        Map<String, Object> h = MiniJson.obj(m.get("headers"));
        if (h != null) {
            for (String k : h.keySet()) {
                b.headers.put(k, MiniJson.str(h, k, ""));
            }
        }
        b.hideCategories.addAll(strings(m.get("hideCategories")));
        return b;
    }

    private static List<String> strings(Object o) {
        List<String> l = new ArrayList<>();
        for (Object v : MiniJson.arr(o)) {
            if (v != null) {
                l.add(v instanceof java.math.BigDecimal ? ((java.math.BigDecimal) v).toPlainString() : v.toString());
            }
        }
        return l;
    }

    /** Blocks only ESP32 boards have. */
    static final String ESP32_BT = "ESP32 Bluetooth";

    public static Board fallbackUno() {
        Board b = fallbackUno0();
        b.hideCategories.add("WiFi");
        b.hideCategories.add(ESP32_BT);
        return b;
    }

    private static Board fallbackUno0() {
        List<String> d = new ArrayList<>();
        for (int i = 0; i <= 13; i++) {
            d.add(String.valueOf(i));
        }
        d.add("LED_BUILTIN");
        return new Board("arduino_uno", "Arduino Uno", "arduino:avr:uno", "Servo.h",
                new ArrayList<String>(), new ArrayList<String>(), d,
                Arrays.asList("A0", "A1", "A2", "A3", "A4", "A5"),
                Arrays.asList("3", "5", "6", "9", "10", "11"), null);
    }
}
