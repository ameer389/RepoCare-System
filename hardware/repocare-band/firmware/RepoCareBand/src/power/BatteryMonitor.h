// LiPo battery voltage + estimated percentage for the XIAO nRF52840 (Sense).
//
// Hardware (verified against the Seeed mbed core 2.9.3 variant
// SEEED_XIAO_NRF52840_SENSE and the Seeed XIAO nRF52840 schematic):
//   VBAT -- 1 M (R16) -- P0.31 / AIN7 (PIN_VBAT) -- 510 k (R17) -- P0.14 (PIN_VBAT_ENABLE)
//   P0.14 must SINK (output LOW) for the divider to work. Seeed warns that P0.14
//   HIGH can push P0.31 above its 3.6 V limit, so it is driven LOW once at boot
//   and never driven HIGH (cost: VBAT / 1.51 M, ~2.8 uA).
//   P0.17 = BQ25101 ~CHG (open drain, LOW while charging; red charge LED).
//
// ADC: internal 0.6 V reference x gain 1/4 = 2.4 V full scale (independent of
// the 3.3 V rail, which sags at low battery), 40 us acquisition time for the
// ~338 k divider source impedance, 12-bit. 16 conversions are averaged per
// sample, samples are EMA-smoothed, and the published value changes at most
// every kBatteryPublishMs.
#pragma once

#include <Arduino.h>
#include "BatteryCurve.h"

class BatteryMonitor {
 public:
  void begin(uint32_t nowMs);
  // Returns true when the published values changed (time to notify).
  bool update(uint32_t nowMs);

  bool     available() const { return available_; }
  uint8_t  percent() const { return percent_; }        // 0..100 estimate (0 when unavailable)
  uint16_t millivolts() const { return mv_; }          // smoothed VBAT (0 when unavailable)
  bool     charging() const { return charging_; }      // BQ25101 ~CHG active

 private:
  float readMv();          // one averaged burst; NaN on ADC failure
  bool  readCharging();
  bool  publish();

  battery::VoltageSmoother smoother_{0.12f};   // ~40 s time constant at one sample / 5 s
  bool     ready_ = false;
  bool     available_ = false;
  uint8_t  percent_ = 0;
  uint16_t mv_ = 0;
  bool     charging_ = false;            // published
  bool     chargingNow_ = false;         // latest raw ~CHG reading
  uint32_t lastSampleMs_ = 0, lastPublishMs_ = 0, lastValidMs_ = 0;
};
