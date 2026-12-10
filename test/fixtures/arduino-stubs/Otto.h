// BlocklySwing - Blockly-style visual block editor for Arduino.
// Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
// Sponsored by digimetz (https://digimetz.com).
// Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
// Stand-in for the OttoDIY library (method names and constants as in OttoDIYLib), for syntax checks only.
#pragma once
#include <Arduino.h>
#define FORWARD 1
#define BACKWARD -1
#define LEFT 1
#define RIGHT -1
#define SMALL 5
#define MEDIUM 15
#define BIG 30
#define S_connection 0
#define S_disconnection 1
#define S_buttonPushed 2
#define S_mode1 3
#define S_mode2 4
#define S_mode3 5
#define S_surprise 6
#define S_OhOoh 7
#define S_OhOoh2 8
#define S_cuddly 9
#define S_sleeping 10
#define S_happy 11
#define S_superHappy 12
#define S_happy_short 13
#define S_sad 14
#define S_confused 15
#define S_fart1 16
#define S_fart2 17
#define S_fart3 18
#define OttoHappy 0
#define OttoSuperHappy 1
#define OttoSad 2
#define OttoSleeping 3
#define OttoFart 4
#define OttoConfused 5
#define OttoLove 6
#define OttoAngry 7
#define OttoFretful 8
#define OttoMagic 9
#define OttoWave 10
#define OttoVictory 11
#define OttoFail 12
#define zero 0
#define one 1
#define two 2
#define three 3
#define four 4
#define five 5
#define six 6
#define seven 7
#define eight 8
#define nine 9
#define smile 10
#define happyOpen 11
#define happyClosed 12
#define heart 13
#define bigSurprise 14
#define smallSurprise 15
#define tongueOut 16
#define vamp1 17
#define vamp2 18
#define lineMouth 19
#define confused 20
#define diagonal 21
#define sad 22
#define sadOpen 23
#define sadClosed 24
#define okMouth 25
#define xMouth 26
#define interrogation 27
#define thunder 28
#define culito 29
#define angry 30
class Otto {
 public:
  void init(int YL, int YR, int RL, int RR, bool load_calibration, int Buzzer);
  void attachServos(); void detachServos(); void home(); bool getRestState(); void setRestState(bool state);
  void jump(float steps = 1, int T = 2000); void walk(float steps = 4, int T = 1000, int dir = FORWARD);
  void turn(float steps = 4, int T = 2000, int dir = LEFT); void bend(int steps = 1, int T = 1400, int dir = LEFT);
  void shakeLeg(int steps = 1, int T = 2000, int dir = RIGHT); void updown(float steps = 1, int T = 1000, int h = 20);
  void swing(float steps = 1, int T = 1000, int h = 20); void tiptoeSwing(float steps = 1, int T = 900, int h = 20);
  void jitter(float steps = 1, int T = 500, int h = 20); void ascendingTurn(float steps = 1, int T = 900, int h = 20);
  void moonwalker(float steps = 1, int T = 900, int h = 20, int dir = LEFT);
  void crusaito(float steps = 1, int T = 900, int h = 20, int dir = FORWARD);
  void flapping(float steps = 1, int T = 1000, int h = 20, int dir = FORWARD);
  void _tone(float noteFrequency, long noteDuration, int silentDuration); void sing(int songName); void playGesture(int gesture);
  void setTrims(int YL, int YR, int RL, int RR); void saveTrimsOnEEPROM();
  void _moveServos(int time, int servo_target[]); void _moveSingle(int position, int servo_number);
  void putMouth(unsigned long int mouth, bool predefined = true); void putAnimationMouth(unsigned long int anim, int index); void clearMouth();
  void bendTones(float initFrequency, float finalFrequency, float prop, long noteDuration, int silentDuration);
  void initMATRIX(int DIN, int CS, int CLK, int rotate); void matrixIntensity(int intensity);
  void setLed(byte X, byte Y, byte value); void writeText(const char *s, byte scrollspeed);
};
