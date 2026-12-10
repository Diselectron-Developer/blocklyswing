// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: Adafruit GFX (declarations only)
#pragma once
#include <Arduino.h>
class Adafruit_GFX : public Print {
 public:
  Adafruit_GFX(int16_t w, int16_t h);
  virtual void drawPixel(int16_t x, int16_t y, uint16_t color) = 0;
  size_t write(uint8_t) override;
  void drawLine(int16_t x0, int16_t y0, int16_t x1, int16_t y1, uint16_t color);
  void drawRect(int16_t x, int16_t y, int16_t w, int16_t h, uint16_t color);
  void fillRect(int16_t x, int16_t y, int16_t w, int16_t h, uint16_t color);
  void drawCircle(int16_t x0, int16_t y0, int16_t r, uint16_t color);
  void fillCircle(int16_t x0, int16_t y0, int16_t r, uint16_t color);
  void drawBitmap(int16_t x, int16_t y, const uint8_t bitmap[], int16_t w, int16_t h, uint16_t color);
  void setCursor(int16_t x, int16_t y); void setTextColor(uint16_t c); void setTextSize(uint8_t s);
  void setTextWrap(bool w); void setRotation(uint8_t r); int16_t width() const; int16_t height() const;
};
