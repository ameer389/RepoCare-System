// Fingertip PPG -> contact/state, quality + reasons, HR, SpO2, inter-beat intervals.
// Hardware-independent: fed with PpgSample batches by the app.
//
// Pipeline (RepoCare V1 technical review):
//   IR/Red raw -> DC tracker -> 0.5-5 Hz band-pass -> Elgendi beat detector
//   -> IBI from max-upstroke-slope timing -> range + running-median acceptance
//   -> HR = 60000 / median(accepted IBIs in last 10 s)
//   -> per-beat ratio of ratios (peak-to-trough AC, mean raw DC per beat)
//   -> SpO2 from median R of clean, correlated beats in an 8 s window.
//
// Time base is the PPG sample clock relative to finger contact; the band never
// needs wall-clock time.
#pragma once

#include <Arduino.h>
#include "../BandConfig.h"
#include "../BandTypes.h"
#include "../dsp/Filters.h"
#include "../dsp/PpgRing.h"
#include "../dsp/BeatDetector.h"
#include "../dsp/RhythmEstimator.h"

// HR confirmation: an independent autocorrelation rhythm estimate is compared
// with the beat-derived HR. Agreement -> High confidence; rhythm unavailable ->
// Medium; disagreement -> Low, and a STRONG disagreeing rhythm invalidates HR
// (RhythmMismatch: likely false or missed beats). The rhythm estimate never
// replaces the beat-derived HR.
class PpgProcessor {
 public:
  void begin();
  void setSensorPresent(bool present);
  void setMotion(bool moving) { motion_ = moving; }
  void push(const PpgSample* samples, uint8_t count, uint8_t lost);

  PpgState   state() const;
  PpgReason  reason() const;
  Spo2Reason spo2Reason() const;
  uint8_t    signalQuality() const;
  bool       hrValid() const { return reason() == PpgReason::Ok; }
  float      hrBpm() const;
  HrConfidence hrConfidence() const;
  float      rhythmBpm() const { return rhythm_.valid() ? rhythm_.bpm() : 0; }
  bool       spo2Valid() const;
  float      spo2Pct() const { return spo2_; }

  // Diagnostics
  float    spo2Ratio() const { return lastRatio_; }
  float    spo2Correlation() const { return lastCorr_; }
  uint8_t  spo2CleanBeats() const { return lastSpo2Beats_; }
  float    perfusionPct() const;
  uint32_t irDc() const { return static_cast<uint32_t>(irDcAlways_.value()); }

  bool popIbi(Ibi& out);

 private:
  static constexpr uint8_t kIbiHist = 32;
  static constexpr uint8_t kCycles = 24;
  static constexpr uint8_t kIbiQueue = 16;

  struct IbiRec { uint32_t tMs; float ibi; };
  struct CycleRec { uint32_t tMs; float ratio; float corr; float pi; bool clean; };

  PpgReason beatReason() const;        // beat-detector gates only
  bool rhythmAgrees() const;
  void processSample(const PpgSample& s);
  void startContact(const PpgSample& s);
  void clearBeats();
  void onBeat(const BeatEvent& b);
  void addCycle(uint32_t from, uint32_t to, bool clean);
  void evaluateSpo2();
  uint32_t nowMs() const;
  uint32_t idxToMs(float idx) const;
  void breakChain();
  bool settled() const { return contact_ && nowMs() >= cfg::kSettleMs; }
  bool saturated() const { return satSeen_ && nowMs() < satUntilMs_; }
  bool sampleLoss() const { return lossSeen_ && nowMs() < lossUntilMs_; }
  uint8_t hrWindow(float* ibis, float& sumMs) const;   // accepted IBIs in HR window
  float runningMedianIbi() const;

  bool present_ = false;
  bool motion_ = false;

  // contact + clock
  OnePoleLowPass irDcAlways_;          // runs with or without contact (diagnostics)
  bool     contact_ = false;
  uint32_t belowSinceMs_ = 0;
  bool     below_ = false;
  uint32_t samples_ = 0;               // samples since contact, incl. lost ones
  uint32_t ringBaseSample_ = 0;        // samples_ value at ring index 0
  bool     satSeen_ = false, lossSeen_ = false;
  uint32_t satUntilMs_ = 0, lossUntilMs_ = 0;

  // signal chain
  PpgBandPass    irBp_, redBp_;
  OnePoleLowPass acPower_;             // continuous PI estimate (no beats needed)
  PpgRing        ring_;
  BeatDetector   detector_;
  RhythmEstimator rhythm_;
  bool     dirtySeen_ = false;
  uint32_t lastDirtyIdx_ = 0;          // ring index of last motion/clipping sample

  // beats / IBIs
  bool     haveBeat_ = false;
  float    lastTimingMs_ = 0;
  bool     lastBeatAccepted_ = false;
  bool     prevAcceptedClean_ = false;
  bool     haveFoot_ = false;
  uint32_t lastFoot_ = 0;
  uint32_t lastBeatSeenMs_ = 0;
  uint8_t  rejectsInRow_ = 0;
  IbiRec   hist_[kIbiHist];
  uint8_t  histHead_ = 0, histCount_ = 0;
  uint8_t  medianCount_ = 0;           // how many of the newest entries feed the running median
  Ibi      queue_[kIbiQueue];
  uint8_t  qHead_ = 0, qTail_ = 0;

  // SpO2
  CycleRec cycles_[kCycles];
  uint8_t  cycHead_ = 0, cycCount_ = 0;
  Spo2Reason spo2Fail_ = Spo2Reason::InsufficientBeats;
  bool     spo2Has_ = false;
  float    spo2_ = 0;
  uint32_t spo2OkMs_ = 0;
  float    lastRatio_ = 0, lastCorr_ = 0;
  uint8_t  lastSpo2Beats_ = 0;
};
