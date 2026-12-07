#include "BandApp.h"

#include <Wire.h>
#include "../BandConfig.h"

#if defined(__has_include)
#if __has_include(<nrf.h>)
#include <nrf.h>
#endif
#endif

namespace {
const char* stateName(PpgState s) {
  switch (s) {
    case PpgState::SensorMissing: return "SENSOR_MISSING";
    case PpgState::NoContact:     return "NO_CONTACT";
    case PpgState::Settling:      return "SETTLING";
    case PpgState::Measuring:     return "MEASURING";
    case PpgState::Valid:         return "VALID";
  }
  return "?";
}
const char* reasonName(PpgReason r) {
  switch (r) {
    case PpgReason::Ok:                return "OK";
    case PpgReason::SensorMissing:     return "SENSOR_MISSING";
    case PpgReason::NoContact:         return "NO_CONTACT";
    case PpgReason::Settling:          return "SETTLING";
    case PpgReason::SampleLoss:        return "SAMPLE_LOSS";
    case PpgReason::Motion:            return "MOTION";
    case PpgReason::Saturated:         return "SATURATED";
    case PpgReason::LowPerfusion:      return "LOW_PERFUSION";
    case PpgReason::InsufficientBeats: return "INSUFFICIENT_BEATS";
    case PpgReason::PoorCoverage:      return "POOR_COVERAGE";
    case PpgReason::RhythmMismatch:    return "RHYTHM_MISMATCH";
  }
  return "?";
}
const char* confidenceName(HrConfidence c) {
  switch (c) {
    case HrConfidence::None:   return "none";
    case HrConfidence::Low:    return "low";
    case HrConfidence::Medium: return "medium";
    case HrConfidence::High:   return "high";
  }
  return "?";
}
const char* tempName(TempState s) {
  switch (s) {
    case TempState::SensorMissing: return "missing";
    case TempState::OutOfRange:    return "out-of-range";
    case TempState::Stabilizing:   return "stabilizing";
    case TempState::Valid:         return "valid";
    case TempState::DeviceHeat:    return "device-heat";
  }
  return "?";
}

// Random per-boot identifier so the phone can tell a reboot from a counter wrap.
uint16_t makeBootId() {
#if defined(NRF_RNG)
  NRF_RNG->EVENTS_VALRDY = 0;
  NRF_RNG->TASKS_START = 1;
  uint16_t id = 0;
  for (uint8_t i = 0; i < 2; i++) {
    uint32_t guard = 0;
    while (!NRF_RNG->EVENTS_VALRDY && ++guard < 100000) {}
    id = static_cast<uint16_t>((id << 8) | (NRF_RNG->VALUE & 0xFF));
    NRF_RNG->EVENTS_VALRDY = 0;
  }
  NRF_RNG->TASKS_STOP = 1;
  if (id != 0) return id;
#endif
  randomSeed(micros() ^ analogRead(A0));
  return static_cast<uint16_t>(random(1, 0xFFFF));
}
}  // namespace

BandApp::BandApp() : imu_(cfg::kImuI2cAddr), activity_(imu_) {}

void BandApp::begin() {
  Serial.begin(115200);
  const uint32_t t0 = millis();
  while (!Serial && millis() - t0 < 2000) {}   // never block when on battery

  bootId_ = makeBootId();

  Wire.begin();                                // external I2C: D4 = SDA, D5 = SCL
  Wire.setClock(cfg::kI2cClockHz);

  ppg_.begin();
  const bool ppgOk = max_.begin(Wire, cfg::kMaxI2cAddr, cfg::kMaxLedRedPa, cfg::kMaxLedIrPa);
  ppg_.setSensorPresent(ppgOk);
  lastPpgProbeMs_ = millis();
  temp_.begin(Wire, cfg::kAs6221I2cAddr);
  const bool imuOk = activity_.begin();
  battery_.begin(millis());
  const bool bleOk = ble_.begin();
  ble_.publishStatus(deviceStatus());

  Serial.println("RepoCare Band V1 (non-medical prototype)");
  Serial.print("  boot id            : 0x"); Serial.println(bootId_, HEX);
  Serial.print("  MAX30102 fingertip : "); Serial.println(ppgOk ? "OK" : "NOT FOUND");
  Serial.print("  AS6221 wrist       : "); Serial.println(temp_.present() ? "OK" : "NOT FOUND");
  Serial.print("  IMU (motion gate)  : "); Serial.println(imuOk ? "OK" : "NOT FOUND");
  Serial.print("  BLE                : ");
  Serial.println(bleOk ? "advertising as \"RepoCare Band\"" : "FAILED");
  Serial.print("  Battery (estimate) : ");
  if (battery_.available()) {
    Serial.print(battery_.percent()); Serial.print("% ");
    Serial.print(battery_.millivolts()); Serial.println(" mV");
  } else {
    Serial.println("unavailable");
  }
}

void BandApp::servicePpg(uint32_t now) {
  if (!max_.present()) {
    ppg_.setSensorPresent(false);
    if (now - lastPpgProbeMs_ >= cfg::kSensorRetryMs) {      // hot-plug while prototyping
      lastPpgProbeMs_ = now;
      if (max_.begin(Wire, cfg::kMaxI2cAddr, cfg::kMaxLedRedPa, cfg::kMaxLedIrPa)) {
        ppg_.setSensorPresent(true);
      }
    }
    return;
  }
  PpgSample samples[Max30102::kFifoDepth];
  uint8_t lost = 0;
  const uint8_t n = max_.readSamples(samples, lost);   // burst FIFO read
  ppg_.setSensorPresent(max_.present());
  ppg_.push(samples, n, lost);
}

void BandApp::collectIbis() {
  Ibi ibi;
  while (ppg_.popIbi(ibi)) {
    prv_.addIbi(ibi);
    if (ibi.accepted && ibi.clean) {
      if (ibiOutCount_ == bandpacket::kMaxIbisPerPacket) {
        ble_.publishIbis(ibiOut_, ibiOutCount_);
        ibiOutCount_ = 0;
      }
      ibiOut_[ibiOutCount_++] = ibi;
    }
  }
}

void BandApp::loop() {
  const uint32_t now = millis();
  ble_.poll();

  // Sleep / Wake commands and battery status (both awake and sleeping).
  serviceControl(now);
  if (battery_.update(now)) ble_.publishStatus(deviceStatus());
  if (power_.sleeping()) {
    sleepTick(now);
    return;
  }

  // Continuous: IMU motion (gates PPG, PRV and stress)
  if (now - lastImuMs_ >= cfg::kImuIntervalMs) {
    lastImuMs_ = now;
    activity_.sampleAccel(now);
  }
  if (now - lastImuCheckMs_ >= cfg::kImuCheckMs) {
    lastImuCheckMs_ = now;
    activity_.checkImu();
  }
  const bool moving = activity_.moving(now);

  // Fingertip session: HR, SpO2, PRV
  ppg_.setMotion(moving);
  servicePpg(now);
  prv_.update(ppg_.state(), moving, now);
  collectIbis();

  // Continuous: wrist skin temperature at 1 Hz
  if (now - lastTempMs_ >= cfg::kTempIntervalMs) {
    lastTempMs_ = now;
    temp_.update(now);
  }

  if (now - lastNotifyMs_ >= cfg::kNotifyIntervalMs) {
    lastNotifyMs_ = now;
    const BandReadings r = snapshot(now);
    const BandDiagnostics d = diagnostics(now);
    ble_.publish(r, d);
    if (ibiOutCount_) {
      ble_.publishIbis(ibiOut_, ibiOutCount_);
      ibiOutCount_ = 0;
    }
    if (cfg::kSerialLog) log(r, d);
  }
}

// ------------------------------------------------------------------ standby

DeviceStatus BandApp::deviceStatus() const {
  DeviceStatus s;
  s.sleeping            = power_.sleeping();
  s.batteryAvailable    = battery_.available();
  s.batteryPct          = battery_.percent();
  s.batteryMv           = battery_.millivolts();
  s.charging            = battery_.charging();
  s.lastCommandRejected = power_.lastRejected();
  s.commandCount        = power_.commandCount();
  return s;
}

void BandApp::serviceControl(uint32_t now) {
  uint8_t buf[8];
  const int n = ble_.takeControlWrite(buf, sizeof(buf));
  if (n < 0) return;
  const PowerTransition t = power_.apply(PowerManager::parse(buf, static_cast<size_t>(n)));
  if (t == PowerTransition::EnterSleep) enterSleep(now);
  else if (t == PowerTransition::ExitSleep) exitSleep(now);
  ble_.publishStatus(deviceStatus());   // acknowledge every write, including repeats
}

void BandApp::enterSleep(uint32_t now) {
  // Presence as it was before the sensors are powered down (keeps old dashboards'
  // "sensor missing" messages from appearing just because the band is in standby).
  const bool ppgWasPresent = max_.present();
  const bool imuWasPresent = activity_.present();

  max_.shutdown();                                // LEDs off, MAX30102 power-save
  imu_.powerDown();                               // accelerometer power-down
  ppg_.setSensorPresent(false);                   // drops contact, beats, HR, SpO2 state
  prv_.update(PpgState::NoContact, false, now);   // ends the PRV session (no stale RMSSD)
  ibiOutCount_ = 0;                               // unsent IBIs belong to the ended session

  // One all-invalid measurement so a read (e.g. after a page reload) never
  // returns pre-sleep values as if they were current. No further 1 Hz packets.
  const BandReadings r = standbyReadings(ppgWasPresent, temp_.present(), imuWasPresent, sequence_++);
  BandDiagnostics d;
  d.tempState        = temp_.state();
  d.uptimeSec        = now / 1000;
  d.bootId           = bootId_;
  d.spo2CurveVersion = cfg::kSpo2CurveVersion;
  ble_.publish(r, d);

  lastSleepLogMs_ = now;
  if (cfg::kSerialLog) Serial.println("== standby (Sleep): sensors off, BLE up - waiting for WAKE");
}

void BandApp::exitSleep(uint32_t now) {
  // Restore sensors exactly as at boot: MAX30102 reset + full reconfiguration
  // (FIFO cleared), IMU re-initialised.
  const bool ppgOk = max_.begin(Wire, cfg::kMaxI2cAddr, cfg::kMaxLedRedPa, cfg::kMaxLedIrPa);
  ppg_.setSensorPresent(ppgOk);                   // fresh contact -> SETTLING -> ... flow
  lastPpgProbeMs_ = now;
  activity_.begin();
  prv_.update(PpgState::NoContact, false, now);   // PRV/stress timing starts from zero
  temp_.restart(now);                             // Stabilizing again (band may have moved)

  lastImuMs_ = lastImuCheckMs_ = lastTempMs_ = now;
  lastNotifyMs_ = now - cfg::kNotifyIntervalMs;   // first fresh packet on this pass
  if (cfg::kSerialLog) {
    Serial.print("== awake (Wake): MAX30102 ");
    Serial.print(ppgOk ? "OK" : "NOT FOUND");
    Serial.print(", IMU ");
    Serial.println(activity_.present() ? "OK" : "NOT FOUND");
  }
}

void BandApp::sleepTick(uint32_t now) {
  if (cfg::kSerialLog && now - lastSleepLogMs_ >= cfg::kSleepLogMs) {
    lastSleepLogMs_ = now;
    Serial.print("sleeping bat=");
    if (battery_.available()) {
      Serial.print(battery_.percent()); Serial.print("%/"); Serial.print(battery_.millivolts());
      Serial.print("mV");
      if (battery_.charging()) Serial.print("(charging)");
    } else {
      Serial.print("--");
    }
    Serial.print(" ble=");
    Serial.println(ble_.connected() ? "connected" : "advertising");
  }
  delay(cfg::kSleepPollMs);   // RTOS sleep: the CPU idles; BLE link is kept by the controller
}

BandReadings BandApp::snapshot(uint32_t now) {
  BandReadings r;
  r.ppgPresent    = max_.present();
  r.ppgState      = ppg_.state();
  r.ppgReason     = ppg_.reason();
  r.spo2Reason    = ppg_.spo2Reason();
  r.signalQuality = ppg_.signalQuality();
  r.hrValid       = ppg_.hrValid();
  r.hrBpm         = ppg_.hrBpm();
  r.hrConfidence  = r.hrValid ? ppg_.hrConfidence() : HrConfidence::None;
  r.rhythmBpm     = ppg_.rhythmBpm();
  r.spo2Valid     = ppg_.spo2Valid();
  r.spo2Pct       = ppg_.spo2Pct();

  r.sessionActive   = prv_.active();
  r.sessionSec      = prv_.sessionSeconds();
  r.prvValid        = prv_.rmssdValid();
  r.rmssdMs         = prv_.rmssdMs();
  r.prvFinal        = prv_.rmssdFinal();
  r.prvHeld         = prv_.rmssdHeld();
  r.prvCoveragePct  = prv_.coveragePct();
  r.motionRestarted = prv_.restartedByMotion(now);

  r.tempPresent = temp_.present();
  r.tempValid   = temp_.hasReading();
  r.skinTempC   = temp_.celsius();
  r.imuPresent  = activity_.present();
  r.motion      = activity_.moving(now);

  r.sequence = sequence_++;
  return r;
}

BandDiagnostics BandApp::diagnostics(uint32_t now) const {
  BandDiagnostics d;
  d.tempState        = temp_.state();
  d.uptimeSec        = now / 1000;
  d.bootId           = bootId_;
  d.spo2Ratio        = ppg_.spo2Ratio();
  d.prvRejectedPct   = prv_.rejectedPct();
  d.spo2CleanBeats   = ppg_.spo2CleanBeats();
  d.irDc             = ppg_.irDc();
  d.perfusionPct     = ppg_.perfusionPct();
  d.motionRmsG       = activity_.motionRmsG();
  d.spo2CurveVersion = cfg::kSpo2CurveVersion;
  d.spo2Correlation  = ppg_.spo2Correlation();
  return d;
}

void BandApp::log(const BandReadings& r, const BandDiagnostics& d) const {
  Serial.print('#');           Serial.print(r.sequence);
  Serial.print(" ppg=");       Serial.print(stateName(r.ppgState));
  Serial.print('/');           Serial.print(reasonName(r.ppgReason));
  Serial.print(" irDC=");      Serial.print(d.irDc);
  Serial.print(" PI=");        Serial.print(d.perfusionPct, 2);
  Serial.print(" q=");         Serial.print(r.signalQuality);
  Serial.print(" HR=");        if (r.hrValid)   Serial.print(r.hrBpm, 1);   else Serial.print("--");
  Serial.print('(');           Serial.print(confidenceName(r.hrConfidence)); Serial.print(')');
  Serial.print(" acf=");       if (r.rhythmBpm > 0) Serial.print(r.rhythmBpm, 1); else Serial.print("--");
  Serial.print(" SpO2=");      if (r.spo2Valid) Serial.print(r.spo2Pct, 1); else Serial.print("--");
  Serial.print(" R=");         Serial.print(d.spo2Ratio, 3);
  Serial.print(" corr=");      Serial.print(d.spo2Correlation, 2);
  Serial.print(" RMSSD=");     if (r.prvValid)  Serial.print(r.rmssdMs, 1); else Serial.print("--");
  if (r.prvFinal) Serial.print("[120s]");
  else if (r.prvHeld) Serial.print("[held]");
  else if (r.prvValid) Serial.print("[60s]");
  Serial.print(" cov=");       Serial.print(r.prvCoveragePct); Serial.print('%');
  Serial.print(" rej=");       Serial.print(d.prvRejectedPct); Serial.print('%');
  Serial.print(" sess=");      Serial.print(r.sessionSec); Serial.print('s');
  Serial.print(" T=");         Serial.print(r.skinTempC, 2);
  Serial.print('(');           Serial.print(tempName(d.tempState)); Serial.print(')');
  Serial.print(" mRMS=");      Serial.print(d.motionRmsG, 3);
  Serial.print(r.motion ? " MOVING" : " still");
  Serial.print(" bat=");
  if (battery_.available()) {
    Serial.print(battery_.percent()); Serial.print("%/"); Serial.print(battery_.millivolts()); Serial.print("mV");
    if (battery_.charging()) Serial.print("(charging)");
  } else {
    Serial.print("--");
  }
  Serial.print(" ble=");       Serial.println(ble_.connected() ? "connected" : "advertising");
}
