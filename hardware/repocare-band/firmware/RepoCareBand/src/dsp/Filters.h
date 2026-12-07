// Small, allocation-free filters used by the PPG pipeline.
#pragma once

#include <math.h>

// First-order IIR low-pass: y += a * (x - y).
class OnePoleLowPass {
 public:
  void configure(float cutoffHz, float sampleHz) {
    alpha_ = 1.0f - expf(-2.0f * 3.14159265f * cutoffHz / sampleHz);
  }
  void setAlpha(float a) { alpha_ = a; }
  void reset(float value) { y_ = value; }
  float process(float x) { return y_ += alpha_ * (x - y_); }
  float value() const { return y_; }

 private:
  float alpha_ = 1.0f;
  float y_ = 0;
};

// Second-order Butterworth section (RBJ cookbook), transposed direct form II.
class Biquad {
 public:
  void lowPass(float cutoffHz, float sampleHz) { design(cutoffHz, sampleHz, false); }
  void highPass(float cutoffHz, float sampleHz) { design(cutoffHz, sampleHz, true); }
  void reset() { z1_ = z2_ = 0; }
  float process(float x) {
    const float y = b0_ * x + z1_;
    z1_ = b1_ * x - a1_ * y + z2_;
    z2_ = b2_ * x - a2_ * y;
    return y;
  }

 private:
  void design(float f0, float fs, bool high) {
    const float w0 = 2.0f * 3.14159265f * f0 / fs;
    const float c = cosf(w0), alpha = sinf(w0) / (2.0f * 0.70710678f);
    const float a0 = 1.0f + alpha;
    const float k = high ? (1.0f + c) / 2.0f : (1.0f - c) / 2.0f;
    b0_ = k / a0;
    b1_ = (high ? -2.0f * k : 2.0f * k) / a0;
    b2_ = k / a0;
    a1_ = -2.0f * c / a0;
    a2_ = (1.0f - alpha) / a0;
  }
  float b0_ = 1, b1_ = 0, b2_ = 0, a1_ = 0, a2_ = 0;
  float z1_ = 0, z2_ = 0;
};

// One PPG channel: DC tracker + 0.5-5 Hz band-pass of the DC-removed signal.
class PpgBandPass {
 public:
  void configure(float dcHz, float lowHz, float highHz, float sampleHz) {
    dc_.configure(dcHz, sampleHz);
    hp_.highPass(lowHz, sampleHz);
    lp_.lowPass(highHz, sampleHz);
  }
  void reset(float initialDc) {
    dc_.reset(initialDc);
    hp_.reset();
    lp_.reset();
  }
  // Returns the band-passed pulsatile signal.
  float process(float raw) {
    const float dc = dc_.process(raw);
    return ac_ = lp_.process(hp_.process(raw - dc));
  }
  float dc() const { return dc_.value(); }
  float ac() const { return ac_; }

 private:
  OnePoleLowPass dc_;
  Biquad hp_, lp_;
  float ac_ = 0;
};
