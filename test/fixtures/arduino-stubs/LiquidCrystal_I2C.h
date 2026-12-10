// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
#define LCD_5x8DOTS 0x00
class LiquidCrystal_I2C : public Print {
 public:
  LiquidCrystal_I2C(uint8_t lcd_Addr, uint8_t lcd_cols, uint8_t lcd_rows, uint8_t charsize = LCD_5x8DOTS);
  void begin(); void begin(uint8_t cols, uint8_t rows, uint8_t charsize = LCD_5x8DOTS); void init();
  void clear(); void home(); void noDisplay(); void display(); void noBlink(); void blink(); void noCursor(); void cursor();
  void scrollDisplayLeft(); void scrollDisplayRight(); void leftToRight(); void rightToLeft(); void autoscroll(); void noAutoscroll();
  void noBacklight(); void backlight(); void createChar(uint8_t, uint8_t[]); void setCursor(uint8_t col, uint8_t row);
  size_t write(uint8_t) override;
};
