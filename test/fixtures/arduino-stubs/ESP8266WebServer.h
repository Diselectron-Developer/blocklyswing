// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
#pragma once
#include <Arduino.h>
#ifndef HTTP_METHOD_DEFINED
#define HTTP_METHOD_DEFINED
enum HTTPMethod { HTTP_ANY, HTTP_GET, HTTP_HEAD, HTTP_POST, HTTP_PUT, HTTP_PATCH, HTTP_DELETE, HTTP_OPTIONS };
#endif
class ESP8266WebServer {
 public:
  typedef std::function<void(void)> THandlerFunction;
  ESP8266WebServer(int port = 80); void begin(); void close(); void stop(); void handleClient();
  void on(const String &uri, THandlerFunction handler); void on(const String &uri, HTTPMethod method, THandlerFunction fn);
  void onNotFound(THandlerFunction fn); String uri(); HTTPMethod method(); String arg(const String &name); String arg(int i);
  int args(); bool hasArg(const String &name); void sendHeader(const String &name, const String &value, bool first = false);
  void send(int code, const char *content_type = NULL, const String &content = String(""));
  void send(int code, const String &content_type, const String &content);
};
