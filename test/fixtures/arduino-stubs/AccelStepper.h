// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in: AccelStepper (declarations only, matching its public API)
#pragma once
#include <Arduino.h>
class AccelStepper {
 public:
  typedef enum { FUNCTION = 0, DRIVER = 1, FULL2WIRE = 2, FULL3WIRE = 3, FULL4WIRE = 4, HALF3WIRE = 6, HALF4WIRE = 8 } MotorInterfaceType;
  AccelStepper(uint8_t interface = AccelStepper::FULL4WIRE, uint8_t pin1 = 2, uint8_t pin2 = 3, uint8_t pin3 = 4, uint8_t pin4 = 5, bool enable = true);
  void moveTo(long absolute); void move(long relative);
  boolean run(); boolean runSpeed(); void runToPosition();
  void setMaxSpeed(float speed); float maxSpeed(); void setAcceleration(float acceleration);
  void setSpeed(float speed); float speed();
  long distanceToGo(); long targetPosition(); long currentPosition(); void setCurrentPosition(long position);
  void stop(); bool isRunning();
  void disableOutputs(); void enableOutputs();
};
