#include "RhythmEstimator.h"

#include <math.h>

void RhythmEstimator::configure(float inputHz, uint8_t decimation, uint8_t windowS,
                                uint8_t minBpm, uint8_t maxBpm, float minCorr,
                                float harmonicRatio) {
  decim_ = decimation ? decimation : 1;
  fs_ = inputHz / decim_;
  const uint32_t n = static_cast<uint32_t>(lroundf(fs_ * windowS));
  n_ = static_cast<uint16_t>(n > kMaxWindow ? kMaxWindow : n);
  minLag_ = static_cast<uint16_t>(floorf(60.0f * fs_ / maxBpm));
  maxLag_ = static_cast<uint16_t>(ceilf(60.0f * fs_ / minBpm));
  if (minLag_ < 2) minLag_ = 2;
  if (maxLag_ > n_ / 2) maxLag_ = n_ / 2;
  minCorr_ = minCorr;
  harmonic_ = harmonicRatio;
  reset();
}

void RhythmEstimator::reset() {
  acc_ = 0;
  accN_ = 0;
  accDirty_ = false;
  head_ = count_ = dirtyCount_ = sinceEval_ = 0;
  valid_ = false;
  bpm_ = strength_ = 0;
}

void RhythmEstimator::push(float y, bool dirty) {
  acc_ += y;
  accDirty_ = accDirty_ || dirty;
  if (++accN_ < decim_) return;

  // Append one decimated (block-mean) sample to the sliding window.
  const float v = acc_ / accN_;
  const bool d = accDirty_;
  acc_ = 0;
  accN_ = 0;
  accDirty_ = false;

  uint16_t slot;
  if (count_ < n_) {
    slot = (head_ + count_) % n_;
    count_++;
  } else {
    slot = head_;                       // overwrite the oldest
    if (dirty_[slot]) dirtyCount_--;
    head_ = (head_ + 1) % n_;
  }
  buf_[slot] = v;
  dirty_[slot] = d;
  if (d) {
    dirtyCount_++;
    valid_ = false;                     // a dirty window is never trusted
    bpm_ = strength_ = 0;
  }
  if (++sinceEval_ >= static_cast<uint16_t>(fs_)) {   // once per second
    sinceEval_ = 0;
    evaluate();
  }
}

float RhythmEstimator::acf(uint16_t lag, float mean, float energy) const {
  double s = 0;
  for (uint16_t i = 0; i + lag < n_; i++) {
    s += static_cast<double>(at(i) - mean) * (at(i + lag) - mean);
  }
  // Compensate for the shrinking overlap so longer lags are not penalised.
  return static_cast<float>(s / energy * n_ / (n_ - lag));
}

void RhythmEstimator::evaluate() {
  valid_ = false;
  bpm_ = strength_ = 0;
  if (count_ < n_ || dirtyCount_ > 0) return;

  double sum = 0;
  for (uint16_t i = 0; i < n_; i++) sum += at(i);
  const float mean = static_cast<float>(sum / n_);
  double energy = 0;
  for (uint16_t i = 0; i < n_; i++) energy += static_cast<double>(at(i) - mean) * (at(i) - mean);
  if (energy <= 0) return;

  float r[kMaxWindow / 2 + 2];
  for (uint16_t lag = minLag_; lag <= maxLag_; lag++) r[lag] = acf(lag, mean, static_cast<float>(energy));

  // Strongest LOCAL maximum (a periodicity peak, not the decaying lag-0 lobe).
  uint16_t best = 0;
  float bestR = minCorr_;
  for (uint16_t lag = minLag_ + 1; lag < maxLag_; lag++) {
    if (r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1] && r[lag] >= bestR) {
      bestR = r[lag];
      best = lag;
    }
  }
  if (best == 0) return;

  // Harmonic check: if half the lag (double the BPM) is almost as periodic, prefer it.
  const uint16_t half = static_cast<uint16_t>(lroundf(best / 2.0f));
  if (half > minLag_ && half < maxLag_ && r[half] >= harmonic_ * bestR &&
      r[half] >= r[half - 1] && r[half] >= r[half + 1]) {
    best = half;
    bestR = r[half];
  }

  // Parabolic refinement of the peak lag.
  float lag = best;
  const float denom = r[best - 1] - 2.0f * r[best] + r[best + 1];
  if (denom < 0) lag += constrain(0.5f * (r[best - 1] - r[best + 1]) / denom, -0.5f, 0.5f);

  bpm_ = 60.0f * fs_ / lag;
  strength_ = bestR > 1.0f ? 1.0f : bestR;
  valid_ = true;
}
