// Secondary HR estimate: normalised autocorrelation of the clean band-passed PPG.
//
// The 100 Hz band-passed IR signal is decimated (block mean) to 25 Hz and kept in
// an 8 s sliding window. Once per second, if the whole window is clean, the
// normalised ACF is evaluated over lags covering 40-180 BPM. The strongest peak
// (with a half-lag harmonic check and parabolic refinement) gives the rhythm BPM.
//
// This estimator is independent of beat detection. It is used only to grade HR
// confidence and to flag false/missed beats - never to replace the beat-derived HR.
#pragma once

#include <Arduino.h>

class RhythmEstimator {
 public:
  void configure(float inputHz, uint8_t decimation, uint8_t windowS, uint8_t minBpm,
                 uint8_t maxBpm, float minCorr, float harmonicRatio);
  void reset();

  // Feed one input sample. `dirty` = motion / clipping on this sample.
  void push(float y, bool dirty);

  bool  valid() const { return valid_; }
  float bpm() const { return bpm_; }          // 0 when not valid
  float strength() const { return strength_; } // normalised ACF peak, 0..1

 private:
  static constexpr uint16_t kMaxWindow = 256;

  void evaluate();
  float acf(uint16_t lag, float mean, float energy) const;
  float at(uint16_t i) const { return buf_[(head_ + i) % n_]; }   // i = 0 oldest

  float    fs_ = 25;                 // decimated rate
  uint8_t  decim_ = 4;
  uint16_t n_ = 200;                 // window length (decimated samples)
  uint16_t minLag_ = 8, maxLag_ = 38;
  float    minCorr_ = 0.5f, harmonic_ = 0.85f;

  float    acc_ = 0;
  uint8_t  accN_ = 0;
  bool     accDirty_ = false;
  float    buf_[kMaxWindow];
  bool     dirty_[kMaxWindow];
  uint16_t head_ = 0, count_ = 0, dirtyCount_ = 0, sinceEval_ = 0;

  bool  valid_ = false;
  float bpm_ = 0, strength_ = 0;
};
