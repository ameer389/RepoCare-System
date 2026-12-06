#include "BatteryMonitor.h"

#include "../BandConfig.h"

namespace {
// Divider R16 = 1 M (top), R17 = 510 k (bottom): VBAT = Vadc * 1510 / 510.
constexpr float kDividerRatio = (1000.0f + 510.0f) / 510.0f;
constexpr float kAdcFullScaleMv = 2400.0f;   // AR_INTERNAL2V4: 0.6 V ref, gain 1/4
constexpr int   kAdcBits = 12;
constexpr uint8_t kBurst = 16;
}  // namespace

void BatteryMonitor::begin(uint32_t nowMs) {
#if defined(PIN_VBAT) && defined(PIN_VBAT_ENABLE)
  // Divider enable: sink only. Never drive HIGH (see header).
  pinMode(PIN_VBAT_ENABLE, OUTPUT);
  digitalWrite(PIN_VBAT_ENABLE, LOW);
  // These are global SAADC settings. The firmware reads no other analog input
  // after boot (the boot-ID fallback runs before this and only seeds random()).
  analogReference(AR_INTERNAL2V4);
  analogAcquisitionTime(AT_40_US);
  analogReadResolution(kAdcBits);
  ready_ = true;
#else
  ready_ = false;   // not the XIAO nRF52840 mbed core: battery reported as unavailable
#endif
#if defined(PIN_VBAT) && defined(PIN_VBAT_ENABLE)   // XIAO nRF52840: P0_17 is an mbed PinName enum
  pinMode(P0_17, INPUT_PULLUP);   // open-drain ~CHG; pull-up keeps it defined off USB
#endif
  delay(2);                       // let the divider settle after enabling it
  smoother_.reset();
  smoother_.add(readMv());        // first estimate immediately, before BLE starts
  chargingNow_ = readCharging();
  lastSampleMs_ = lastPublishMs_ = lastValidMs_ = nowMs;
  publish();
}

float BatteryMonitor::readMv() {
#if defined(PIN_VBAT) && defined(PIN_VBAT_ENABLE)
  if (!ready_) return NAN;
  uint32_t sum = 0;
  for (uint8_t i = 0; i < kBurst; i++) {
    const int raw = analogRead(PIN_VBAT);
    if (raw < 0) return NAN;
    sum += static_cast<uint32_t>(raw);
  }
  const float adcMv = (sum / static_cast<float>(kBurst)) * kAdcFullScaleMv / ((1 << kAdcBits) - 1);
  return adcMv * kDividerRatio;
#else
  return NAN;
#endif
}

bool BatteryMonitor::readCharging() {
#if defined(PIN_VBAT) && defined(PIN_VBAT_ENABLE)   // XIAO nRF52840: P0_17 is an mbed PinName enum
  return digitalRead(P0_17) == LOW;
#else
  return false;
#endif
}

bool BatteryMonitor::publish() {
  const bool     avail = smoother_.valid();
  const uint16_t mv = avail ? static_cast<uint16_t>(smoother_.mv() + 0.5f) : 0;
  const uint8_t  pct = avail ? battery::percentFromMv(smoother_.mv()) : 0;
  const bool changed = avail != available_ || pct != percent_ || mv != mv_ || chargingNow_ != charging_;
  available_ = avail;
  mv_ = mv;
  percent_ = pct;
  charging_ = chargingNow_;
  return changed;
}

bool BatteryMonitor::update(uint32_t nowMs) {
  if (nowMs - lastSampleMs_ >= cfg::kBatterySampleMs) {
    lastSampleMs_ = nowMs;
    const float mv = readMv();
    if (battery::plausibleMv(mv)) {
      smoother_.add(mv);
      lastValidMs_ = nowMs;
    } else if (nowMs - lastValidMs_ >= cfg::kBatteryStaleMs) {
      smoother_.reset();   // no plausible reading for a while: report unavailable
    }
    chargingNow_ = readCharging();
  }
  if (nowMs - lastPublishMs_ >= cfg::kBatteryPublishMs) {
    lastPublishMs_ = nowMs;
    return publish();
  }
  return false;
}
