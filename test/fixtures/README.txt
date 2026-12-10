Test copy of an Arduino install, used by ArduinoEnvTest.

boards.txt (trimmed to a few boards), platform.txt (name line) and the variant
pins_arduino.h files are copied from the Arduino AVR, ESP8266 and ESP32 cores
(github.com/arduino/ArduinoCore-avr, esp8266/Arduino, espressif/arduino-esp32);
they keep their original license headers. The library .h files are empty
placeholders: only their names matter to the tests.

installs/ holds empty look-alikes of Arduino installations (IDE 2, portable
IDE 1.8, arduino-cli) for ArduinoFinderTest: only folder layout and names matter.
