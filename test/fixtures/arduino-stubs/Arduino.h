// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in for the Arduino core: declarations only, for g++ -fsyntax-only.
#pragma once
#ifndef ARDUINO
#define ARDUINO 10819
#endif
#include <stdint.h>
#include <stddef.h>
#include <math.h>
#include <string.h>
#include <stdlib.h>
#include <functional>
typedef uint8_t byte; typedef uint16_t word; typedef bool boolean;
#define HIGH 1
#define LOW 0
#define INPUT 0
#define OUTPUT 1
#define INPUT_PULLUP 2
#define LED_BUILTIN 13
#define A0 14
#define A1 15
#define A2 16
#define A3 17
#define A4 18
#define A5 19
#define A6 20
#define A7 21
#define D0 16
#define D1 5
#define D2 4
#define D3 0
#define D4 2
#define D5 14
#define D6 12
#define D7 13
#define D8 15
#define PI 3.1415926535897932384626433832795
#define HALF_PI 1.5707963267948966192313216916398
#define TWO_PI 6.283185307179586476925286766559
#define DEG_TO_RAD 0.017453292519943295769236907684886
#define RAD_TO_DEG 57.295779513082320876798154814105
#define DEC 10
#define HEX 16
#define OCT 8
#define BIN 2
#define CHANGE 1
#define FALLING 2
#define RISING 3
#define LSBFIRST 0
#define MSBFIRST 1
#define DEFAULT 1
#define EXTERNAL 0
#define INTERNAL 3
#define F(s) (reinterpret_cast<const __FlashStringHelper *>(s))
#define PROGMEM
#define min(a,b) ((a)<(b)?(a):(b))
#define max(a,b) ((a)>(b)?(a):(b))
#define constrain(amt,low,high) ((amt)<(low)?(low):((amt)>(high)?(high):(amt)))
#define sq(x) ((x)*(x))
#define radians(deg) ((deg)*DEG_TO_RAD)
#define degrees(rad) ((rad)*RAD_TO_DEG)
#define lowByte(w) ((uint8_t) ((w) & 0xff))
#define highByte(w) ((uint8_t) ((w) >> 8))
#define bitRead(value, bit) (((value) >> (bit)) & 0x01)
#define bitSet(value, bit) ((value) |= (1UL << (bit)))
#define bitClear(value, bit) ((value) &= ~(1UL << (bit)))
#define bitWrite(value, bit, bitvalue) ((bitvalue) ? bitSet(value, bit) : bitClear(value, bit))
#define bit(b) (1UL << (b))
#define digitalPinToInterrupt(p) (p)
class __FlashStringHelper;
class String {
 public:
  String(const char *c = ""); String(const String &s); String(const __FlashStringHelper *f);
  explicit String(char c); explicit String(unsigned char v, unsigned char base = 10);
  explicit String(int v, unsigned char base = 10); explicit String(unsigned int v, unsigned char base = 10);
  explicit String(long v, unsigned char base = 10); explicit String(unsigned long v, unsigned char base = 10);
  explicit String(float v, unsigned char decimals = 2); explicit String(double v, unsigned char decimals = 2);
  String &operator=(const String &rhs); String &operator=(const char *cstr);
  String &operator+=(const String &rhs); String &operator+=(const char *cstr); String &operator+=(char c);
  String &operator+=(int n); String &operator+=(unsigned int n); String &operator+=(long n); String &operator+=(unsigned long n);
  String &operator+=(float n); String &operator+=(double n);
  friend String operator+(const String &l, const String &r); friend String operator+(const String &l, const char *r);
  friend String operator+(const String &l, char r); friend String operator+(const String &l, int r);
  friend String operator+(const String &l, unsigned int r); friend String operator+(const String &l, long r);
  friend String operator+(const String &l, unsigned long r); friend String operator+(const String &l, float r);
  friend String operator+(const String &l, double r);
  bool operator==(const String &rhs) const; bool operator==(const char *cstr) const;
  bool operator!=(const String &rhs) const; bool operator!=(const char *cstr) const;
  bool operator<(const String &rhs) const; bool operator>(const String &rhs) const;
  char operator[](unsigned int index) const; char &operator[](unsigned int index);
  unsigned int length() const; bool equals(const String &s) const; bool equalsIgnoreCase(const String &s) const;
  bool startsWith(const String &p) const; bool endsWith(const String &s) const;
  char charAt(unsigned int i) const; void setCharAt(unsigned int i, char c);
  int indexOf(char ch) const; int indexOf(const String &str) const; int indexOf(char ch, unsigned int from) const;
  int indexOf(const String &str, unsigned int from) const; int lastIndexOf(char ch) const; int lastIndexOf(const String &str) const;
  String substring(unsigned int beginIndex) const; String substring(unsigned int beginIndex, unsigned int endIndex) const;
  void replace(char find, char replace); void replace(const String &find, const String &replace);
  void remove(unsigned int index); void remove(unsigned int index, unsigned int count);
  void toLowerCase(); void toUpperCase(); void trim(); long toInt() const; float toFloat() const; double toDouble() const;
  const char *c_str() const; bool concat(const String &s); bool reserve(unsigned int size); bool isEmpty() const;
  operator bool() const;
};
class Print {
 public:
  size_t print(const String &); size_t print(const char[]); size_t print(char); size_t print(const __FlashStringHelper *);
  size_t print(unsigned char, int = DEC); size_t print(int, int = DEC); size_t print(unsigned int, int = DEC);
  size_t print(long, int = DEC); size_t print(unsigned long, int = DEC); size_t print(long long, int = DEC);
  size_t print(unsigned long long, int = DEC); size_t print(double, int = 2); size_t print(const class Printable &);
  size_t println(const String &); size_t println(const char[]); size_t println(char); size_t println(const __FlashStringHelper *);
  size_t println(unsigned char, int = DEC); size_t println(int, int = DEC); size_t println(unsigned int, int = DEC);
  size_t println(long, int = DEC); size_t println(unsigned long, int = DEC); size_t println(long long, int = DEC);
  size_t println(unsigned long long, int = DEC); size_t println(double, int = 2); size_t println(const class Printable &);
  size_t println(void);
  virtual size_t write(uint8_t) { return 1; } size_t write(const char *str); virtual size_t write(const uint8_t *buffer, size_t size);
  virtual void flush() {}
};
class Printable { public: virtual size_t printTo(Print &p) const = 0; };
class Stream : public Print {
 public:
  virtual int available() { return 0; } virtual int read() { return -1; } virtual int peek() { return -1; }
  void setTimeout(unsigned long timeout); bool find(const char *target);
  long parseInt(); float parseFloat(); size_t readBytes(char *buffer, size_t length);
  size_t readBytesUntil(char terminator, char *buffer, size_t length);
  String readString(); String readStringUntil(char terminator);
};
#define SERIAL_8N1 0x800001c
class HardwareSerial : public Stream {
 public:
  HardwareSerial(); HardwareSerial(int uart_nr); // the second is ESP32's
  void begin(unsigned long baud); void begin(unsigned long baud, uint32_t config); void end();
  void begin(unsigned long baud, uint32_t config, int8_t rxPin, int8_t txPin); // ESP32
  int availableForWrite(); void flush(); operator bool();
};
extern HardwareSerial Serial, Serial1, Serial2, Serial3;
void pinMode(uint8_t pin, uint8_t mode); void digitalWrite(uint8_t pin, uint8_t val); int digitalRead(uint8_t pin);
int analogRead(uint8_t pin); void analogReference(uint8_t mode); void analogWrite(uint8_t pin, int val);
unsigned long millis(void); unsigned long micros(void); void delay(unsigned long ms); void delayMicroseconds(unsigned int us);
unsigned long pulseIn(uint8_t pin, uint8_t state, unsigned long timeout = 1000000L);
void shiftOut(uint8_t dataPin, uint8_t clockPin, uint8_t bitOrder, uint8_t val);
uint8_t shiftIn(uint8_t dataPin, uint8_t clockPin, uint8_t bitOrder);
void attachInterrupt(uint8_t interruptNum, void (*userFunc)(void), int mode); void detachInterrupt(uint8_t interruptNum);
void interrupts(); void noInterrupts();
void tone(uint8_t pin, unsigned int frequency, unsigned long duration = 0); void noTone(uint8_t pin);
long random(long howbig); long random(long howsmall, long howbig); void randomSeed(unsigned long seed);
long map(long value, long fromLow, long fromHigh, long toLow, long toHigh);
bool isDigit(int c); bool isAlpha(int c); bool isAlphaNumeric(int c); bool isSpace(int c); bool isUpperCase(int c);
bool isLowerCase(int c); bool isPunct(int c); void yield(void);
void setup(void); void loop(void);
#define IRAM_ATTR
#define ICACHE_RAM_ATTR
