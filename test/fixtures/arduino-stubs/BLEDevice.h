// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: ESP32 BLE library (declarations only). getValue() returns String as in 3.x;
// the blocks call .c_str() on it so the same code builds with 2.x's std::string.
#pragma once
#include <Arduino.h>
class BLEUUID { public: BLEUUID(const char *uuid); };
class BLEDescriptor { public: virtual ~BLEDescriptor() {} };
class BLE2902 : public BLEDescriptor { public: BLE2902(); void setNotifications(bool flag); };
class BLECharacteristic;
class BLECharacteristicCallbacks {
 public:
  virtual ~BLECharacteristicCallbacks() {}
  virtual void onRead(BLECharacteristic *pCharacteristic) {}
  virtual void onWrite(BLECharacteristic *pCharacteristic) {}
};
class BLECharacteristic {
 public:
  static const uint32_t PROPERTY_READ = 1 << 0; static const uint32_t PROPERTY_WRITE = 1 << 1;
  static const uint32_t PROPERTY_NOTIFY = 1 << 2; static const uint32_t PROPERTY_WRITE_NR = 1 << 5;
  String getValue(); void setValue(uint8_t *data, size_t size); void setValue(String value);
  void notify(bool is_notification = true); void addDescriptor(BLEDescriptor *pDescriptor);
  void setCallbacks(BLECharacteristicCallbacks *pCallbacks);
};
class BLEService {
 public:
  BLECharacteristic *createCharacteristic(const char *uuid, uint32_t properties);
  void start(); BLEUUID getUUID();
};
class BLEServer;
class BLEServerCallbacks {
 public:
  virtual ~BLEServerCallbacks() {}
  virtual void onConnect(BLEServer *pServer) {}
  virtual void onDisconnect(BLEServer *pServer) {}
};
class BLEServer {
 public:
  BLEService *createService(const char *uuid); void setCallbacks(BLEServerCallbacks *pCallbacks);
  void startAdvertising(); uint32_t getConnectedCount();
};
class BLEAdvertising { public: void addServiceUUID(const char *serviceUUID); void start(); void setScanResponse(bool); };
class BLEDevice {
 public:
  static void init(String deviceName); static BLEServer *createServer();
  static BLEAdvertising *getAdvertising(); static void startAdvertising();
};
