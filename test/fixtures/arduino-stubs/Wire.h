// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
class TwoWire : public Stream {
 public:
  void begin(); void begin(uint8_t address); void begin(int sda, int scl); void setClock(uint32_t);
  void beginTransmission(uint8_t); uint8_t endTransmission(void); uint8_t endTransmission(uint8_t);
  uint8_t requestFrom(uint8_t, uint8_t); uint8_t requestFrom(int, int);
  size_t write(uint8_t) override; size_t write(const uint8_t *, size_t);
};
extern TwoWire Wire;
