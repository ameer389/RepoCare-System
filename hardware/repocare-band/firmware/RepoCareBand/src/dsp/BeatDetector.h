// Streaming Elgendi-style two-moving-average PPG beat detector
// (Elgendi et al., PLoS ONE 2013), adapted for real-time use.
//
//   y  = band-passed PPG, oriented so the systolic upstroke is positive
//   z  = max(y, 0)^2
//   MA_peak (W1 ~ 111 ms) and MA_beat (W2 ~ 667 ms), both centred on the
//   same evaluation point (delay W2/2)
//   block of interest: MA_peak > MA_beat + beta * mean(z)
//   blocks >= W1 contain one beat; the systolic peak is max(y) in the block.
//
// The timing point reported for IBI/PRV is the MAXIMUM UPSTROKE SLOPE
// (max first derivative between the pulse foot and the systolic peak),
// refined with parabolic interpolation to sub-sample resolution.
#pragma once

#include <Arduino.h>
#include "PpgRing.h"

struct BeatEvent {
  uint32_t footIdx;     // pulse foot (minimum before the peak)
  uint32_t peakIdx;     // systolic peak
  float    timingIdx;   // max-upstroke-slope point, fractional sample index
};

class BeatDetector {
 public:
  void configure(float sampleHz, uint16_t w1Ms, uint16_t w2Ms, float beta, float meanTauS,
                 uint16_t refractoryMs, uint16_t maxBlockMs, uint16_t footSearchMs);
  void reset();

  // Call once after every ring.push(). Returns true when a beat was located.
  bool process(const PpgRing& ring, BeatEvent& out);

 private:
  static constexpr uint16_t kZSize = 128;   // must exceed W2 in samples

  bool locate(const PpgRing& ring, uint32_t start, uint32_t end, BeatEvent& out);

  float    fs_ = 100;
  uint16_t w1_ = 11, w2_ = 67, h1_ = 5, h2_ = 33;
  float    beta_ = 0.02f, meanAlpha_ = 0.001f;
  float    refractorySamples_ = 30;
  uint16_t maxBlock_ = 150, footSearch_ = 40;

  float    z_[kZSize];
  uint32_t n_ = 0;
  double   beatSum_ = 0, peakSum_ = 0;
  float    zMean_ = 0;
  bool     inBlock_ = false;
  uint32_t blockStart_ = 0;
  bool     haveLast_ = false;
  uint32_t lastPeak_ = 0;
  float    lastTiming_ = 0;
};
