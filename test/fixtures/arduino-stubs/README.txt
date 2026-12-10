Stand-in headers for AllBlocksTest: declarations of the Arduino core and of the
libraries the blocks use (NeoPixel, LCD I2C, DHT, EEPROM, Wire, Servo, ESP
WiFi / web server, Otto), with the real names and argument types. The test
compiles every block's generated code against them with g++ -fsyntax-only, so
a wrong method name, a missing semicolon or a stray brace is caught. They are
not the real libraries and are never used to build a sketch. Skipped when g++
isn't installed.
