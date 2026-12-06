// Small statistics helpers (n is small: <= a few dozen).
#pragma once

#include <math.h>
#include <stdint.h>

namespace stats {

// Sorts `v` in place and returns its median. n must be > 0.
inline float medianInPlace(float* v, uint8_t n) {
  for (uint8_t i = 1; i < n; i++) {
    const float x = v[i];
    int16_t j = i - 1;
    while (j >= 0 && v[j] > x) { v[j + 1] = v[j]; j--; }
    v[j + 1] = x;
  }
  return (n & 1) ? v[n / 2] : 0.5f * (v[n / 2 - 1] + v[n / 2]);
}

// Median absolute deviation around `med`. Uses `scratch` (size >= n).
inline float mad(const float* v, uint8_t n, float med, float* scratch) {
  for (uint8_t i = 0; i < n; i++) scratch[i] = fabsf(v[i] - med);
  return medianInPlace(scratch, n);
}

}  // namespace stats
