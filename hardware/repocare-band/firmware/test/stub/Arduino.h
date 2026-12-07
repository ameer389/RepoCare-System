// Minimal host stub so hardware-independent firmware modules compile with a desktop g++.
#pragma once

#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>

using std::lroundf;
using std::sqrt;

#ifndef constrain
#define constrain(x, lo, hi) ((x) < (lo) ? (lo) : ((x) > (hi) ? (hi) : (x)))
#endif
