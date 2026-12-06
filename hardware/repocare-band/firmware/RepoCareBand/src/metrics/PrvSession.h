// Fingertip measurement session -> PRV (RMSSD) of optical inter-beat intervals.
//
// Session = finger on the sensor. Session time counts while the PPG is settled
// and the IMU reports no motion. Motion restarts the session (data discarded):
// motion gates PRV, it is never a stress input.
//
// RMSSD uses only successive differences of CONSECUTIVE accepted, clean beats;
// missing beats are never interpolated. Evaluated every 30 s once 60 s exist:
//   * rolling 60 s window (always computed),
//   * from 120 s on, the 120 s window is preferred when it passes the gates,
//   * if the 120 s window fails, the current 60 s window is used; if that also
//     fails, the last valid 60 s value is HELD for up to kPrvHoldMaxMs.
// A window passes with >= 90 % valid-beat coverage, <= 10 % rejected beats and
// enough successive differences. Stress is computed on the phone.
#pragma once

#include <Arduino.h>
#include "../BandConfig.h"
#include "../BandTypes.h"

class PrvSession {
 public:
  void update(PpgState state, bool motion, uint32_t nowMs);
  void addIbi(const Ibi& ibi);

  bool     active() const { return active_; }
  uint16_t sessionSeconds() const;
  bool     rmssdValid() const;
  float    rmssdMs() const { return rmssdValid() ? pubRmssd_ : 0; }
  bool     rmssdFinal() const { return rmssdValid() && pubFinal_; }   // from the 120 s window
  bool     rmssdHeld() const { return rmssdValid() && pubHeld_; }     // last valid 60 s value
  uint8_t  coveragePct() const;    // live, over the current (up to 60 s) window
  uint8_t  rejectedPct() const;    // live, over the current (up to 60 s) window
  bool     restartedByMotion(uint32_t nowMs) const { return nowMs < motionFlagUntilMs_; }

 private:
  static constexpr uint16_t kMaxBeats = cfg::kPrvHistoryBeats;

  struct Beat {
    uint32_t tMs;       // session time when the beat arrived
    uint16_t ibiTenth;  // IBI x10 ms
    bool     accepted;
    bool     contiguous;
  };
  struct WindowStats { float rmssd; uint16_t diffs; uint8_t coverage; uint8_t rejected; };

  void restart();
  void evaluate();
  WindowStats stats(uint32_t windowMs) const;
  static bool passes(const WindowStats& s);

  bool     active_ = false;
  bool     counting_ = false;
  bool     breakNext_ = true;
  uint32_t lastTickMs_ = 0;
  uint32_t sessionMs_ = 0;
  uint32_t nextEvalMs_ = 0;
  Beat     beats_[kMaxBeats];
  uint16_t head_ = 0, count_ = 0;

  // Published result
  bool     pubValid_ = false, pubFinal_ = false, pubHeld_ = false;
  float    pubRmssd_ = 0;
  // Last valid rolling 60 s result
  bool     have60_ = false;
  float    last60_ = 0;
  uint32_t last60AtMs_ = 0;

  uint32_t motionFlagUntilMs_ = 0;
};
