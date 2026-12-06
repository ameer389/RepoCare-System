#include "ActivityMonitor.h"

#include <math.h>
#include "../BandConfig.h"

static_assert(cfg::kMotionWindowSamples <= 32, "motion window too long");

void ActivityMonitor::checkImu() {
  if (!imu_.present() || imu_.pedometerConfigured()) return;
  imu_.begin();   // IMU lost its configuration (brown-out/reset): re-initialise
}

void ActivityMonitor::sampleAccel(uint32_t nowMs) {
  float x, y, z;
  if (!imu_.readAccelG(x, y, z)) return;
  const float dev = sqrtf(x * x + y * y + z * z) - 1.0f;
  dev2_[head_] = dev * dev;
  head_ = (head_ + 1) % cfg::kMotionWindowSamples;
  if (count_ < cfg::kMotionWindowSamples) count_++;
  float sum = 0;
  for (uint8_t i = 0; i < count_; i++) sum += dev2_[i];
  rms_ = sqrtf(sum / count_);
  if (count_ == cfg::kMotionWindowSamples && rms_ > cfg::kMotionRmsThresholdG) {
    everMoved_ = true;
    lastMotionMs_ = nowMs;
  }
}

bool ActivityMonitor::moving(uint32_t nowMs) const {
  return imu_.present() && everMoved_ && nowMs - lastMotionMs_ < cfg::kMotionHoldMs;
}
