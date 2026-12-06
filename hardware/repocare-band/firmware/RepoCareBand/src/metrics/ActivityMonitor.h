// IMU motion gate for PPG quality, PRV validity and stress validity.
//   Motion: RMS(|a| - 1 g) over ~1 s, compared to a tunable threshold.
// Steps are NOT a V1 metric (the IMU driver still configures its pedometer
// block, which is harmless and used only to detect IMU resets).
#pragma once

#include <Arduino.h>
#include "../drivers/Lsm6ds3trc.h"

class ActivityMonitor {
 public:
  explicit ActivityMonitor(Lsm6ds3trc& imu) : imu_(imu) {}

  bool begin() { return imu_.begin(); }
  void sampleAccel(uint32_t nowMs);   // ~25 Hz
  void checkImu();                    // ~0.2 Hz: re-init if the IMU lost its config

  bool  present() const { return imu_.present(); }
  bool  moving(uint32_t nowMs) const;
  float motionRmsG() const { return rms_; }

 private:
  static constexpr uint8_t kWin = 32;

  Lsm6ds3trc& imu_;
  float    dev2_[kWin];               // (|a| - 1 g)^2 samples
  uint8_t  head_ = 0, count_ = 0;
  float    rms_ = 0;
  bool     everMoved_ = false;
  uint32_t lastMotionMs_ = 0;
};
