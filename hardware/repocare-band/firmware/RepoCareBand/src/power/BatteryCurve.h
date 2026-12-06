// Single-cell LiPo voltage -> estimated state of charge. Pure math, no hardware.
//
// This is an ESTIMATE from terminal voltage, not a fuel gauge: the band has no
// coulomb counter. Load (BLE TX, PPG LEDs), temperature and cell age all shift
// the voltage, and while USB is connected the charger holds VBAT near 4.2 V, so
// the estimate reads high during charging.
#pragma once

#include <stdint.h>

namespace battery {

struct CurvePoint {
  uint16_t mv;
  uint8_t  pct;
};

// Typical light-load LiPo discharge curve (descending voltage). The shape is
// flat between ~3.75 and ~3.95 V and falls quickly below ~3.6 V; linear
// interpolation between these points follows it far better than a single
// 3.3-4.2 V line. Approximate anchors: 4.20 V full, ~3.80 V mid, ~3.40 V low.
constexpr CurvePoint kLipoCurve[] = {
    {4200, 100}, {4150, 95}, {4100, 90}, {4050, 85}, {4000, 79}, {3950, 72},
    {3900, 64},  {3850, 55}, {3800, 45}, {3750, 33}, {3700, 22}, {3650, 14},
    {3600, 8},   {3500, 4},  {3400, 1},  {3300, 0},
};
constexpr uint8_t kLipoCurvePoints = sizeof(kLipoCurve) / sizeof(kLipoCurve[0]);

// Plausible VBAT range for a connected single cell. Outside it the reading is
// treated as unavailable (no battery, ADC fault, wrong divider).
constexpr uint16_t kMinPlausibleMv = 2500;
constexpr uint16_t kMaxPlausibleMv = 4500;

inline bool plausibleMv(float mv) {
  return mv == mv && mv >= kMinPlausibleMv && mv <= kMaxPlausibleMv;   // mv == mv rejects NaN
}

// Always returns 0..100. Monotonic non-decreasing in voltage.
inline uint8_t percentFromMv(float mv) {
  if (!(mv == mv)) return 0;
  if (mv >= kLipoCurve[0].mv) return 100;
  const CurvePoint& last = kLipoCurve[kLipoCurvePoints - 1];
  if (mv <= last.mv) return 0;
  for (uint8_t i = 1; i < kLipoCurvePoints; i++) {
    const CurvePoint& hi = kLipoCurve[i - 1];
    const CurvePoint& lo = kLipoCurve[i];
    if (mv >= lo.mv) {
      const float t = (mv - lo.mv) / static_cast<float>(hi.mv - lo.mv);
      const float p = lo.pct + t * (hi.pct - lo.pct);
      const int r = static_cast<int>(p + 0.5f);
      return static_cast<uint8_t>(r < 0 ? 0 : (r > 100 ? 100 : r));
    }
  }
  return 0;
}

// Slow exponential smoothing of the voltage so radio/LED load spikes do not
// make the displayed percentage jump. The first valid sample initialises it.
class VoltageSmoother {
 public:
  // alpha = weight of each new sample (0 < alpha <= 1).
  explicit VoltageSmoother(float alpha) : alpha_(alpha) {}

  void reset() { has_ = false; mv_ = 0; }
  // Invalid samples are ignored (the last smoothed value is kept).
  void add(float mv) {
    if (!plausibleMv(mv)) return;
    if (!has_) {
      mv_ = mv;
      has_ = true;
    } else {
      mv_ += alpha_ * (mv - mv_);
    }
  }
  bool  valid() const { return has_; }
  float mv() const { return mv_; }

 private:
  float alpha_;
  bool  has_ = false;
  float mv_ = 0;
};

}  // namespace battery
