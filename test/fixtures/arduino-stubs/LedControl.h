// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: LedControl (MAX7219), declarations as in wayoda/LedControl
#pragma once
#include <Arduino.h>
class LedControl {
 public:
  LedControl(int dataPin, int clkPin, int csPin, int numDevices = 1);
  int getDeviceCount(); void shutdown(int addr, bool status); void setScanLimit(int addr, int limit);
  void setIntensity(int addr, int intensity); void clearDisplay(int addr);
  void setLed(int addr, int row, int col, boolean state); void setRow(int addr, int row, byte value);
  void setColumn(int addr, int col, byte value); void setDigit(int addr, int digit, byte value, boolean dp);
  void setChar(int addr, int digit, char value, boolean dp);
};
