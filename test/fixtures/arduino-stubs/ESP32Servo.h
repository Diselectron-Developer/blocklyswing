// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
class Servo {
 public:
  Servo(); uint8_t attach(int pin); uint8_t attach(int pin, int min, int max); void detach();
  void write(int value); void writeMicroseconds(int value); int read(); int readMicroseconds(); bool attached();
};
