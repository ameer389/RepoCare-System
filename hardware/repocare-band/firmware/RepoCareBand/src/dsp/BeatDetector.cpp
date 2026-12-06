#include "BeatDetector.h"

#include <math.h>

namespace {
uint16_t msToSamples(uint16_t ms, float fs) {
  return static_cast<uint16_t>(lroundf(ms * fs / 1000.0f));
}
}  // namespace

void BeatDetector::configure(float sampleHz, uint16_t w1Ms, uint16_t w2Ms, float beta,
                             float meanTauS, uint16_t refractoryMs, uint16_t maxBlockMs,
                             uint16_t footSearchMs) {
  fs_ = sampleHz;
  w1_ = msToSamples(w1Ms, fs_) | 1;          // odd lengths => exact centring
  w2_ = msToSamples(w2Ms, fs_) | 1;
  if (w2_ >= kZSize - 2) w2_ = (kZSize - 3) | 1;
  h1_ = w1_ / 2;
  h2_ = w2_ / 2;
  beta_ = beta;
  meanAlpha_ = 1.0f - expf(-1.0f / (meanTauS * fs_));
  refractorySamples_ = refractoryMs * fs_ / 1000.0f;
  maxBlock_ = msToSamples(maxBlockMs, fs_);
  footSearch_ = msToSamples(footSearchMs, fs_);
  reset();
}

void BeatDetector::reset() {
  n_ = 0;
  beatSum_ = peakSum_ = 0;
  zMean_ = 0;
  inBlock_ = false;
  haveLast_ = false;
}

bool BeatDetector::process(const PpgRing& ring, BeatEvent& out) {
  const uint32_t i = ring.newest();
  const float y = ring.irAc(i);
  const float z = y > 0 ? y * y : 0;
  zMean_ += meanAlpha_ * (z - zMean_);
  z_[i % kZSize] = z;
  n_++;

  // MA_beat over [i - w2 + 1, i]  (centre c = i - h2)
  beatSum_ += z;
  if (n_ > w2_) beatSum_ -= z_[(i - w2_) % kZSize];
  // MA_peak over [c - h1, c + h1]
  if (n_ > static_cast<uint32_t>(h2_ - h1_)) peakSum_ += z_[(i - h2_ + h1_) % kZSize];
  if (n_ > static_cast<uint32_t>(h2_ + h1_ + 1)) peakSum_ -= z_[(i - h2_ - h1_ - 1) % kZSize];
  if (n_ <= w2_) return false;                // priming

  const uint32_t c = i - h2_;
  const float maBeat = static_cast<float>(beatSum_ / w2_);
  const float maPeak = static_cast<float>(peakSum_ / w1_);
  const bool above = maPeak > maBeat + beta_ * zMean_;

  if (above) {
    if (!inBlock_) {
      inBlock_ = true;
      blockStart_ = c;
    } else if (c - blockStart_ > maxBlock_) {
      blockStart_ = c;                        // runaway block (artefact): restart it
    }
    return false;
  }
  if (!inBlock_) return false;
  inBlock_ = false;
  if (c - blockStart_ < w1_) return false;    // too short to be a beat
  return locate(ring, blockStart_, c, out);
}

bool BeatDetector::locate(const PpgRing& ring, uint32_t start, uint32_t end, BeatEvent& out) {
  if (!ring.has(start)) return false;

  // Systolic peak = max(y) in the block.
  uint32_t peak = start;
  for (uint32_t k = start + 1; k < end; k++) {
    if (ring.irAc(k) > ring.irAc(peak)) peak = k;
  }

  // Pulse foot = min(y) in the search window before the peak (after the last peak).
  uint32_t from = peak > footSearch_ ? peak - footSearch_ : 0;
  if (haveLast_ && from <= lastPeak_) from = lastPeak_ + 1;
  if (!ring.has(from) || from + 2 > peak) return false;
  uint32_t foot = from;
  for (uint32_t k = from + 1; k < peak; k++) {
    if (ring.irAc(k) < ring.irAc(foot)) foot = k;
  }
  if (peak <= foot + 1 || ring.irAc(peak) <= ring.irAc(foot)) return false;

  // Max upstroke slope between foot and peak; d(k) = y(k) - y(k-1) sits at k - 0.5.
  uint32_t kMax = foot + 1;
  float dMax = ring.irAc(kMax) - ring.irAc(kMax - 1);
  for (uint32_t k = foot + 2; k <= peak; k++) {
    const float d = ring.irAc(k) - ring.irAc(k - 1);
    if (d > dMax) { dMax = d; kMax = k; }
  }
  float offset = 0;
  if (kMax >= foot + 2 && kMax + 1 <= peak) {
    const float dm = ring.irAc(kMax - 1) - ring.irAc(kMax - 2);
    const float dp = ring.irAc(kMax + 1) - ring.irAc(kMax);
    const float denom = dm - 2.0f * dMax + dp;
    if (denom < 0) offset = constrain(0.5f * (dm - dp) / denom, -0.5f, 0.5f);
  }
  const float timing = static_cast<float>(kMax) - 0.5f + offset;

  if (haveLast_ && timing - lastTiming_ < refractorySamples_) return false;
  haveLast_ = true;
  lastPeak_ = peak;
  lastTiming_ = timing;
  out = {foot, peak, timing};
  return true;
}
