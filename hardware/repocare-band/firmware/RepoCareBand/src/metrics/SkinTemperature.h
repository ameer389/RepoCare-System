// Continuous WRIST SKIN temperature (contextual only; never converted to core temperature).
//   1 Hz samples -> median of 5 -> EMA (tau ~60 s)
//   Stabilizing for >= 3 min after placement and until the EMA drift is small.
#pragma once

#include <Arduino.h>
#include <Wire.h>
#include "../BandTypes.h"
#include "../drivers/As6221.h"

class SkinTemperature {
 public:
  void begin(TwoWire& wire, uint8_t address);
  void update(uint32_t nowMs);            // call at 1 Hz
  // After standby: the band may have been moved or removed, so discard the
  // filter history and go through the normal Stabilizing period again.
  void restart(uint32_t nowMs) { resetFilter(); update(nowMs); }

  bool      present() const { return sensor_.present(); }
  TempState state() const { return state_; }
  // A real, in-range reading exists (Stabilizing or Valid).
  bool      hasReading() const { return state_ == TempState::Stabilizing || state_ == TempState::Valid; }
  float     celsius() const { return ema_; }

 private:
  static constexpr uint8_t kSlopeSlots = 7;   // EMA snapshots every 10 s (60 s span)

  void resetFilter();
  bool charging() const;

  As6221    sensor_;
  TwoWire*  wire_ = nullptr;
  uint8_t   addr_ = 0x48;
  uint32_t  lastProbeMs_ = 0;
  TempState state_ = TempState::SensorMissing;

  float    raw_[8];
  uint8_t  rawCount_ = 0, rawHead_ = 0;
  bool     emaInit_ = false;
  float    ema_ = 0;
  uint32_t placedMs_ = 0;
  float    slope_[kSlopeSlots];
  uint8_t  slopeCount_ = 0, slopeHead_ = 0;
  uint32_t lastSlopeMs_ = 0;
};
