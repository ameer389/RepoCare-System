#include "PrvSession.h"

#include <math.h>

static_assert(cfg::kPrvHistoryBeats * 60000UL / cfg::kPrvFinalWindowMs >= 200,
              "PRV history must hold >= 120 s of IBIs at 200 BPM");

void PrvSession::restart() {
  sessionMs_ = 0;
  nextEvalMs_ = cfg::kPrvWindowMs;
  head_ = count_ = 0;
  breakNext_ = true;
  pubValid_ = pubFinal_ = pubHeld_ = false;
  pubRmssd_ = 0;
  have60_ = false;
  last60_ = 0;
  last60AtMs_ = 0;
}

void PrvSession::update(PpgState state, bool motion, uint32_t nowMs) {
  const bool contact = state == PpgState::Settling || state == PpgState::Measuring ||
                       state == PpgState::Valid;
  if (!contact) {                          // session ends when the finger is removed
    active_ = counting_ = false;
    restart();
    lastTickMs_ = nowMs;
    return;
  }
  if (!active_) {
    active_ = true;
    restart();
    lastTickMs_ = nowMs;
  }

  if (motion) {                            // movement invalidates the resting window
    if (sessionMs_ > 0 || count_ > 0) motionFlagUntilMs_ = nowMs + cfg::kMotionFlagHoldMs;
    restart();
    counting_ = false;
  } else {
    counting_ = state != PpgState::Settling;
    if (counting_) sessionMs_ += nowMs - lastTickMs_;
    if (counting_ && sessionMs_ >= nextEvalMs_) {
      evaluate();
      nextEvalMs_ += cfg::kPrvUpdateMs;
    }
  }
  lastTickMs_ = nowMs;
}

void PrvSession::addIbi(const Ibi& ibi) {
  if (!active_ || !counting_) return;
  if (!ibi.clean) {                        // gap in clean data: break the chain
    breakNext_ = true;
    return;
  }
  const long tenth = lroundf(ibi.ibiMs * 10.0f);
  beats_[head_] = {sessionMs_, static_cast<uint16_t>(tenth > 0xFFFF ? 0xFFFF : (tenth < 0 ? 0 : tenth)),
                   ibi.accepted, ibi.accepted && ibi.contiguous && !breakNext_};
  head_ = (head_ + 1) % kMaxBeats;
  if (count_ < kMaxBeats) count_++;
  breakNext_ = !ibi.accepted;
}

PrvSession::WindowStats PrvSession::stats(uint32_t windowMs) const {
  const uint32_t span = sessionMs_ < windowMs ? sessionMs_ : windowMs;
  const uint32_t from = sessionMs_ - span;
  double sumSq = 0;
  float acceptedMs = 0;
  uint16_t diffs = 0, all = 0, rejected = 0;
  const Beat* prev = nullptr;
  const uint16_t start = (head_ + kMaxBeats - count_) % kMaxBeats;
  for (uint16_t k = 0; k < count_; k++) {
    const Beat& b = beats_[(start + k) % kMaxBeats];
    if (b.tMs < from) { prev = &b; continue; }
    all++;
    if (!b.accepted) {
      rejected++;
    } else {
      acceptedMs += b.ibiTenth / 10.0f;
      // Consecutive accepted pair, both inside the window.
      if (b.contiguous && prev && prev->accepted && prev->tMs >= from) {
        const float d = (static_cast<int32_t>(b.ibiTenth) - static_cast<int32_t>(prev->ibiTenth)) / 10.0f;
        sumSq += static_cast<double>(d) * d;
        diffs++;
      }
    }
    prev = &b;
  }
  WindowStats s;
  s.rmssd = diffs ? static_cast<float>(sqrt(sumSq / diffs)) : 0;
  s.diffs = diffs;
  const float cov = span ? acceptedMs * 100.0f / span : 0;
  s.coverage = cov >= 100.0f ? 100 : static_cast<uint8_t>(cov);
  s.rejected = all ? static_cast<uint8_t>((100UL * rejected) / all) : 0;
  return s;
}

bool PrvSession::passes(const WindowStats& s) {
  return s.diffs >= cfg::kPrvMinDiffs && s.coverage >= cfg::kPrvMinCoveragePct &&
         s.rejected <= cfg::kPrvMaxRejectedPct;
}

void PrvSession::evaluate() {
  const WindowStats w60 = stats(cfg::kPrvWindowMs);
  const bool ok60 = passes(w60);
  if (ok60) {
    have60_ = true;
    last60_ = w60.rmssd;
    last60AtMs_ = sessionMs_;
  }
  pubFinal_ = pubHeld_ = false;

  // 1) Preferred: the 120 s window, once 120 s of clean session exist.
  if (sessionMs_ >= cfg::kPrvFinalWindowMs) {
    const WindowStats w120 = stats(cfg::kPrvFinalWindowMs);
    if (passes(w120)) {
      pubValid_ = true;
      pubFinal_ = true;
      pubRmssd_ = w120.rmssd;
      return;
    }
  }
  // 2) Current rolling 60 s window.
  if (ok60) {
    pubValid_ = true;
    pubRmssd_ = w60.rmssd;
    return;
  }
  // 3) 120 s window temporarily unavailable: keep the last valid 60 s value.
  if (sessionMs_ >= cfg::kPrvFinalWindowMs && have60_ &&
      sessionMs_ - last60AtMs_ <= cfg::kPrvHoldMaxMs) {
    pubValid_ = true;
    pubHeld_ = true;
    pubRmssd_ = last60_;
    return;
  }
  pubValid_ = false;
  pubRmssd_ = 0;
}

bool PrvSession::rmssdValid() const {
  if (!active_ || !pubValid_) return false;
  if (pubHeld_ && sessionMs_ - last60AtMs_ > cfg::kPrvHoldMaxMs) return false;   // hold expired
  return true;
}

uint16_t PrvSession::sessionSeconds() const {
  const uint32_t s = sessionMs_ / 1000;
  return s > 0xFFFF ? 0xFFFF : static_cast<uint16_t>(s);
}

uint8_t PrvSession::coveragePct() const { return stats(cfg::kPrvWindowMs).coverage; }

uint8_t PrvSession::rejectedPct() const { return stats(cfg::kPrvWindowMs).rejected; }
