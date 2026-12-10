// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
struct EEPROMClass {
  uint8_t read(int idx); void write(int idx, uint8_t val); void update(int idx, uint8_t val);
  template <typename T> T &get(int idx, T &t); template <typename T> const T &put(int idx, const T &t);
  uint16_t length(); void begin(size_t size); bool commit(); void end();
};
extern EEPROMClass EEPROM;
