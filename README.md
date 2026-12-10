# BlocklySwing

**Snap blocks together and get an Arduino sketch.**

BlocklySwing is a Blockly-style visual editor for Arduino, written in plain Java 8 Swing with no external libraries. You build a program from blocks, the Arduino code writes itself next to it, and one click compiles and uploads it to your board.

![Blink](screenshots/01-blink.png)

## Features

- **228 blocks in 27 categories:** control, logic, math, variables, arrays, functions, Arduino I/O, timing, serial, servo, sensors, EEPROM, WiFi and web server, motors, steppers, Bluetooth and BLE, NeoPixel, LCD, OLED, LED matrices, buzzer and the Otto DIY robot.
- **Live code view:** the Arduino code is always up to date. Select a block to highlight its code, or click a code line to find its block. Copy it or save it as `.ino`.
- **Mistakes caught before you compile:** warnings on blocks, "did you mean" hints for misspelled variables, and `#include`s and helper functions added only when a block needs them.
- **Compile, upload and Serial Monitor** through arduino-cli, with a progress bar and clear errors that jump to the block that caused them.
- **Flowchart view** of every sketch, exportable as PNG, SVG or PDF.
- **Over 60 ready-made examples,** small and about one idea each, from Blink to robot cars, BLE remotes, OLED shapes and Otto dances.
- **Boards:** Arduino Uno, Nano, Mega, ESP32, ESP8266 NodeMCU and Otto DIY, and more can be added with a small JSON file.
- **Your own blocks** with the built-in Block Editor, no JSON needed.
- **Tabs, undo/redo, minimap, trash with restore, sticky notes, autosave** and a dark or light theme.
- **English, Sinhala and Tamil** user interface.

## Screenshots

### Code writes itself
The `Button changes the mode` example: an interrupt, a timer and a switch, with the generated sketch on the right.

![Button modes](screenshots/02-button-modes.png)

### Flowchart
The same sketch as a flowchart, live as you edit.

![Flowchart](screenshots/03-flowchart.png)

### NeoPixel rainbow
A WS2812 strip with a moving rainbow. The library include and the strip object are added for you.

![NeoPixel rainbow](screenshots/04-neopixel-rainbow.png)

### Temperature and humidity on an LCD
A DHT11 sensor and an I2C LCD.

![LCD weather station](screenshots/05-lcd-weather-station.png)

### Robot car with a TB6612FNG
Two motors, a robot car block and the generated motor helper class.

![Robot car](screenshots/06-robot-car-tb6612.png)

### Light theme

![Light theme](screenshots/07-light-theme.png)

## Run it

You need Java 8 or newer.

**NetBeans:** File → Open Project → choose the `blockly` folder, then Run. The main class is `blocklyswing.MainWindow`.

**Command line:**

```
javac -encoding UTF-8 -d out $(find src -name '*.java')
(cd src && find . -type f ! -name '*.java' -exec cp --parents {} ../out/ \;)
java -cp out blocklyswing.MainWindow
```

Start it from the project folder so it can find the `blocks`, `boards` and `lang` folders. You can also open a sketch directly: `java -cp out blocklyswing.MainWindow examples/"01 Basics"/blink.bsw`.

## Compile and upload

Compiling and uploading use [arduino-cli](https://github.com/arduino/arduino-cli). Put it in `tools/arduino-cli/` (the Windows `arduino-cli.exe` is expected there), or set its location in **Sketch → Arduino folders…**. BlocklySwing also finds one on your PATH or inside Arduino IDE 2. It uses the same cores and libraries as your Arduino IDE.

Without arduino-cli you can still build blocks and copy the code or save the `.ino`.

## Quick start

1. Pick your board at the top right.
2. Drag blocks into `setup()` and `loop()`, or open **File → Examples** and start from one.
3. Watch the code on the right. Press **Verify** (Ctrl+R) to compile, or **Upload** (Ctrl+U).

The full reference (all blocks, keyboard shortcuts, adding boards, block JSON format, translations, tests) is in [DOCS.md](DOCS.md).

## Licence

Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga. Development sponsored by [digimetz](https://digimetz.com).

Licensed under the Apache License 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE). arduino-cli is a separate program under GPL-3.0.
