// Onboard XIAO nRF52840 Sense IMU (LSM6DS3TR-C; original LSM6DS3 also handled).
// Uses the Seeed LSM6DS3 library only for bus access (it selects the board's
// internal I2C bus and powers the IMU); configuration is done at register level
// so we can enable the built-in hardware pedometer.
#pragma once

#include <Arduino.h>
#include <LSM6DS3.h>

class Lsm6ds3trc {
 public:
  explicit Lsm6ds3trc(uint8_t address) : imu_(I2C_MODE, address) {}

  bool begin();                       // accel 26 Hz / +-2 g, gyro off, pedometer on
  bool present() const { return present_; }

  bool readAccelG(float& x, float& y, float& z);
  bool readStepCounter(uint16_t& steps);   // 16-bit hardware counter (wraps)
  bool pedometerConfigured();              // false after an IMU reset lost the config
  void powerDown();                        // standby: accel (and gyro) power-down; wake with begin()

 private:
  LSM6DS3 imu_;
  bool    present_ = false;
  bool    isTrc_ = true;                   // LSM6DS3TR-C (0x6A) vs original LSM6DS3 (0x69)
};
