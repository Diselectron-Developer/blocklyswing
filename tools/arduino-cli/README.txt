arduino-cli 1.6.0 for Windows (64-bit), bundled with BlocklySwing
================================================================

BlocklySwing runs this program to compile, upload, list serial ports, run the
Serial Monitor and install libraries. It is a separate program: BlocklySwing
only starts it; nothing is linked into BlocklySwing itself.

  Program   arduino-cli.exe, unmodified, from the official release
            https://github.com/arduino/arduino-cli/releases/tag/v1.6.0
            file arduino-cli_1.6.0_Windows_64bit.zip
            SHA-256 of that zip (matches the release's 1.6.0-checksums.txt):
            2769b9b282ce597db9679d8ec14d726d57004ca4205ef4d7a795bf36b6cdc9d8
  Made by   Arduino SA - https://arduino.github.io/arduino-cli/
  License   GNU General Public License v3.0 - see LICENSE.txt (from the release)
  Source    https://github.com/arduino/arduino-cli/tree/v1.6.0

Which arduino-cli BlocklySwing uses:
  1. the one set in Sketch > Arduino folders… (if any)
  2. this bundled copy (tools/arduino-cli next to the project or the jar)
  3. one on the PATH, or the copy inside Arduino IDE 2

It uses the same Arduino folders as your Arduino IDE (BlocklySwing passes them
on), so board cores and libraries installed there work here too.

Other systems (Linux, macOS): download the matching archive from the release
page above and put arduino-cli in this folder.
