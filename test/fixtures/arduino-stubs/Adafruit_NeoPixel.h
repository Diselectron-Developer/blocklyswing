// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
typedef uint16_t neoPixelType;
#define NEO_RGB 0x06
#define NEO_GRB 0x52
#define NEO_RGBW 0x1B
#define NEO_GRBW 0x5A
#define NEO_KHZ800 0x0000
#define NEO_KHZ400 0x0100
class Adafruit_NeoPixel {
 public:
  Adafruit_NeoPixel(uint16_t n, int16_t pin = 6, neoPixelType type = NEO_GRB + NEO_KHZ800);
  void begin(void); void show(void); void setPin(int16_t p);
  void setPixelColor(uint16_t n, uint8_t r, uint8_t g, uint8_t b); void setPixelColor(uint16_t n, uint8_t r, uint8_t g, uint8_t b, uint8_t w);
  void setPixelColor(uint16_t n, uint32_t c); void fill(uint32_t c = 0, uint16_t first = 0, uint16_t count = 0);
  void setBrightness(uint8_t); void clear(void); void updateLength(uint16_t n);
  uint8_t getBrightness(void) const; uint16_t numPixels(void) const; uint32_t getPixelColor(uint16_t n) const;
  static uint32_t Color(uint8_t r, uint8_t g, uint8_t b); static uint32_t Color(uint8_t r, uint8_t g, uint8_t b, uint8_t w);
  static uint32_t ColorHSV(uint16_t hue, uint8_t sat = 255, uint8_t val = 255); static uint32_t gamma32(uint32_t x);
  void rainbow(uint16_t first_hue = 0, int8_t reps = 1, uint8_t saturation = 255, uint8_t brightness = 255, bool gammify = true);
};
