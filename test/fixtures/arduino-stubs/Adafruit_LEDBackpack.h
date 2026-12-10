// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: Adafruit LED Backpack (declarations only)
#pragma once
#include <Arduino.h>
#include <Wire.h>
#include "Adafruit_GFX.h"
#define LED_ON 1
#define LED_OFF 0
class Adafruit_LEDBackpack {
 public:
  Adafruit_LEDBackpack();
  bool begin(uint8_t _addr = 0x70, TwoWire *theWire = &Wire);
  void setBrightness(uint8_t b); void blinkRate(uint8_t b); void writeDisplay(void); void clear(void);
};
class Adafruit_8x16minimatrix : public Adafruit_LEDBackpack, public Adafruit_GFX {
 public:
  Adafruit_8x16minimatrix(void);
  void drawPixel(int16_t x, int16_t y, uint16_t color) override;
};
