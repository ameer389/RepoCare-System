// Ring buffer of recent PPG samples, addressed by absolute sample index.
// Holds raw Red/IR (for per-beat DC) and the oriented band-passed signals
// (systolic upstroke positive) for beat detection and per-beat AC.
#pragma once

#include <Arduino.h>

class PpgRing {
 public:
  static constexpr uint16_t kSize = 512;   // 5.12 s at 100 Hz

  void clear() { count_ = 0; }
  uint32_t push(float irRaw, float redRaw, float irAc, float redAc) {
    const uint16_t s = count_ % kSize;
    irRaw_[s] = irRaw; redRaw_[s] = redRaw; irAc_[s] = irAc; redAc_[s] = redAc;
    return count_++;
  }
  uint32_t count() const { return count_; }
  uint32_t newest() const { return count_ - 1; }   // only valid when count() > 0
  bool has(uint32_t idx) const { return idx < count_ && count_ - idx <= kSize; }

  float irRaw(uint32_t i) const  { return irRaw_[i % kSize]; }
  float redRaw(uint32_t i) const { return redRaw_[i % kSize]; }
  float irAc(uint32_t i) const   { return irAc_[i % kSize]; }
  float redAc(uint32_t i) const  { return redAc_[i % kSize]; }

 private:
  uint32_t count_ = 0;
  float irRaw_[kSize], redRaw_[kSize], irAc_[kSize], redAc_[kSize];
};
