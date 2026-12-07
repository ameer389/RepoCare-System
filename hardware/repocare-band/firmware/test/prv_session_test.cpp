// Host unit test for PrvSession (rolling 60 s / preferred 120 s RMSSD).
//
// Build and run from the hardware/repocare-band folder (any desktop g++ / clang++):
//   g++ -std=c++17 -Wall -I firmware/test/stub -I firmware/RepoCareBand/src
//       firmware/test/prv_session_test.cpp firmware/RepoCareBand/src/metrics/PrvSession.cpp
//       -o prv_test
//   ./prv_test
//
// Synthetic beats alternate 980 / 1020 ms, so the true RMSSD is exactly 40 ms.
#include <cstdio>

#include "BandTypes.h"
#include "metrics/PrvSession.h"

static int failures = 0;
#define CHECK(cond, ...)                                    \
  do {                                                      \
    if (!(cond)) {                                          \
      std::printf("FAIL %s:%d  ", __FILE__, __LINE__);      \
      std::printf(__VA_ARGS__);                             \
      std::printf("\n");                                    \
      failures++;                                           \
    }                                                       \
  } while (0)

// Drives a session in 10 ms ticks (time 0 = end of settling) and records the
// PRV state at selected session seconds.
struct Sim {
  PrvSession prv;
  uint32_t now = 1000;
  uint32_t nextBeat = 0;
  bool toggle = false;
  bool prevAccepted = false;

  // beatOk(t): whether the beat at session time t is a clean accepted beat.
  template <typename BeatOk>
  void runUntil(uint32_t sessionMs, BeatOk beatOk) {
    while (prv.sessionSeconds() * 1000UL < sessionMs) {
      prv.update(PpgState::Valid, false, now);
      const uint32_t t = now - 1000;
      if (t >= nextBeat) {
        const float ibi = toggle ? 1020.0f : 980.0f;
        toggle = !toggle;
        const bool ok = beatOk(t);
        prv.addIbi({ibi, ok, ok && prevAccepted, true});
        prevAccepted = ok;
        nextBeat = t + static_cast<uint32_t>(ibi);
      }
      now += 10;
    }
  }
};

static void expectValid(const PrvSession& p, int sec, bool final, bool held) {
  CHECK(p.rmssdValid(), "t=%ds RMSSD should be valid", sec);
  CHECK(std::fabs(p.rmssdMs() - 40.0f) < 0.5f, "t=%ds RMSSD %.2f != 40", sec, p.rmssdMs());
  CHECK(p.rmssdFinal() == final, "t=%ds final=%d expected %d", sec, p.rmssdFinal(), final);
  CHECK(p.rmssdHeld() == held, "t=%ds held=%d expected %d", sec, p.rmssdHeld(), held);
}

// Clean, still session: valid at 60/90/119 (60 s window), then 120/121/150 (120 s window).
static void testCleanSession() {
  Sim s;
  const auto allOk = [](uint32_t) { return true; };
  s.runUntil(59000, allOk);
  CHECK(!s.prv.rmssdValid(), "t=59s RMSSD must not be valid before 60 s");
  s.runUntil(60000, allOk);  expectValid(s.prv, 60, false, false);
  s.runUntil(90000, allOk);  expectValid(s.prv, 90, false, false);
  s.runUntil(119000, allOk); expectValid(s.prv, 119, false, false);
  s.runUntil(120000, allOk); expectValid(s.prv, 120, true, false);   // the reported bug
  s.runUntil(121000, allOk); expectValid(s.prv, 121, true, false);
  s.runUntil(150000, allOk); expectValid(s.prv, 150, true, false);
  CHECK(s.prv.coveragePct() >= 90, "coverage %u", s.prv.coveragePct());
  CHECK(s.prv.rejectedPct() == 0, "rejected %u", s.prv.rejectedPct());
}

// Rejected beats in the first 20 s make the 120 s window fail (17 % rejected,
// 83 % coverage) at 120 s: the current valid 60 s window must be published
// instead of "unavailable". By 150 s the 120 s window [30, 150] is clean again.
static void testFinalWindowFailsFallsBackTo60() {
  Sim s;
  const auto badStart = [](uint32_t t) { return t >= 20000; };
  s.runUntil(90000, badStart);  expectValid(s.prv, 90, false, false);
  s.runUntil(120000, badStart); expectValid(s.prv, 120, false, false);
  s.runUntil(150000, badStart); expectValid(s.prv, 150, true, false);
}

// From 95 s every beat is rejected: at 120 s both the 120 s and the 60 s window
// fail, so the last valid 60 s RMSSD (from 90 s) is held; it expires 60 s later.
static void testHoldLastValid60() {
  Sim s;
  const auto burst = [](uint32_t t) { return t < 95000; };
  s.runUntil(90000, burst);  expectValid(s.prv, 90, false, false);
  s.runUntil(120000, burst); expectValid(s.prv, 120, false, true);
  s.runUntil(151000, burst);
  CHECK(!s.prv.rmssdValid(), "t=151s held value must expire after %lu ms",
        static_cast<unsigned long>(cfg::kPrvHoldMaxMs));
}

// Motion restarts the resting window.
static void testMotionRestarts() {
  Sim s;
  s.runUntil(90000, [](uint32_t) { return true; });
  CHECK(s.prv.rmssdValid(), "valid before motion");
  s.prv.update(PpgState::Valid, true, s.now);
  CHECK(!s.prv.rmssdValid(), "motion must invalidate RMSSD");
  CHECK(s.prv.sessionSeconds() == 0, "motion must restart the session");
}

int main() {
  testCleanSession();
  testFinalWindowFailsFallsBackTo60();
  testHoldLastValid60();
  testMotionRestarts();
  if (failures) {
    std::printf("%d check(s) FAILED\n", failures);
    return 1;
  }
  std::printf("PrvSession: all checks passed\n");
  return 0;
}
