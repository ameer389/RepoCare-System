#include "SkinTemperature.h"

#include <math.h>
#include "../BandConfig.h"
#include "../dsp/Stats.h"

static_assert(cfg::kTempMedianN <= 8, "raw_ buffer too small");

void SkinTemperature::begin(TwoWire& wire, uint8_t address) {
  wire_ = &wire;
  addr_ = address;
  lastProbeMs_ = millis();
  sensor_.begin(wire, address);
#ifdef BAND_CHARGE_STATUS_PIN
  pinMode(BAND_CHARGE_STATUS_PIN, INPUT);
#endif
  resetFilter();
}

void SkinTemperature::resetFilter() {
  rawCount_ = rawHead_ = 0;
  emaInit_ = false;
  slopeCount_ = slopeHead_ = 0;
}

bool SkinTemperature::charging() const {
#ifdef BAND_CHARGE_STATUS_PIN
  return digitalRead(BAND_CHARGE_STATUS_PIN) == LOW;   // BQ25101 CHG is active-low
#else
  return false;
#endif
}

void SkinTemperature::update(uint32_t nowMs) {
  if (!sensor_.present()) {
    state_ = TempState::SensorMissing;
    resetFilter();
    if (wire_ && nowMs - lastProbeMs_ >= cfg::kSensorRetryMs) {
      lastProbeMs_ = nowMs;
      sensor_.begin(*wire_, addr_);       // hot-plug while prototyping
    }
    return;
  }
  float c;
  if (!sensor_.readCelsius(c)) {
    state_ = TempState::SensorMissing;
    resetFilter();
    lastProbeMs_ = nowMs;
    return;
  }

  // Median of the last N 1 Hz samples rejects single-sample glitches.
  raw_[rawHead_] = c;
  rawHead_ = (rawHead_ + 1) % cfg::kTempMedianN;
  if (rawCount_ < cfg::kTempMedianN) rawCount_++;
  float tmp[8];
  for (uint8_t i = 0; i < rawCount_; i++) tmp[i] = raw_[i];
  const float med = stats::medianInPlace(tmp, rawCount_);

  if (med < cfg::kSkinTempMinC || med > cfg::kSkinTempMaxC) {
    state_ = TempState::OutOfRange;       // not worn / not skin: restart stabilisation
    emaInit_ = false;
    slopeCount_ = slopeHead_ = 0;
    return;
  }

  if (!emaInit_) {
    ema_ = med;
    emaInit_ = true;
    placedMs_ = nowMs;
    lastSlopeMs_ = nowMs;
    slopeCount_ = slopeHead_ = 0;
  } else {
    const float a = 1.0f - expf(-(cfg::kTempIntervalMs / 1000.0f) / cfg::kTempEmaTauS);
    ema_ += a * (med - ema_);
  }

  // EMA snapshot every 10 s; drift = change over the last 60 s.
  if (slopeCount_ == 0 || nowMs - lastSlopeMs_ >= 10000) {
    lastSlopeMs_ = nowMs;
    slope_[slopeHead_] = ema_;
    slopeHead_ = (slopeHead_ + 1) % kSlopeSlots;
    if (slopeCount_ < kSlopeSlots) slopeCount_++;
  }
  bool stable = false;
  if (slopeCount_ == kSlopeSlots) {
    const float oldest = slope_[slopeHead_];   // next write slot = oldest entry
    stable = fabsf(ema_ - oldest) <= cfg::kTempStableSlopeCPerMin;   // per 60 s
  }

  if (charging()) {
    state_ = TempState::DeviceHeat;
  } else if (nowMs - placedMs_ < cfg::kTempStabilizeMinMs || !stable) {
    state_ = TempState::Stabilizing;
  } else {
    state_ = TempState::Valid;
  }
}
