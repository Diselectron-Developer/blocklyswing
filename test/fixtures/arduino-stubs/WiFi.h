// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
typedef enum { WL_IDLE_STATUS = 0, WL_NO_SSID_AVAIL = 1, WL_SCAN_COMPLETED = 2, WL_CONNECTED = 3, WL_CONNECT_FAILED = 4,
  WL_CONNECTION_LOST = 5, WL_DISCONNECTED = 6 } wl_status_t;
typedef enum { WIFI_OFF = 0, WIFI_STA = 1, WIFI_AP = 2, WIFI_AP_STA = 3 } WiFiMode_t;
class IPAddress : public Printable { public: IPAddress(); IPAddress(uint8_t, uint8_t, uint8_t, uint8_t); String toString() const;
  size_t printTo(Print &p) const override; };
class WiFiClass {
 public:
  wl_status_t begin(const char *ssid, const char *passphrase = NULL); wl_status_t status(); bool mode(WiFiMode_t m);
  bool softAP(const char *ssid, const char *psk = NULL); IPAddress softAPIP(); IPAddress localIP(); bool disconnect(bool wifioff = false);
  int32_t RSSI(); String SSID() const; String macAddress(); int8_t scanNetworks(); String SSID(uint8_t i); int32_t RSSI(uint8_t i);
  bool setAutoReconnect(bool); bool isConnected(); bool hostname(const char *); bool setHostname(const char *);
};
extern WiFiClass WiFi;
