// RepoCare Band V1 - firmware entry point (non-medical prototype).
//
// Board:     Seeed Studio XIAO nRF52840 Sense
//            Boards Manager: "Seeed nRF52 mbed-enabled Boards" -> "Seeed XIAO BLE Sense - nRF52840"
// Libraries: ArduinoBLE, Seeed Arduino LSM6DS3
// Wiring:    Pulse 3+ (MAX30102, fingertip) and AS6221 (wrist) on external I2C:
//            D4 = SDA, D5 = SCL, 3V3, GND. The IMU is onboard.
//
// All logic lives in src/: drivers -> dsp -> metrics -> ble, orchestrated by BandApp.

#include "src/app/BandApp.h"

BandApp app;

void setup() { app.begin(); }

void loop() { app.loop(); }
