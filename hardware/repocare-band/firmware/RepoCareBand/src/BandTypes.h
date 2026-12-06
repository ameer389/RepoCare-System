// Shared value types. No hardware or BLE dependencies.
#pragma once

#include <Arduino.h>

// Fingertip PPG state machine (packet byte 2, bits 0-2).
//   NO_CONTACT -> SETTLING -> MEASURING -> VALID
enum class PpgState : uint8_t {
  SensorMissing = 0,
  NoContact     = 1,
  Settling      = 2,   // first ~4 s after finger placement
  Measuring     = 3,   // settled, but HR gates not (yet) passing - see PpgReason
  Valid         = 4,   // HR gates pass
};

// Why HR / PRV are not valid (packet byte 17, low nibble). Highest priority first.
enum class PpgReason : uint8_t {
  Ok                = 0,
  SensorMissing     = 1,
  NoContact         = 2,
  Settling          = 3,
  SampleLoss        = 4,   // FIFO overflow - affected windows discarded
  Motion            = 5,   // IMU motion gate
  Saturated         = 6,   // clipping: pressing too hard / ambient light
  LowPerfusion      = 7,   // PI below minimum
  InsufficientBeats = 8,   // not enough accepted beats in the HR window
  PoorCoverage      = 9,   // too many rejected/missed beats in the HR window
  RhythmMismatch    = 10,  // strong autocorrelation rhythm disagrees with beat HR (false/missed beats)
};

// Heart-rate confidence from beat-derived HR vs. autocorrelation rhythm (packet byte 10).
enum class HrConfidence : uint8_t {
  None   = 0,   // no trustworthy HR
  Low    = 1,   // weak disagreement (HR shown) or rhythm-only estimate (HR NOT shown)
  Medium = 2,   // beat timing consistent, rhythm estimate unavailable
  High   = 3,   // beat HR and rhythm agree within kAcfAgreePct
};

// Why SpO2 is not valid (packet byte 17, high nibble).
enum class Spo2Reason : uint8_t {
  Ok                = 0,
  NeedsValidHr      = 1,
  InsufficientBeats = 2,   // < 5 clean beats in the window
  LowCorrelation    = 3,   // Red/IR waveforms disagree
  UnstableRatio     = 4,   // R varies too much beat to beat
  OutOfCurveRange   = 5,   // curve output outside the reportable range (never clamped)
};

// Wrist skin temperature state (diagnostics byte 1).
enum class TempState : uint8_t {
  SensorMissing = 0,
  OutOfRange    = 1,   // not a plausible wrist-skin value (band not worn?)
  Stabilizing   = 2,   // real reading, still settling after placement
  Valid         = 3,
  DeviceHeat    = 4,   // charging / board heat - reading not trustworthy
};

struct PpgSample {
  uint32_t red;
  uint32_t ir;
};

// One inter-beat interval from upstroke-slope timing points.
struct Ibi {
  float ibiMs;
  bool  accepted;     // passed range + running-median checks
  bool  contiguous;   // previous interval was also accepted and clean
  bool  clean;        // settled, no motion, no clipping, no sample loss
};

// Main measurement snapshot (measurement characteristic).
struct BandReadings {
  // Fingertip session
  bool     hrValid = false;    float hrBpm = 0;
  HrConfidence hrConfidence = HrConfidence::None;
  float    rhythmBpm = 0;        // autocorrelation estimate, 0 = unavailable (diagnostic)
  bool     spo2Valid = false;  float spo2Pct = 0;
  bool     prvValid = false;   float rmssdMs = 0;
  bool     prvFinal = false;     // RMSSD from the 120 s window
  bool     prvHeld = false;      // last valid 60 s RMSSD, held while the current window is invalid
  uint8_t  prvCoveragePct = 0;   // accepted-beat time / window time (60 s)
  uint16_t sessionSec = 0;       // still, settled time in this session
  bool     sessionActive = false;
  bool     motionRestarted = false;
  PpgState   ppgState = PpgState::SensorMissing;
  PpgReason  ppgReason = PpgReason::SensorMissing;
  Spo2Reason spo2Reason = Spo2Reason::NeedsValidHr;
  uint8_t  signalQuality = 0;    // 0..100

  // Continuous
  bool     tempValid = false;  float skinTempC = 0;   // valid = real in-range reading (see TempState)
  bool     motion = false;                            // IMU gate only (no step metric in V1)

  bool ppgPresent = false, tempPresent = false, imuPresent = false;
  uint16_t sequence = 0;
};

// Diagnostics / quality snapshot (diagnostics characteristic).
struct BandDiagnostics {
  TempState tempState = TempState::SensorMissing;
  uint32_t  uptimeSec = 0;
  uint16_t  bootId = 0;           // random per boot: detects resets
  float     spo2Ratio = 0;        // median R of the last evaluation (0 = none)
  uint8_t   prvRejectedPct = 0;
  uint8_t   spo2CleanBeats = 0;
  uint32_t  irDc = 0;             // raw IR DC level, for contact-threshold tuning
  float     perfusionPct = 0;
  float     motionRmsG = 0;
  uint8_t   spo2CurveVersion = 0;
  float     spo2Correlation = 0;  // median Red/IR correlation in the window
};

// Power + battery snapshot (device-status characteristic c006).
struct DeviceStatus {
  bool     sleeping = false;          // software standby (Sleep / Wake)
  bool     batteryAvailable = false;
  bool     charging = false;          // BQ25101 ~CHG active (USB connected and charging)
  bool     lastCommandRejected = false;
  uint8_t  batteryPct = 0;            // LiPo voltage estimate, 0..100
  uint16_t batteryMv = 0;
  uint8_t  commandCount = 0;          // increments on every control write (acknowledgement)
};
