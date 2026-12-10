// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: ESP32 BluetoothSerial (declarations only, as in arduino-esp32 2.x / 3.x)
#pragma once
#include <Arduino.h>
class BluetoothSerial : public Stream {
 public:
  BluetoothSerial();
  bool begin(const String &localName = "ESP32", bool isInitiator = false);
  int available() override; int peek() override; int read() override;
  size_t write(uint8_t c) override; size_t write(const uint8_t *buf, size_t len) override; void flush() override;
  void end(bool releaseMemory = false);
  bool connected() const; bool hasClient() const; void setPin(const char *pin);
  using Print::write;
};
