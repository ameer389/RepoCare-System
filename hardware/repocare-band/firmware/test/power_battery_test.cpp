// Host unit test for the V1 battery estimate and Sleep / Wake (standby) logic.
//
// Build and run from the hardware/repocare-band folder (any desktop g++ / clang++):
//   g++ -std=c++17 -Wall -I firmware/test/stub -I firmware/RepoCareBand/src
//       firmware/test/power_battery_test.cpp firmware/RepoCareBand/src/metrics/PrvSession.cpp
//       -o power_test
//   ./power_test
#include <cmath>
#include <cstdio>

#include "BandTypes.h"
#include "ble/BandPacket.h"
#include "metrics/PrvSession.h"
#include "power/BatteryCurve.h"
#include "power/PowerManager.h"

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

// ------------------------------------------------------------------ battery

static void testPercentBounds() {
  for (int mv = 0; mv <= 6000; mv += 5) {
    const int p = battery::percentFromMv(static_cast<float>(mv));
    CHECK(p >= 0 && p <= 100, "%d mV -> %d%% out of range", mv, p);
  }
  CHECK(battery::percentFromMv(4200) == 100, "4.20 V must be full");
  CHECK(battery::percentFromMv(4350) == 100, "above 4.20 V clamps to 100");
  CHECK(battery::percentFromMv(3300) == 0, "3.30 V is empty");
  CHECK(battery::percentFromMv(2000) == 0, "below curve clamps to 0");
  CHECK(battery::percentFromMv(NAN) == 0, "NaN maps to 0, never garbage");
}

static void testPercentMonotonic() {
  int prev = -1;
  for (int mv = 3000; mv <= 4400; mv++) {
    const int p = battery::percentFromMv(static_cast<float>(mv));
    CHECK(p >= prev, "not monotonic at %d mV (%d < %d)", mv, p, prev);
    prev = p;
  }
  for (uint8_t i = 1; i < battery::kLipoCurvePoints; i++) {
    CHECK(battery::kLipoCurve[i].mv < battery::kLipoCurve[i - 1].mv, "curve voltages must descend");
    CHECK(battery::kLipoCurve[i].pct <= battery::kLipoCurve[i - 1].pct, "curve percents must descend");
  }
}

static void testPercentReasonable() {
  const int mid = battery::percentFromMv(3800);
  CHECK(mid >= 35 && mid <= 60, "3.80 V should be mid-range, got %d%%", mid);
  const int nominal = battery::percentFromMv(3700);
  CHECK(nominal >= 10 && nominal <= 50, "3.70 V should be lower-mid, got %d%%", nominal);
  const int low = battery::percentFromMv(3400);
  CHECK(low <= 5, "3.40 V should be low, got %d%%", low);
  const int high = battery::percentFromMv(4100);
  CHECK(high >= 85 && high < 100, "4.10 V should be high, got %d%%", high);
}

static void testUnavailableReadings() {
  CHECK(!battery::plausibleMv(NAN), "NaN not plausible");
  CHECK(!battery::plausibleMv(0), "0 mV not plausible");
  CHECK(!battery::plausibleMv(1200), "1.2 V not a connected cell");
  CHECK(!battery::plausibleMv(5000), "5 V not a single LiPo cell");
  CHECK(battery::plausibleMv(3900), "3.9 V plausible");

  battery::VoltageSmoother s(0.12f);
  CHECK(!s.valid(), "no reading yet => unavailable");
  s.add(NAN);
  s.add(0);
  CHECK(!s.valid(), "implausible samples must not make the battery available");
  s.add(3900);
  CHECK(s.valid() && std::fabs(s.mv() - 3900) < 0.01f, "first valid sample initialises");
  s.add(NAN);
  CHECK(std::fabs(s.mv() - 3900) < 0.01f, "invalid sample ignored");
  s.reset();
  CHECK(!s.valid(), "reset => unavailable");
}

static void testSmoothingDoesNotJump() {
  battery::VoltageSmoother s(0.12f);
  for (int i = 0; i < 50; i++) s.add(3900);
  const int before = battery::percentFromMv(s.mv());
  s.add(3600);   // one radio/LED load dip of 300 mV
  const int after = battery::percentFromMv(s.mv());
  CHECK(before - after <= 6, "one dip moved the estimate %d -> %d", before, after);
  // Alternating noise of +-40 mV settles near the mean.
  for (int i = 0; i < 200; i++) s.add(i % 2 ? 3940 : 3860);
  CHECK(std::fabs(s.mv() - 3900) < 10, "noise not averaged: %.1f", s.mv());
}

static void testStatusPacket() {
  DeviceStatus st;
  st.batteryAvailable = true;
  st.batteryPct = 84;
  st.batteryMv = 4040;
  st.sleeping = true;
  st.charging = true;
  st.commandCount = 7;
  uint8_t out[bandpacket::kDeviceStatusSize];
  bandpacket::encodeDeviceStatus(st, out);
  CHECK(out[0] == 1, "version");
  CHECK(out[1] == 1, "sleeping");
  CHECK(out[2] == 0x03, "flags battery+charging, got 0x%02x", out[2]);
  CHECK(out[3] == 84, "percent");
  CHECK((out[4] | (out[5] << 8)) == 4040, "millivolts");
  CHECK(out[6] == 7, "command counter");

  DeviceStatus none;   // unavailable battery: never a number
  none.batteryPct = 55;
  none.batteryMv = 3900;
  bandpacket::encodeDeviceStatus(none, out);
  CHECK(out[1] == 0 && out[2] == 0 && out[3] == 0 && out[4] == 0 && out[5] == 0,
        "unavailable battery must encode as 0 with flag clear");
}

// ------------------------------------------------------------------ sleep / wake

static void testParse() {
  const uint8_t sleepByte[] = {0x01}, wakeByte[] = {0x02}, bad[] = {0x07};
  CHECK(PowerManager::parse(sleepByte, 1) == PowerCommand::Sleep, "0x01 = SLEEP");
  CHECK(PowerManager::parse(wakeByte, 1) == PowerCommand::Wake, "0x02 = WAKE");
  CHECK(PowerManager::parse(bad, 1) == PowerCommand::None, "unknown byte");
  CHECK(PowerManager::parse(nullptr, 0) == PowerCommand::None, "empty write");
  const char* s1 = "SLEEP";
  const char* s2 = "wake\r\n";
  const char* s3 = "SLEEPY";
  CHECK(PowerManager::parse(reinterpret_cast<const uint8_t*>(s1), 5) == PowerCommand::Sleep, "ASCII SLEEP");
  CHECK(PowerManager::parse(reinterpret_cast<const uint8_t*>(s2), 6) == PowerCommand::Wake, "ascii wake + CRLF");
  CHECK(PowerManager::parse(reinterpret_cast<const uint8_t*>(s3), 6) == PowerCommand::None, "SLEEPY rejected");
}

static void testTransitions() {
  PowerManager pm;
  CHECK(pm.state() == PowerState::Awake, "boots awake");

  CHECK(pm.apply(PowerCommand::Wake) == PowerTransition::None, "wake while awake is a no-op");
  CHECK(!pm.sleeping(), "still awake");

  CHECK(pm.apply(PowerCommand::Sleep) == PowerTransition::EnterSleep, "awake -> sleep");
  CHECK(pm.sleeping(), "sleeping");
  CHECK(pm.apply(PowerCommand::Sleep) == PowerTransition::None, "repeated SLEEP is idempotent");
  CHECK(pm.sleeping(), "still sleeping");

  CHECK(pm.apply(PowerCommand::None) == PowerTransition::None, "unknown command ignored");
  CHECK(pm.lastRejected(), "unknown command reported as rejected");
  CHECK(pm.sleeping(), "unknown command does not wake");

  CHECK(pm.apply(PowerCommand::Wake) == PowerTransition::ExitSleep, "sleep -> wake");
  CHECK(!pm.lastRejected(), "valid command clears rejected flag");
  CHECK(pm.apply(PowerCommand::Wake) == PowerTransition::None, "repeated WAKE is idempotent");
  CHECK(pm.state() == PowerState::Awake, "awake");
  CHECK(pm.commandCount() == 6, "every write is counted (ack), got %u", pm.commandCount());
}

// The packet published on entering standby carries no measurement at all.
static void testStandbyPacketHasNoLiveValues() {
  const BandReadings r = standbyReadings(true, true, true, 42);
  uint8_t m[bandpacket::kMeasurementSize];
  bandpacket::encodeMeasurement(r, m);
  const uint8_t valueFlags = m[1] & 0x1F;   // HR, SpO2, temp, reserved, PRV
  CHECK(valueFlags == 0, "standby packet has value flags 0x%02x", valueFlags);
  CHECK((m[1] & 0xE0) == 0xE0, "presence flags kept");
  CHECK((m[2] & 0x07) == static_cast<uint8_t>(PpgState::NoContact), "PPG state NO_CONTACT");
  CHECK((m[2] & 0x10) == 0, "no active session");
  for (int i = 4; i <= 16; i++) CHECK(m[i] == 0, "byte %d must be 0, got %u", i, m[i]);
  CHECK((m[18] | (m[19] << 8)) == 42, "sequence continues");

  const BandReadings missing = standbyReadings(false, false, false, 1);
  bandpacket::encodeMeasurement(missing, m);
  CHECK((m[2] & 0x07) == static_cast<uint8_t>(PpgState::SensorMissing), "missing sensor stays missing");
}

// Wake uses the existing PrvSession path (a NO_CONTACT update) to start a fresh
// session: published RMSSD and session time must be cleared, and a new session
// must need the full 60 s again.
static void testPrvSessionResetsOnWake() {
  PrvSession prv;
  uint32_t now = 1000, next = 0;
  bool toggle = false, prevOk = false;
  auto run = [&](uint32_t untilSessionMs) {
    while (prv.sessionSeconds() * 1000UL < untilSessionMs) {
      prv.update(PpgState::Valid, false, now);
      if (now >= next) {
        const float ibi = toggle ? 1020.0f : 980.0f;
        toggle = !toggle;
        prv.addIbi({ibi, true, prevOk, true});
        prevOk = true;
        next = now + static_cast<uint32_t>(ibi);
      }
      now += 10;
    }
  };
  run(90000);
  CHECK(prv.rmssdValid(), "valid before sleep");

  prv.update(PpgState::NoContact, false, now);   // enterSleep / exitSleep
  CHECK(!prv.rmssdValid(), "RMSSD cleared by standby");
  CHECK(!prv.active(), "session ended");
  CHECK(prv.sessionSeconds() == 0, "session time reset");

  now += 3600000;   // an hour asleep
  prevOk = false;
  next = now;
  run(59000);
  CHECK(!prv.rmssdValid(), "fresh session needs 60 s again after wake");
  run(60000);
  CHECK(prv.rmssdValid(), "fresh session becomes valid at 60 s");
}

int main() {
  testPercentBounds();
  testPercentMonotonic();
  testPercentReasonable();
  testUnavailableReadings();
  testSmoothingDoesNotJump();
  testStatusPacket();
  testParse();
  testTransitions();
  testStandbyPacketHasNoLiveValues();
  testPrvSessionResetsOnWake();
  if (failures) {
    std::printf("%d check(s) FAILED\n", failures);
    return 1;
  }
  std::printf("Battery + standby: all checks passed\n");
  return 0;
}
