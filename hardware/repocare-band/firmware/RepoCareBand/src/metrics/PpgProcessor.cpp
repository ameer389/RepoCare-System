#include "PpgProcessor.h"

#include <math.h>
#include "../dsp/Stats.h"

// ------------------------------------------------------------------ setup / clock

void PpgProcessor::begin() {
  irDcAlways_.configure(cfg::kDcTrackHz, cfg::kPpgHz);
  irBp_.configure(cfg::kDcTrackHz, cfg::kBandLowHz, cfg::kBandHighHz, cfg::kPpgHz);
  redBp_.configure(cfg::kDcTrackHz, cfg::kBandLowHz, cfg::kBandHighHz, cfg::kPpgHz);
  acPower_.configure(0.5f, cfg::kPpgHz);   // ~2 s averaging for the continuous PI estimate
  detector_.configure(cfg::kPpgHz, cfg::kElgendiW1Ms, cfg::kElgendiW2Ms, cfg::kElgendiBeta,
                      cfg::kElgendiMeanTauS, cfg::kRefractoryMs, cfg::kMaxBlockMs,
                      cfg::kFootSearchMs);
  rhythm_.configure(cfg::kPpgHz, cfg::kAcfDecimation, cfg::kAcfWindowS, cfg::kAcfMinBpm,
                    cfg::kAcfMaxBpm, cfg::kAcfMinCorr, cfg::kAcfHarmonicRatio);
  contact_ = false;
  clearBeats();
}

void PpgProcessor::setSensorPresent(bool present) {
  if (present_ && !present) {
    contact_ = false;
    clearBeats();
  }
  present_ = present;
}

uint32_t PpgProcessor::nowMs() const {
  return static_cast<uint32_t>((static_cast<uint64_t>(samples_) * 1000ULL) / cfg::kPpgHz);
}

uint32_t PpgProcessor::idxToMs(float idx) const {
  return static_cast<uint32_t>((ringBaseSample_ + idx) * 1000.0f / cfg::kPpgHz);
}

// Discards everything that depends on sample continuity (beat chain, SpO2 cycles).
void PpgProcessor::breakChain() {
  ring_.clear();
  ringBaseSample_ = samples_;
  detector_.reset();
  rhythm_.reset();
  dirtySeen_ = false;
  haveBeat_ = false;
  lastBeatAccepted_ = false;
  prevAcceptedClean_ = false;
  haveFoot_ = false;
  cycCount_ = cycHead_ = 0;
}

void PpgProcessor::clearBeats() {
  breakChain();
  lastBeatSeenMs_ = 0;
  rejectsInRow_ = 0;
  histCount_ = histHead_ = 0;
  medianCount_ = 0;
  qHead_ = qTail_ = 0;
  spo2Fail_ = Spo2Reason::InsufficientBeats;
  spo2Has_ = false;
  spo2_ = 0;
  lastRatio_ = lastCorr_ = 0;
  lastSpo2Beats_ = 0;
}

void PpgProcessor::startContact(const PpgSample& s) {
  contact_ = true;
  below_ = false;
  samples_ = 0;
  satSeen_ = lossSeen_ = false;
  clearBeats();
  irBp_.reset(s.ir);
  redBp_.reset(s.red);
  acPower_.reset(0);
}

// ------------------------------------------------------------------ sample path

void PpgProcessor::push(const PpgSample* samples, uint8_t count, uint8_t lost) {
  if (lost && contact_) {
    // FIFO overflow: keep the clock honest and invalidate the affected windows.
    samples_ += lost;
    lossSeen_ = true;
    lossUntilMs_ = nowMs() + cfg::kSampleLossHoldMs;
    breakChain();
  }
  for (uint8_t i = 0; i < count; i++) processSample(samples[i]);
}

void PpgProcessor::processSample(const PpgSample& s) {
  irDcAlways_.process(static_cast<float>(s.ir));

  // ---- contact (IR DC level with hysteresis + debounce) ---------------------
  if (!contact_) {
    if (s.ir < cfg::kContactIrEnter) return;
    startContact(s);
  } else if (s.ir < cfg::kContactIrExit) {
    if (!below_) {
      below_ = true;
      belowSinceMs_ = nowMs();
    } else if (nowMs() - belowSinceMs_ >= cfg::kContactLossMs) {
      contact_ = false;
      clearBeats();
      return;
    }
  } else {
    below_ = false;
  }

  samples_++;
  const uint32_t t = nowMs();
  if (s.ir >= cfg::kSaturationLevel || s.red >= cfg::kSaturationLevel) {
    satSeen_ = true;
    satUntilMs_ = t + cfg::kSaturationHoldMs;
  }

  // ---- band-pass; orient so the systolic upstroke is positive ----------------
  // (blood volume rises at systole => more absorption => fewer counts)
  const float irAc = irBp_.process(static_cast<float>(s.ir));
  const float redAc = redBp_.process(static_cast<float>(s.red));
  acPower_.process(irAc * irAc);
  const uint32_t idx = ring_.push(s.ir, s.red, -irAc, -redAc);
  const bool dirty = motion_ || saturated();
  if (dirty) {
    dirtySeen_ = true;
    lastDirtyIdx_ = idx;
  }
  rhythm_.push(-irAc, dirty);   // secondary rhythm estimate (same orientation)

  BeatEvent beat;
  if (detector_.process(ring_, beat)) onBeat(beat);
}

// ------------------------------------------------------------------ beats / IBIs

float PpgProcessor::runningMedianIbi() const {
  float v[cfg::kIbiMedianCount];
  uint8_t n = 0;
  for (uint8_t k = 0; k < medianCount_ && k < histCount_; k++) {
    v[n++] = hist_[(histHead_ + kIbiHist - 1 - k) % kIbiHist].ibi;
  }
  return n ? stats::medianInPlace(v, n) : 0;
}

uint8_t PpgProcessor::hrWindow(float* ibis, float& sumMs) const {
  sumMs = 0;
  uint8_t n = 0;
  const uint32_t now = nowMs();
  for (uint8_t k = 0; k < histCount_; k++) {
    const IbiRec& r = hist_[(histHead_ + kIbiHist - 1 - k) % kIbiHist];
    if (r.tMs + cfg::kHrWindowMs < now) break;      // older than the window
    ibis[n++] = r.ibi;
    sumMs += r.ibi;
  }
  return n;
}

void PpgProcessor::onBeat(const BeatEvent& b) {
  const float tMs = (ringBaseSample_ + b.timingIdx) * 1000.0f / cfg::kPpgHz;
  lastBeatSeenMs_ = nowMs() ? nowMs() : 1;
  const bool baseClean = settled() && !motion_ && !saturated() && !sampleLoss();
  const bool clean = baseClean && !(dirtySeen_ && lastDirtyIdx_ >= b.footIdx);

  if (!haveBeat_) {
    haveBeat_ = true;
    lastTimingMs_ = tMs;
    lastBeatAccepted_ = false;
    prevAcceptedClean_ = false;
    lastFoot_ = b.footIdx;
    haveFoot_ = true;
    return;
  }

  const float ibi = tMs - lastTimingMs_;
  lastTimingMs_ = tMs;

  bool accepted = ibi >= cfg::kIbiMinMs && ibi <= cfg::kIbiMaxMs;
  if (accepted && medianCount_ >= 3) {
    const float med = runningMedianIbi();
    accepted = fabsf(ibi - med) <= cfg::kIbiMaxDeviation * med;
  }
  if (accepted) {
    rejectsInRow_ = 0;
    hist_[histHead_] = {static_cast<uint32_t>(tMs), ibi};
    histHead_ = (histHead_ + 1) % kIbiHist;
    if (histCount_ < kIbiHist) histCount_++;
    if (medianCount_ < cfg::kIbiMedianCount) medianCount_++;
  } else if (++rejectsInRow_ >= cfg::kMaxRejectsInRow) {
    medianCount_ = 0;          // rhythm changed or bad seed: restart the running median
    rejectsInRow_ = 0;
  }

  const uint8_t next = (qHead_ + 1) % kIbiQueue;
  if (next == qTail_) qTail_ = (qTail_ + 1) % kIbiQueue;   // drop oldest
  queue_[qHead_] = {ibi, accepted, accepted && prevAcceptedClean_, clean};
  qHead_ = next;

  // Previous foot -> this foot is one complete pulse cycle.
  if (haveFoot_) {
    const bool cycleClean = baseClean && accepted && lastBeatAccepted_ &&
                            !(dirtySeen_ && lastDirtyIdx_ >= lastFoot_);
    addCycle(lastFoot_, b.footIdx, cycleClean);
  }
  lastFoot_ = b.footIdx;
  haveFoot_ = true;
  lastBeatAccepted_ = accepted;
  prevAcceptedClean_ = accepted && clean;

  evaluateSpo2();
}

// ------------------------------------------------------------------ SpO2

void PpgProcessor::addCycle(uint32_t from, uint32_t to, bool clean) {
  if (!ring_.has(from) || to <= from + 2) return;
  const uint32_t len = to - from;
  if (len * 1000UL / cfg::kPpgHz > cfg::kMaxCycleMs) return;

  float irMax = ring_.irAc(from), irMin = irMax, redMax = ring_.redAc(from), redMin = redMax;
  double sIrRaw = 0, sRedRaw = 0, sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0;
  for (uint32_t k = from; k < to; k++) {
    const float x = ring_.irAc(k), y = ring_.redAc(k);
    irMax = fmaxf(irMax, x); irMin = fminf(irMin, x);
    redMax = fmaxf(redMax, y); redMin = fminf(redMin, y);
    sIrRaw += ring_.irRaw(k);
    sRedRaw += ring_.redRaw(k);
    sx += x; sy += y; sxx += x * x; syy += y * y; sxy += x * y;
  }
  const double n = len;
  const double acIr = irMax - irMin, acRed = redMax - redMin;   // peak-to-trough
  const double dcIr = sIrRaw / n, dcRed = sRedRaw / n;           // mean raw over the beat
  if (acIr <= 0 || acRed <= 0 || dcIr <= 0 || dcRed <= 0) return;

  const double den = sqrt((n * sxx - sx * sx) * (n * syy - sy * sy));
  const float corr = den > 0 ? static_cast<float>((n * sxy - sx * sy) / den) : 0;

  cycles_[cycHead_] = {idxToMs(to), static_cast<float>((acRed / dcRed) / (acIr / dcIr)), corr,
                       static_cast<float>(acIr / dcIr * 100.0), clean};
  cycHead_ = (cycHead_ + 1) % kCycles;
  if (cycCount_ < kCycles) cycCount_++;
}

void PpgProcessor::evaluateSpo2() {
  lastSpo2Beats_ = 0;
  if (!hrValid()) {
    spo2Fail_ = Spo2Reason::NeedsValidHr;
    return;
  }
  const uint32_t now = nowMs();
  float corrs[kCycles], good[kCycles], scratch[kCycles];
  uint8_t n = 0, g = 0;
  for (uint8_t k = 0; k < cycCount_; k++) {
    const CycleRec& c = cycles_[(cycHead_ + kCycles - 1 - k) % kCycles];
    if (c.tMs + cfg::kSpo2WindowMs < now) break;
    if (!c.clean) continue;
    corrs[n] = c.corr;
    n++;
    if (c.corr >= cfg::kSpo2MinCorrelation) good[g++] = c.ratio;
  }
  lastSpo2Beats_ = n;
  if (n < cfg::kSpo2MinBeats) { spo2Fail_ = Spo2Reason::InsufficientBeats; return; }
  lastCorr_ = stats::medianInPlace(corrs, n);
  if (g < cfg::kSpo2MinBeats) { spo2Fail_ = Spo2Reason::LowCorrelation; return; }

  const float medR = stats::medianInPlace(good, g);
  lastRatio_ = medR;
  if (stats::mad(good, g, medR, scratch) > cfg::kSpo2MaxRSpread * medR) {
    spo2Fail_ = Spo2Reason::UnstableRatio;
    return;
  }
  const float s = cfg::kSpo2A + cfg::kSpo2B * medR + cfg::kSpo2C * medR * medR;
  if (s < cfg::kSpo2MinReport || s > cfg::kSpo2MaxReport) {   // never clamped into range
    spo2Fail_ = Spo2Reason::OutOfCurveRange;
    return;
  }
  if (!spo2Has_ || now - spo2OkMs_ > cfg::kSpo2ResetGapMs) {
    spo2_ = s;
  } else {
    const float a = 1.0f - expf(-static_cast<float>(now - spo2OkMs_) / cfg::kSpo2SmoothTauMs);
    spo2_ += a * (s - spo2_);
  }
  spo2Has_ = true;
  spo2OkMs_ = now;
  spo2Fail_ = Spo2Reason::Ok;
}

bool PpgProcessor::spo2Valid() const {
  return spo2Has_ && spo2Fail_ == Spo2Reason::Ok && hrValid() &&
         nowMs() - spo2OkMs_ <= cfg::kSpo2StaleMs;
}

Spo2Reason PpgProcessor::spo2Reason() const {
  if (!hrValid()) return Spo2Reason::NeedsValidHr;
  if (spo2Valid()) return Spo2Reason::Ok;
  return spo2Fail_ == Spo2Reason::Ok ? Spo2Reason::InsufficientBeats : spo2Fail_;
}

// ------------------------------------------------------------------ quality / state

float PpgProcessor::perfusionPct() const {
  // Preferred: median per-beat PI (peak-to-trough AC / DC) of recent clean beats.
  float pis[kCycles];
  uint8_t n = 0;
  const uint32_t now = nowMs();
  for (uint8_t k = 0; k < cycCount_; k++) {
    const CycleRec& c = cycles_[(cycHead_ + kCycles - 1 - k) % kCycles];
    if (c.tMs + cfg::kHrWindowMs < now) break;
    if (c.clean) pis[n++] = c.pi;
  }
  if (n) return stats::medianInPlace(pis, n);
  // Fallback before beats exist: sine-equivalent peak-to-peak of the RMS AC.
  const float dc = irBp_.dc();
  return dc > 0 ? 2.0f * sqrtf(2.0f * acPower_.value()) / dc * 100.0f : 0;
}

bool PpgProcessor::rhythmAgrees() const {
  const float beat = hrBpm();
  return beat > 0 && fabsf(rhythm_.bpm() - beat) * 100.0f <= cfg::kAcfAgreePct * beat;
}

PpgReason PpgProcessor::reason() const {
  const PpgReason r = beatReason();
  if (r != PpgReason::Ok) return r;
  // A strong, independent rhythm that disagrees with the beat-derived HR means the
  // beat detector is probably missing or double-counting beats: do not publish HR.
  if (rhythm_.valid() && rhythm_.strength() >= cfg::kAcfStrongCorr && !rhythmAgrees()) {
    return PpgReason::RhythmMismatch;
  }
  return PpgReason::Ok;
}

HrConfidence PpgProcessor::hrConfidence() const {
  const PpgReason r = beatReason();
  if (r != PpgReason::Ok) {
    // Rhythm-only estimate: reported as Low confidence, but HR itself stays unavailable.
    return (contact_ && settled() && rhythm_.valid()) ? HrConfidence::Low : HrConfidence::None;
  }
  if (!rhythm_.valid()) return HrConfidence::Medium;
  return rhythmAgrees() ? HrConfidence::High : HrConfidence::Low;
}

PpgReason PpgProcessor::beatReason() const {
  if (!present_)    return PpgReason::SensorMissing;
  if (!contact_)    return PpgReason::NoContact;
  if (!settled())   return PpgReason::Settling;
  if (sampleLoss()) return PpgReason::SampleLoss;
  if (motion_)      return PpgReason::Motion;
  if (saturated())  return PpgReason::Saturated;
  if (perfusionPct() < cfg::kMinPerfusionPct) return PpgReason::LowPerfusion;

  float ibis[kIbiHist], sum;
  const uint8_t n = hrWindow(ibis, sum);
  if (n < cfg::kMinBeatsForHr) return PpgReason::InsufficientBeats;
  const uint32_t now = nowMs();
  const uint32_t sinceSettle = now - cfg::kSettleMs;
  const float span = static_cast<float>(sinceSettle < cfg::kHrWindowMs ? sinceSettle : cfg::kHrWindowMs);
  if (span > 0 && sum * 100.0f / span < cfg::kMinHrCoveragePct) return PpgReason::PoorCoverage;
  if (lastBeatSeenMs_ == 0 || now - lastBeatSeenMs_ > 3000) return PpgReason::InsufficientBeats;
  return PpgReason::Ok;
}

PpgState PpgProcessor::state() const {
  switch (reason()) {
    case PpgReason::SensorMissing: return PpgState::SensorMissing;
    case PpgReason::NoContact:     return PpgState::NoContact;
    case PpgReason::Settling:      return PpgState::Settling;
    case PpgReason::Ok:            return PpgState::Valid;
    default:                       return PpgState::Measuring;
  }
}

uint8_t PpgProcessor::signalQuality() const {
  if (!present_ || !contact_) return 0;
  float ibis[kIbiHist], sum;
  hrWindow(ibis, sum);
  const uint32_t now = nowMs();
  const float span = static_cast<float>(now < cfg::kHrWindowMs ? now : cfg::kHrWindowMs);
  float q = span > 0 ? fminf(1.0f, sum / span) * 100.0f : 0;
  const float piFactor = perfusionPct() / (2.0f * cfg::kMinPerfusionPct);
  if (piFactor < 1.0f) q *= piFactor;
  if (motion_) q *= 0.5f;
  if (saturated() && q > 20) q = 20;
  // Agreement between the two independent HR methods raises/lowers confidence.
  switch (hrConfidence()) {
    case HrConfidence::High:   break;
    case HrConfidence::Medium: q *= 0.9f; break;
    case HrConfidence::Low:    q *= 0.7f; break;
    case HrConfidence::None:   break;
  }
  return static_cast<uint8_t>(q + 0.5f);
}

float PpgProcessor::hrBpm() const {
  float ibis[kIbiHist], sum;
  const uint8_t n = hrWindow(ibis, sum);
  if (!n) return 0;
  return 60000.0f / stats::medianInPlace(ibis, n);
}

bool PpgProcessor::popIbi(Ibi& out) {
  if (qTail_ == qHead_) return false;
  out = queue_[qTail_];
  qTail_ = (qTail_ + 1) % kIbiQueue;
  return true;
}
