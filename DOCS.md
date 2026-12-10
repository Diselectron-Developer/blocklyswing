# BlocklySwing — Arduino visual editor (Java 8 Swing)

**Sponsored by [digimetz](https://digimetz.com)** · Developed by Saliya Ruchiranga · Version 10.2.0

A Blockly-style block editor that writes Arduino sketches. Pure Java 8 Swing:
no external libraries, no Nimbus.

**Run:** open in NetBeans and press Run (main class `blocklyswing.MainWindow`), or
`java -jar dist/blockly.jar [blocksDir] [file.bsw]`. The `blocks/`, `boards/`
and `lang/` folders are found next to the working directory or the jar.

```
blocks/     block definitions (JSON, one category per file, numbered for order)
boards/     board definitions (JSON)          ← add boards here
lang/       UI translations (messages_xx.properties)
examples/   button_modes.bsw (interrupt, switch, timer, function), fade_demo.bsw
src/blocklyswing/  the editor     src/blocklyswing/icons/  PNG icons (icons/light for the light theme)
test/blocklyswing/ JUnit 4 tests (NetBeans: Test Project, Alt+F6)
lib/        junit + hamcrest jars, for the tests only
tools/      arduino-cli 1.6.0 for Windows (with its GPL-3.0 licence), used for compile/upload
```

## Blocks

228 blocks in 27 categories:

| Category | Blocks |
|---|---|
| **Control** | `setup`/`loop`; `if` with else-if/else (gear); `while`; `do…while`; `repeat N`; `for`; **for each item in array**; `switch` with cases/default (gear); `break`; `continue` |
| **Logic** | `true`/`false`, `HIGH`/`LOW`, `== != < <= > >=`, `and` `or` `not`, `if … then … else` |
| **Math** | number, constants (`PI`…), `+ - * / %`, `map`, `constrain`, `random`, `min`/`max`, `abs`/`sqrt`/`round`/`sin`/`cos`, `pow` |
| **Text** | text, join, length |
| **Variables** | *Create variable…*, a getter per variable, `set`, `change by`, `++`/`--`, local `int`/`float`/`bool` declarations |
| **Arrays** | declare, declare with values (`int pins[] = {2, 3, 4}`), get, set, length; `int`/`float`/`byte`/`String`/`const char*` |
| **Functions** | define (return type + parameters), call, call-with-value, `return`, plus a getter for **each parameter** |
| **Arduino I/O** | `pinMode`, `digitalWrite`/`digitalRead`, `analogWrite`/`analogRead`, `tone`/`noTone`, `pulseIn`, `attachInterrupt`/`detachInterrupt` |
| **Timing** | `delay`, `delayMicroseconds`, **every N ms** (non-blocking `millis()` timer), `millis`, `micros` |
| **Serial, Servo, Bitwise** | as before |
| **Otto** | init, walk, turn, jump, dances, sing, gestures, distance; **home, bend, shake leg, move the four servos to angles, servos attach / detach, tones and sliding tones, trims (calibration) and saving them**, and the **8×8 LED mouth**: set up, 31 mouth shapes, clear, scrolling text, brightness, single LEDs (OttoDIYLib) |
| **LED Matrix 8x8** | MAX7219 (LedControl): set up, brightness, clear, single LED, a row from a byte, 12 ready pictures (heart, smile, arrows, tick…), your own picture from 8 bytes |
| **LED Matrix 16x8** | HT16K33 16×8 (Otto's eyes, Adafruit LED Backpack): set up, 10 eye looks (open, closed, happy, sad, sleepy, heart, left/right/up/down), blink, scrolling text, single LEDs + show, clear, brightness |
| **OLED** | SSD1306 128×64 / 128×32 (Adafruit SSD1306): set up, clear, show, text size, cursor, print, print line, pixel, line, rectangle and circle (filled or not), invert, scroll |
| **Buzzer** | play a note (C4…C6, rest), beep, 5 traditional tunes, your own tune in RTTTL, 7 sound effects (siren, rise, fall, laser, success, error, alarm). No library needed |
| **LCD (I2C)** | init (address, columns, rows; uses `lcd.begin()`), print, set cursor, clear, backlight on/off |
| **NeoPixel** | init (pin, count), set pixel colour or RGB, fill, colour from hue, brightness, show, clear, pixel count |
| **Sensors** | DHT11/22 init + temperature/humidity, ultrasonic distance (cm), **debounced button pressed**, button held |
| **EEPROM** | read, write, put, get, begin/commit (ESP) |
| **WiFi / Web** | connect, access point, connected?, IP; web server begin, on path → function, send, handle client, request argument. Shown on ESP32 / ESP8266 only |
| **Motors** | DC motor on an **L298N / L293D** (IN1, IN2, EN), **TB6612FNG** (IN1, IN2, PWM, STBY) or **DRV8833** (IN1, IN2, both PWM); forward / backward at a speed, speed −255…255, stop (coast) or brake; **robot car** forward / backward / left / right / stop with two motors |
| **Steppers** | 28BYJ-48 / 4-wire with Arduino's `Stepper` library (speed in RPM, move steps, turn degrees); **A4988 / DRV8825** STEP/DIR drivers without a library (speed, move, turn, power on/off, position) |
| **AccelStepper** | driver (STEP/DIR) or 4-wire (HALF4WIRE / FULL4WIRE); max speed, acceleration, move to / move by, run, run to target, is moving, steps to go, position, set position, slow down and stop, constant speed. Needs the AccelStepper library (offered for install) |
| **Bluetooth** | **HC-05** on any board (SoftwareSerial; on ESP32 its second serial port); has data, read line / character / number, send, send line, connected. The same blocks work with the ESP32 ones below |
| **ESP32 Bluetooth** | **ESP32 classic Bluetooth** (BluetoothSerial, Android) and **ESP32 BLE serial** (Nordic UART: Android and iPhone BLE terminal apps). Shown on ESP32 boards only |

Libraries' `#include`s, global objects (`lcd`, `strip`, `dht`, `server`) and
helper functions are added once, only when a block that needs them is used.
A helper that defines a class or struct (the motor and BLE helpers) goes before
the objects made from it.

## Examples

**File → Examples** lists the `examples/` folder next to the jar: one submenu
per subfolder (`01 Basics`, `12 Motors`… the number only sets the order), one
item per sketch, with its board. 63 examples cover every block, each one small
and about one idea: basics, serial, logic and maths, arrays and functions,
timing and sound, servo, LCD, NeoPixel (rainbow, chase, mood lamp, colour from
your phone over BLE), sensors, EEPROM, WiFi (web LED, access-point sensor page),
motors (knob, DRV8833 run/brake, robot car, WiFi car), steppers (28BYJ-48,
buttons, A4988, AccelStepper), Bluetooth (HC-05 LED and RC car, ESP32 chat,
BLE sensor and RC car), bits, Otto (moves, calibration, LED mouth), LED
matrices, robot eyes, OLED and buzzer. Titles and descriptions are in English,
Sinhala and Tamil; the description shows as a tooltip and above the sketch.

- **Examples are read-only**, like in the Arduino IDE: they open in a tab
  marked *(example)* with a banner. You can change and upload them, but Save
  always makes a copy somewhere else, and saving into the examples folder is
  refused.
- **File → Save as Example…** adds the open sketch to the folder: the
  submenu (folder), file name, and title / description in the three languages
  (Sinhala and Tamil may be empty). Your own examples can be replaced; the
  ones that come with BlocklySwing (`"builtin": true`) can't.
- Example files are signed like everything else: one changed outside
  BlocklySwing isn't listed. To update the examples, change the folder (no
  new jar needed). The menu reads it each time it opens.

## Features

**Structure**
- **Blocks with several slots.** Click the ⚙ gear on `if` / `switch` (or
  right-click) to add or remove `else if`, `else`, cases and `default`.
  Removing a branch moves its blocks out onto the canvas.
- **Value sockets with type checks.** Round blocks plug into sockets.
  String and number sockets don't mix (numbers and booleans do, as in C).
- **Variables.** Create a variable with *Create variable…* or Ctrl+Shift+V.
  Each one gets its own getter block, and every variable field has a dropdown
  with *Create / Rename / Delete*. Created variables are declared as globals
  automatically.
- **Functions.** Define a function, then call it, or attach it to an interrupt.
  Prototypes are generated. Each parameter (`int times, int ms`) gets its own
  getter block under Functions, and appears in variable dropdowns while you're
  inside that function. The same goes for the `for` counter and the
  for-each `item`: no false "unknown variable" warnings.

**Editing**
- Click a white field to edit it in place.
- Pin fields offer the **current board's pin list** (digital/analog/PWM), with
  *Custom…* for anything else.
- Checkbox, dropdown, text and string fields.
- **External inputs:** right-click → *External inputs* puts each value on
  its own row, so long blocks stay narrow.
- **Collapse / expand** blocks, **disable** them (they're greyed out and left
  out of the code), and add **comments**. Comments show as a bubble and are
  also written into the code as `//` lines.
- **Sticky notes** on the canvas (Ctrl+Shift+N): drag, resize, double-click
  to edit.
- **Warnings:** blocks show a ⚠ when something is wrong:
  - a block isn't in `setup()`, `loop()` or a function
  - `break`/`continue` is outside a loop
  - a value is returned from `loop()`
  - a variable or function is missing
  - there's a duplicate `setup()`, `loop()` or function

  The status bar counts warnings; click it or press F8 to jump to the next one.
- **Code ↔ blocks:** selecting a block highlights its code. Clicking a code
  line selects its block.

**Workspace**
- A ghost preview shows where a dragged block will land. Blocks dropped just
  off a connection are bumped away, so they don't look connected.
- **Trash** (bottom-right): drop blocks on it or on the left panel to delete
  them. Click it to see deleted stacks and restore one. It keeps the last 32.
  A restored stack goes to a free place in view (never on top of other
  blocks), with a dashed yellow outline and a *Restored* tag until you click
  or drag it.
- Zoom buttons on the canvas, scroll bars, auto-scroll while dragging near
  an edge, Space+drag to pan, Shift+wheel to scroll sideways.
- Copy, cut and paste blocks (pasted at the mouse), including between windows.
- Grid show/size/style and snap-to-grid; undo/redo (100 steps).
- **Minimap** (bottom-left, Ctrl+M): click or drag it to move around.
- **Tabs:** several sketches open at once. Ctrl+N new tab, Ctrl+W close,
  Ctrl+Tab / Ctrl+PageDown and Ctrl+PageUp to switch, middle-click a tab
  to close it. A • marks unsaved tabs. Opening a file that's already open
  just switches to it. When there are more tabs than fit, the strip keeps
  the active tab in view and a **»** button at the right lists them all;
  the mouse wheel over the strip switches tabs.
  **Right-click a tab** for close tab, close other tabs, close tabs to the
  right / left, close all tabs, and copy file path. Closing the last tab
  leaves one empty *Untitled 1* (numbers are reused, not counted up).
- **File → Open recent** (last 10), and **drag .bsw files** onto the window
  to open them.
- **Autosave & recovery:** unsaved tabs are written to
  `data/autosave` every minute. If BlocklySwing crashes, it offers
  to bring them back at the next start.
- **Light theme:** View → Theme → Light (restart to apply).
- **Export blocks as picture / PDF** (Ctrl+Shift+E, or right-click): all
  blocks or just the selection; PNG with transparent, dark or white
  background at 1–3×, or a **vector PDF** (fitted to A4, or actual size).
  The PDF stays sharp at any zoom and its text can be selected and searched.
- Your settings are remembered between runs.

## Variables

- **Variable fields** (set, change, get…) open a list of what can be used
  there, with types: the variables (`test   (int)`), then the function's
  parameters and loop counters (`times   (int, parameter / loop)`). **Type a
  name…** lets you type instead; **Rename** reaches every block and every
  expression that uses the name.
- **Expression fields** (`x > 0`, `count + 1`…):
  - a **▾** on the right opens the variables usable there; picking one
    replaces the undeclared name (`x > 0` → `myVar > 0`), or the whole value
    when it's a single name or number. *Edit text…* opens the editor.
  - clicking the text opens the editor with the undeclared name already
    selected and the variable list showing; ↑/↓ and Enter put one in.
    Typing filters the list (Tab also takes one, Esc closes it, Ctrl+Space
    shows them all).
- **New blocks use your variables**: an `if`, compare or maths block from the
  toolbox starts with the sketch's variables instead of `x` / `y`
  (`myVar > 0`). Maths and logic take number-like variables; text and Serial
  blocks any.
- **Names nobody declared** get the ⚠ badge: *'x' isn't declared*. Click the
  badge or right-click the block for fixes: **Use 'myVar' instead of 'x'**
  for each variable usable there (the most similar first, e.g. 'test' for
  'tset'), or **Declare 'x' (int)**, which adds `int x = 0` at the top.
- **They stop Verify / Upload**: the Output panel lists them as clickable
  errors (F8 and Copy errors work) and selects the first block; nothing is
  compiled until they are fixed. Library objects the blocks create (a
  NeoPixel `strip`, a `Servo`, the web `server`), Arduino names, ALL_CAPS
  constants, function calls and `.member`s are never flagged; a plugged-in
  block replaces the typed text, so that text isn't checked.
- **Blocks that need another block** are flagged the same way and also stop
  Verify / Upload: LCD, NeoPixel, DHT and web-server blocks need the block
  that creates `lcd` / `strip` / `dht` / `server` (the fix **Add 'LCD I2C' to
  setup()** puts it first in setup), and a function's value can't be used
  when that function returns nothing (`void`).
- **Variables palette**: each variable gets ready-made `test`, `set test to`
  and `change test by` blocks; searching the toolbox for a variable's name
  finds them.

## Flowchart

The right-hand panel switches between **Code** and **Flowchart** (F7).
The flowchart is drawn live from your blocks, one chart each for `setup()`,
`loop()` and every function.

**Shapes**

| Shape | Used for |
|---|---|
| oval | start / end |
| rectangle | an action (`digitalWrite`, `set x`…) |
| diamond | a decision |
| parallelogram | Serial input/output |
| box with side bars | a function call |
| red pill | `break` / `continue` / `return` |

**How each block becomes a chart**

| Block | Chart |
|---|---|
| `if` / `else if` / `else` | "yes" goes down, "no" goes right (each else-if becomes the next decision) |
| `while` | test at the top, loop back on the left, exit on the right |
| `for`, `repeat` | the same, plus the counter's start and step boxes |
| `do…while` | test at the bottom |
| `switch` | one column per case |
| every N ms | a "500 ms passed?" decision |
| `loop()` | repeats forever |

- `break` / `continue` / `return` are drawn with a **dashed arrow** to where
  they jump (after the loop, back to its test, or the function's end).
- Block comments appear as **notes** beside their shape.
- **Click a shape** to select its block. The selected block is outlined in
  the chart too.
- **Wheel** zooms toward the mouse; Shift+wheel / Ctrl+wheel scroll; drag,
  middle-drag or Space+drag pans; the +/−/fit buttons and Ctrl+= / - / 0 / 1
  work like on the block canvas. **Fit** picks side-by-side or stacked
  charts, whichever shows them bigger.
- **Pop out** opens the flowchart in its own window, which stays live (good
  on a second monitor).
- **Export** saves PNG (2× resolution), SVG or **PDF** (vectors; A4 with
  the best orientation, or actual size), in a light print style or the dark
  style.

## Keyboard

Press **F1** in the app for the full list.

| Keys | Action |
|---|---|
| Ctrl+N / O / S / Shift+S | new tab / open / save / save as |
| Ctrl+W · Ctrl+Tab / PageDown · Ctrl+PageUp | close tab · next · previous tab |
| Ctrl+M | minimap |
| Ctrl+Shift+E | export blocks as picture / PDF |
| Ctrl+E · Ctrl+Shift+C | export `.ino` · copy code |
| Ctrl+R · Ctrl+U · Ctrl+Shift+M | verify / compile · upload · serial monitor |
| Ctrl+Z · Ctrl+Y or Ctrl+Shift+Z | undo · redo |
| Ctrl+C / X / V · Ctrl+D · Del | copy / cut / paste · duplicate · delete |
| Ctrl+A · Esc | select all · deselect (or cancel a drag) |
| Ctrl+/ | disable / enable block |
| Enter or F2 | edit selected block |
| Arrows · Shift+arrows | move 1 px · one grid step |
| Tab / Shift+Tab | next / previous block |
| Alt+Up / Down / Left / Right | previous · next · out of · into a block |
| Ctrl+F, then Enter | find a block; Enter adds it after the selection |
| Ctrl+Shift+V · Ctrl+Alt+M · Ctrl+Shift+N | new variable · comment · note |
| Ctrl+Shift+L | clean up |
| Ctrl+= / - / 0 / 1 | zoom in / out / 100% / fit |
| Ctrl+G · Ctrl+Shift+G | grid · snap |
| F7 | switch Code / Flowchart |
| F8 | next warning |

**Building from the keyboard:** select a block, press Ctrl+F, type a name,
and press Enter. The new block goes after the selected one, into its slot,
or into its first empty socket.

## Boards from your Arduino install

Install **Arduino IDE** (1.8 or 2.x) or **arduino-cli**, plus the board cores
you use (Boards Manager: ESP32, ESP8266, …). BlocklySwing then lists every
board those cores provide, next to its own. Nothing else is needed: it reads
Arduino's folders directly, the same ones all three tools use.

- **Board button** (top right): opens the picker. Search by name or fqbn
  ("nano", "s3", "d1 mini"), click the star (or press `*`) to keep a board in
  **Favourites**. Our own boards come first, then one group per core.
- **Options** (next to it, for boards with menus): CPU frequency, flash size,
  partition scheme… exactly as in the Arduino IDE's Tools menu, read from the
  core's `boards.txt`. The choice is saved in the sketch, is undoable, and goes
  into the board id, e.g. `esp8266:esp8266:nodemcuv2:xtal=160` (only options
  that differ from Arduino's defaults). The generated code starts with a
  `// Board:` line holding it, ready for compile/upload later.
- **Pins** of an installed board come from its core's
  `variants/<name>/pins_arduino.h`: digital pins, analog `A0…`, and which pins
  have PWM (`digitalPinHasPWM`). BlocklySwing reads `#define`, `#if`,
  `#include` and macros like a compiler would. ESP8266 boards show their
  `D0…D8` names and leave out the flash pins.
- **Settings** for a board we have no file for (servo header, WiFi headers,
  hidden categories) are borrowed from one of ours with the same chip family,
  e.g. any ESP32 board uses the ESP32 Dev Module's.
- **Libraries:** a block whose library isn't installed gets a warning, e.g.
  *The "Adafruit NeoPixel" library isn't installed*. BlocklySwing looks in the
  sketchbook's `libraries/`, Arduino's built-in libraries and the board's core.
  With no Arduino found, nothing is flagged.
- **Arduino label** (right end of the menu bar): the Arduino installation in
  use, e.g. *Arduino: Arduino IDE 1.8.19 (portable) · arduino-cli 1.6.0
  (bundled)*: where the board cores come from, and which arduino-cli runs.
  Hover for its folders, board and core counts, and the current board's core;
  click to change the Arduino folders. Yellow means something is missing.
- **Find installations…** (in Arduino folders): searches for Arduino IDE 2,
  IDE 1.x (installed, or portable with everything in its `portable` folder)
  and arduino-cli (PATH, winget, Scoop, Chocolatey). It looks in Program
  Files, your programs folder, Windows' list of installed programs, the root
  of every drive (e.g. `D:\arduino-1.8.19`), Downloads, Desktop and Documents,
  and lists what it finds with versions; pick one to fill in the folders.
  When nothing is set and the usual folders are empty, BlocklySwing uses the
  best installation it finds by itself.
- **Arduino folders…** (in the picker): found automatically. On Windows that
  is `%LOCALAPPDATA%\Arduino15` and `Documents\Arduino`, also the settings
  IDE 2 / arduino-cli wrote, and the IDE 1.x folder in Program Files. Set them
  here if yours are elsewhere; this also re-reads them after you install a
  core or library.
- A sketch made for a board that isn't installed on another PC opens with
  the current board and a note in the status bar.

## Compile, upload, Serial Monitor

Everything goes through **arduino-cli**: no serial library is needed.
**arduino-cli 1.6.0 for Windows** goes in `tools/arduino-cli/` (unmodified
official release, GPL-3.0; see the `README.txt` and `LICENSE.txt` there; the
.exe itself isn't in the project zip: download it from the release page given
in that README). Which
one is used: the one set in **Sketch → Arduino folders…**, else the bundled
copy, else one on the PATH or inside Arduino IDE 2. It always works on the same
Arduino folders as your IDE, so its cores and libraries are shared. When you
hand out `dist/blockly.jar`, put the `tools` folder next to `dist` (or next to
the jar).

- **Verify** (Ctrl+R, green check in the toolbar) compiles for the chosen
  board with its options. The sketch is written to
  `data/build/sketches/<tab name>/`, the build to `data/build/out/`.
  Sizes ("924 bytes (2%) flash · 9 bytes (0%) RAM") appear in the status bar.
- **Compile errors** show in the Output panel. The first error's block is
  selected; click any underlined error line to jump to its block.
- **Upload** (Ctrl+U, arrow) compiles, then uploads to the **port** chosen in
  the toolbar. The port list comes from `arduino-cli board list` (refreshed
  when you open it or come back to the window, with the ⟳ button next to it,
  F5, or Sketch → Port → Refresh ports; the status line says how many were
  found) and names recognised boards, e.g. `COM5 (Arduino Uno)`. The last
  used port is remembered.
- **Serial Monitor** (Ctrl+Shift+M, magnifier) uses `arduino-cli monitor`:
  baud rate (taken from the sketch's `Serial.begin()` when it opens), line
  ending, autoscroll, timestamps, clear, and a send box. Uploading to the
  port the monitor has open closes it first and reconnects afterwards.
- **Boards without auto-reset** (e.g. ESP-01 programmers where you hold FLASH
  while plugging in): tick *Sketch → Ask me to put the board in upload mode
  first* to get a prompt before each upload.
- **Libraries:** a block names the libraries it needs (`"libraries":
  ["AccelStepper"]`, the Block Editor's *Libraries* field). When one isn't
  installed, the block shows a warning, **Verify / Upload offer to install it**
  with `arduino-cli lib install` and then carry on, and so does the Block
  Editor's Test. *Sketch → Install missing libraries…* does the same any time.
- **Locked while busy:** while compiling, uploading or installing, the port,
  board, board options, Serial Monitor, Verify / Upload, build settings,
  Arduino folders and library install are disabled (and refused from their
  shortcuts), so nothing changes under the running task. Compile errors are
  shown in the tab that was compiled, even if you switched tabs. Closing the
  window asks first.
- If a board's core isn't installed, the Output panel says how to install it.
- **Progress bar** (top of the Output panel) while compiling and uploading,
  with the step: *Finding libraries → Compiling sketch → Compiling core →
  Linking*, then *Upload: Connecting → Writing → Verifying*. It turns green
  when done, red when it fails. Compiling always runs with `-v` to get the
  steps; upload reads avrdude's `####` bar (`-v` is added for AVR boards only,
  since avrdude draws no bar without it), esptool's `(45 %)` and bossac's bar.
- **Sketch → Build settings…**: verbose output while compiling and/or
  uploading, compiler warnings (None / Default / More / All), verify the code
  after uploading (on by default), and *Delete compiled files* (the next build
  starts from scratch). Verbose upload on ESP8266 adds `--trace`, which prints
  every byte sent.
- **Show all** (Output panel): lines hidden by those settings are kept, so
  this shows them at once, without building again. After a failed build the
  panel says how many lines are hidden.
- **Output log tools** (bottom bar, right-click menu, keys while the log has
  focus):
  - **▲ / ▼ with "2 errors · 1 warning"** (F8 / Shift+F8): go to the next
    or previous compiler error or warning, frame it and select its block.
  - **Copy errors**: only the errors and warnings, with the "In function"
    line, the code lines gcc prints under them and the notes: ready for a
    forum or chat. **Copy all** copies what is shown; Ctrl+C the selection.
  - **Find** (Ctrl+F): marks every match, Enter / F3 next, Shift+Enter /
    Shift+F3 previous, Match case, Esc closes. Keeps up while a build runs.
  - **Save…**: the log to a `.txt` file (optionally with the hidden verbose
    lines).
  - **Wrap** long lines on/off, **Autoscroll** on/off (off: stay where you
    are while a build runs; a selection is never lost to new lines).
  - **A− / A+** (Ctrl+− / Ctrl+=, Ctrl+mouse wheel, Ctrl+0 normal): text size
    of the Output log and the Serial Monitor. Wrap, Autoscroll and the size
    are remembered.
  - **Ctrl+L** clears; Ctrl+A selects all.
- **Serial Monitor** has the same Find, Copy all, Save…, Clear, right-click
  menu (with Wrap) and text size.
- **Nothing blocks the window**: arduino-cli runs on its own threads, output
  is added in batches (tens of thousands of lines stay smooth; the newest
  50 000 are kept), and Stop, closing the Serial Monitor before an upload,
  reading the Arduino folders and searching for installations all run in the
  background.

Note for IDE 1.8 only: its bundled AVR core sits in the IDE folder, which
arduino-cli doesn't read. Run `arduino-cli core install arduino:avr` once (or
use IDE 2).

## Adding boards

Our own boards still come from `boards/*.json`. Drop a file in and restart:

```json
{ "name": "ESP32 Dev Module", "fqbn": "esp32:esp32:esp32",
  "servoHeader": "ESP32Servo.h",
  "includes": [], "defines": ["#ifndef LED_BUILTIN", "#define LED_BUILTIN 2", "#endif"],
  "pins": { "digital": ["2","4","5"], "analog": ["34","35"], "pwm": ["2","4"] },
  "categories": null }
```

- A file whose `fqbn` matches an installed board replaces it in the list, and
  keeps that board's option menus. Hand-picked pin lists (for example leaving
  out pins that are risky to use) are the main reason to write one.
- Options in the `fqbn` (`arduino:avr:nano:cpu=atmega328`) become that
  board's starting choices.
- `categories` (optional) lists the toolbox categories to show for that board,
  e.g. `["Control", "Logic", "Arduino I/O"]`.
- Included boards: Uno, Nano, Mega 2560, ESP32 Dev, ESP8266 NodeMCU,
  Otto DIY.

## Block Editor — your own blocks

**Edit → Block Editor…** (Ctrl+Shift+B) opens a window to make and change
blocks without touching any JSON.

- **Left:** every block, by category. Built-in blocks (🔒) are read-only:
  pick one and **Duplicate** it to make your own version. Yours are marked ★.
  New, Duplicate, Delete, Import…, Export…, Categories….
- **Middle:** the block's id, label, category, shape (statement, value,
  hat, terminal), what a value block gives, colour, tooltip, the
  loop/function/global options, its **fields** (all 12 field types, with
  default, label, dropdown options, socket type and pin kind), the **code**,
  `#include`s, globals and helper functions, the **rows** with slots (blocks
  that hold other blocks, like `do … while`), and **growing**: like if
  (else if / else), like switch (case / default), or your own branches.
- **Right:** a live preview of the block, the code it makes in a small
  sketch for the board you pick, and a list of problems (missing code, a
  `{name}` that isn't a field, a field that isn't used, a slot that isn't in
  the code, a value block ending in `;`…). **Test** checks that the sketch is
  complete and saves/opens unchanged, and with arduino-cli set up it also
  compiles it for that board.
- **Save** (Ctrl+S) puts the block in your library. Open sketches update at
  once, and the block appears in the palette. A block used in an open sketch
  can't be deleted, and its id can't be changed.

**Categories.** Your blocks go into your own categories, shown in the palette
after the built-in ones, each with its own colour. It starts with
"My blocks"; **Categories…** adds, renames, recolours and deletes them
(the blocks in a deleted category move to another one).

**Your own branches.** "Grow → own branches" sets the line each branch adds
(`#` is the branch number, e.g. `is {v#}`), the slot under it (`do` →
`do1`, `do2`…), the code each branch adds (put at `{branches}` in the block's
code), the gear menu's name for it, how many it starts with, and an optional
last branch (like else, put at `{last}`).

**Where your blocks live.** Your library is `data/blocks/library.json`.
A sketch that uses your blocks carries a copy of them, so it opens on another
computer too. Opening it there asks whether to add them to that library or
use them only for now. If the sketch's version of a block differs from yours,
you choose which one to use.

**Sharing.** Export… writes your blocks (all of them, or the one shown) to a
file; Import… adds them from such a file. An id that's already taken is
renamed (`_2`).

**Growing branches in JSON:** `"mutator": "branches"` with
```json
"branches": { "label": "is {v#}", "statement": "do", "code": "  if ({value} == {v#}) {\n{do#}  }\n",
              "add": "choice", "start": 1, "params": [{"name": "v", "type": "number", "default": "1"}],
              "last": {"label": "otherwise", "statement": "other", "code": "{other}", "on": false} }
```
and `{branches}{last}` in the block's code. The sketch saves
`"mutation": {"branches": n, "last": true|false}`.

## Block JSON reference

```json
{ "type": "do_while", "label": "do", "shape": "statement", "loop": true,
  "rows": [ {"label": "do", "statement": "children"}, {"label": "while {condition}"} ],
  "params": [ {"name": "condition", "type": "expression", "default": "false", "check": "Boolean"} ],
  "code": "do {\n{children}} while ({condition});" }
```

**Libraries:** `"includes"`, `"globals"` and `"helpers"` (lists of
strings) are emitted once per sketch when the block is used. `{param}` works
in globals. `"@wifi"` in `includes`, or `{@webserverClass}` in code, reads
the board's `headers` map, so one block works on ESP32 and ESP8266.

**`shape`**
- `hat` — no connections above or below: `setup`, `loop`, functions
- `statement`
- `terminal` — nothing can attach below
- `expression` — round; set its type with `"output": "Number" | "Boolean" | "String"`

**Block flags**
- `"loop": true` — `break`/`continue` are allowed inside
- `"function": true` — a function definition
- `"global": true` — allowed at top level as a global declaration
- `"libraries": ["AccelStepper"]` — Library Manager names, offered for install when a header is missing
- `"mutator": "if" | "switch" | "branches"` — adds the gear for extra branches (see Block Editor)
- `"tooltip"` — hover text

**Statement slots:** use `{children}` in `code`, or list `rows` for several
slots. `{__id}` gives each block a unique number for generated names.

**Param types**

| Type | Meaning |
|---|---|
| `expression` | value socket; `"check"` limits which blocks fit |
| `number` | number field |
| `pin` | pin field; `"pins": "digital" \| "analog" \| "pwm"` |
| `text` | identifier |
| `string` | text; quotes are added for you |
| `constant` | any value, e.g. a `case` label |
| `free` | can be left empty (function parameters) |
| `dropdown` | pick from `"options"`; `"1 (forward)"` stores `1` |
| `checkbox` | true/false tick box |
| `variable` | dropdown of variables |
| `function` | dropdown of functions |

## Where BlocklySwing keeps its files

Everything BlocklySwing writes is in a **`data` folder next to the jar**
(the project folder when run from NetBeans), so the app is portable: copy the
folder and it works the same elsewhere.

```
data/settings.properties   settings: language, theme, recent files, favourites…
data/build/sketches, out   what Verify / Upload compile
data/build/cache           arduino-cli's compiled cores (was %TEMP%)
data/autosave              crash recovery
data/logs                  default folder for Save log…
data/blocks/library.json   your own blocks and categories (Block Editor)
```

Nothing goes into the Windows registry or the user folder any more. On first
start the old settings (from the registry) and any crash autosaves are copied
over once. If the app's folder can't be written (e.g. under Program Files),
the user folder's `.blocklyswing` is used and the status bar says so. Your
Arduino folders (cores, libraries) stay where the Arduino IDE keeps them. The
tests use `build/test-data` instead (`test-sys-prop.blocklyswing.data` in
`nbproject/project.properties`).

## Tests

`test/blocklyswing/` has JUnit 4 tests (JUnit and Hamcrest are bundled in
`lib/`, used by the tests only): code generation (if/else, switch, do-while,
comments, disabled blocks, warnings, code ranges, brackets), hardware blocks
on Uno / ESP32 / ESP8266, scoped variables, save/load round trips of the
examples, flowchart/block PNG, SVG and vector PDF export, Sinhala/Tamil
text in exports, and reading an Arduino install (`ArduinoEnvTest`, using
trimmed copies of the real AVR, ESP8266 and ESP32 cores in `test/fixtures/`),
names and variables (`NameCheckTest`), signatures, the data folder, the log
tools and arduino-cli output parsing. In NetBeans (8.2 or newer) use **Test
Project** (Alt+F6); nothing needs to be installed.

**`AllBlocksTest`** puts every block on every board into a small sketch (with
the variables, array, function and init block it needs) and checks that the
code has nothing left unfilled, no warnings, saves and opens unchanged, and
is signed correctly. Where **g++** is installed (e.g. MinGW / MSYS2 on
Windows) it also compiles every sketch against the stand-in Arduino and
library headers in `test/fixtures/arduino-stubs/` (real names and argument
types; declarations only); without g++ that part is skipped. This is what
found that the Otto dance / gesture / distance blocks called methods the Otto
library doesn't have.

**`CustomBlocksTest`**: every built-in block written out by the editor and
read back unchanged, every shipped block and board file signed, growing
branches (add, remove, last branch, code, save and open), the editor's
checks catching mistakes, the library signed and a tampered one set aside,
sketches carrying their custom blocks, import renaming clashes, and a custom
block in the flowchart, PDF and copy/paste. `AllBlocksTest` also runs a
custom growing block on every board.

**`ExamplesTest`**: every example is signed, built in, and has a title and
description in all three languages; each opens without a single warning,
uses only blocks its board offers, and compiles for its board; together they
use every block (adding a block without an example fails this test); and a
saved example reads back while one edited outside the app is left out.
The g++ check defines the board's `ARDUINO_ARCH_…`, so both sides of
`#if ARDUINO_ARCH_ESP32` (HC-05) are compiled. The stand-ins for the new
libraries (SoftwareSerial, BluetoothSerial, ESP32 BLE) follow the real
arduino-esp32 2.x / 3.x headers; Stepper and AccelStepper are the real
headers. 88 tests in all.

## Translating the UI

`lang/` holds `messages_en.properties` (the reference, 311 texts),
`messages_si.properties` (Sinhala) and `messages_ta.properties` (Tamil).
**The Sinhala and Tamil files are drafts awaiting a native speaker's review.**
`lang/glossary.csv` lists the key terms used throughout.

- Pick a language in **View → Language**, then restart.
- In Sinhala or Tamil the whole UI switches to a font that has the script
  (Nirmala UI on Windows 8+, else Iskoola Pota / Latha), one point larger.
- Translated: menus, toolbar, dialogs, tooltips, status bar, block warnings,
  F1 help, category names and flowchart labels. Block labels (`digitalWrite`,
  `repeat … times`) stay in English: they mirror the Arduino code.
- Code words stay in English everywhere: `setup()`, `loop()`, `break`,
  `case`, `else`, `default`, `void`, and keyboard shortcuts.
- To add a language, copy `messages_en.properties` to `messages_xx.properties`,
  translate the values (UTF-8) and keep `{0}`, `{1}` placeholders.

## Workspace file (.bsw)

Version 2 JSON stores the board (name, `fqbn` and `boardOptions`), variables,
notes, and stacks with slots, inputs, mutations, collapsed/disabled flags and
comments. Version-1 files still open.


**Signed files.** Each .bsw BlocklySwing saves (and each autosave) carries a
`"sig"` line: an HMAC-SHA256 of the rest of the file, made with a key inside
the app. The file stays readable JSON, but any change made outside
BlocklySwing (even one character) breaks the signature, and such a file is not
opened. A file without a signature isn't opened either, so removing the line
doesn't help. Line endings and a BOM don't count, so moving files between
Windows and Linux is fine. This stops edits with a text editor or a
checksum tool; someone who takes the program apart could still find the key.

**Block, board and library files are signed too.** Every `blocks/*.json`,
`boards/*.json`, your `data/blocks/library.json` and exported block files
carry the same kind of `"sig"` line. A file changed outside BlocklySwing is
not loaded: a block or board file is skipped with a warning; a changed
library is set aside as `library.json.rejected` and you start with an empty
one; an import is refused. Make and change blocks in the Block Editor, and
the app signs them for you.

**Save names.** Save on a new sketch suggests `sketch_20261122_2215.bsw`
(date and time); Save As suggests the current name with a new time stamp, so
the original isn't overwritten by accident. Exports use the same name.
Replacing an existing file always asks first, and saving over a file that is
open in another tab is refused.
## Not yet

- Sinhala / Tamil: drafts in place, waiting for a native speaker's review

## Sinhala, Tamil and other scripts

You can type Sinhala or Tamil in strings, comments and notes. If the normal
UI font can't show the text, a font that can is picked automatically
(Nirmala UI on Windows 8+, else Iskoola Pota / Latha). In PDFs, plain Latin text
is real Helvetica text; anything else is drawn as exact vector outlines.

In the sketch itself, Sinhala/Tamil strings are sent as UTF-8. That shows fine
in a web page or the Arduino IDE 2 Serial Monitor, but not on a character LCD.

## Promo video

`test/blocklyswing/PromoPlay.java` plays a promo of BlocklySwing by itself,
full screen, ready to screen-record: the app is really used (a fake pointer
drags blocks, opens menus, types in the Block Editor), with big captions over
it, from a hook to an end card with the link and "Sponsored by digimetz".

- **Run it:** in NetBeans right-click `PromoPlay.java` → *Run File*. A start
  window asks for **Full** (about 2 minutes, YouTube / Facebook), **Short**
  (about 50 seconds, Reels / Shorts / status) or your own mix of scenes, the
  theme, the pointer pace and a few seconds of black screen so you can start
  your recorder. The choices are remembered. From a command line:
  `PromoPlay [short|full] [dark|light] [wait seconds]`. **Esc** stops it.
- **Scenes:** the opening question; Blink built block by block with the code
  appearing; a typo caught and fixed; compile and upload with the progress
  bar; File → Examples; quick cuts of motors, steppers, Bluetooth, displays,
  robot eyes and Otto; a new block made in the Block Editor; the flowchart;
  the app in Sinhala and Tamil; the end card.
- **The words** are in `test/blocklyswing/promo.txt` (English, Sinhala and
  Tamil lines): change them there, including the GitHub link on the end card.
- **Nothing of yours is touched:** it runs with a temporary data folder, and
  compiling / uploading is only shown (no board or arduino-cli needed). The
  Sinhala and Tamil scenes start a second copy of the app in that language
  for a few seconds, exactly as a user would see it.
- The app has a few small `demo…` methods for this (in MainWindow,
  BlockCanvas, ToolboxPanel and BlockEditor); they do nothing on their own.

## Licence

Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
Development sponsored by **digimetz** (https://digimetz.com).

Licensed under the Apache License, Version 2.0. You may use, change and share
it, also in your own products. Anything you distribute that is based on it must
include the LICENSE, keep the NOTICE text including the line "Sponsored by
digimetz" (in a NOTICE file, the documentation, or the About / credits screen),
keep the header at the top of each source file, and say in the files you
changed that you changed them.

"digimetz" is a trade name of its owner. The licence gives no right to use it
beyond saying where the work comes from; modified versions must not suggest
that digimetz made or endorses them.

Sketches you make with BlocklySwing are yours: the generated Arduino code
carries no licence or credit from this project.

**arduino-cli** is a separate program that BlocklySwing runs; it is not part of
this source code. It is licensed under the GNU GPL v3 (see
`tools/arduino-cli/LICENSE.txt`); its source is at
https://github.com/arduino/arduino-cli. Libraries installed through it keep
their own licences.

**Releases** are tagged with semantic versions: `v10.2.0` (a fix would be
`v10.2.1`, new features `v10.3.0`, breaking changes `v11.0.0`, a pre-release
`v10.3.0-beta.1`). The version in Help → About (`AppInfo.VERSION`) matches the
tag.
