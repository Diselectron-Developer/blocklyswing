// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: AVR / ESP8266 SoftwareSerial (declarations only)
#pragma once
#include <Arduino.h>
class SoftwareSerial : public Stream {
 public:
  SoftwareSerial(uint8_t receivePin, uint8_t transmitPin, bool inverse_logic = false);
  void begin(long speed); bool listen(); void end(); bool isListening(); bool overflow();
  int available() override; int read() override; int peek() override; size_t write(uint8_t byte) override;
  void flush() override; operator bool();
  using Print::write;
};
