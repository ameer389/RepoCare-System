// RepoCare Band V1 - every tunable constant lives here.
//
// Values follow the approved RepoCare V1 technical review baseline.
// [REVIEW]  = starting value from the review, NOT yet tuned/validated on the
//             real Pulse 3+ / AS6221 / XIAO hardware. Tune from measurements.
// Non-medical prototype: none of these values are clinically validated.
#pragma once

#include <Arduino.h>

namespace cfg {

// ============================================================ BLE identity
// Must match dashboard/js/packet.js and the Flutter app.
constexpr const char* kDeviceName       = "RepoCare Band";
constexpr const char* kServiceUuid      = "de0cb4d0-0e8f-4bc7-91ad-7ff07c46c001";
constexpr const char* kMeasurementUuid  = "de0cb4d0-0e8f-4bc7-91ad-7ff07c46c002";
constexpr const char* kDiagnosticsUuid  = "de0cb4d0-0e8f-4bc7-91ad-7ff07c46c003";
constexpr const char* kIbiUuid          = "de0cb4d0-0e8f-4bc7-91ad-7ff07c46c004";
constexpr uint32_t    kNotifyIntervalMs = 1000;    // measurement + diagnostics at 1 Hz
// Added for V1 battery + standby. The c002-c004 characteristics are unchanged.
constexpr const char* kControlUuid      = "de0cb4d0-0e8f-4bc7-91ad-7ff07c46c005";  // Write: SLEEP / WAKE
constexpr const char* kDeviceStatusUuid = "de0cb4d0-0e8f-4bc7-91ad-7ff07c46c006";  // Read/Notify: power + battery
constexpr const char* kBatteryServiceUuid = "180F";   // standard Battery Service
constexpr const char* kBatteryLevelUuid   = "2A19";   // standard Battery Level (0-100 %)

// ============================================================ battery (LiPo voltage estimate)
constexpr uint32_t kBatterySampleMs   = 5000;    // one 16-conversion ADC burst
constexpr uint32_t kBatteryPublishMs  = 20000;   // UI-facing value changes at most this often
constexpr uint32_t kBatteryStaleMs    = 60000;   // no plausible reading this long => unavailable

// ============================================================ standby (Sleep / Wake)
constexpr uint32_t kSleepPollMs       = 100;     // loop period while sleeping (CPU idles in delay)
constexpr uint32_t kSleepLogMs        = 10000;   // serial heartbeat while sleeping

// ============================================================ scheduling / bus
constexpr uint32_t kI2cClockHz        = 100000;  // [REVIEW] 100 kHz for cable robustness
constexpr uint32_t kTempIntervalMs    = 1000;    // AS6221 sampled at 1 Hz
constexpr uint32_t kImuIntervalMs     = 40;      // accel polled at ~25 Hz (IMU ODR 26 Hz)
constexpr uint32_t kImuCheckMs        = 5000;    // verify IMU config (detect IMU reset)
constexpr uint32_t kSensorRetryMs     = 5000;    // re-probe missing I2C sensors

// ============================================================ MAX30102 (fingertip)
constexpr uint8_t  kMaxI2cAddr        = 0x57;
// LED current, 0.2 mA per LSB. 0x23 = 7.0 mA.               [REVIEW] tune on hardware
constexpr uint8_t  kMaxLedRedPa       = 0x23;
constexpr uint8_t  kMaxLedIrPa        = 0x23;
// Red+IR SpO2 mode, 400 sps with 4x on-chip averaging -> 100 Hz,
// 411 us pulse width / 18-bit, 4096 nA ADC range (set in drivers/Max30102.cpp).
constexpr uint16_t kPpgHz             = 100;
constexpr uint32_t kPpgFullScale      = 262143;

// ============================================================ PPG filtering
constexpr float    kDcTrackHz         = 0.3f;    // raw DC baseline tracker
constexpr float    kBandLowHz         = 0.5f;    // band-pass 0.5-5 Hz (2nd-order HP + LP)
constexpr float    kBandHighHz        = 5.0f;

// ============================================================ Beat detection (Elgendi two moving averages)
constexpr uint16_t kElgendiW1Ms       = 111;     // peak window  (~ systolic duration)
constexpr uint16_t kElgendiW2Ms       = 667;     // beat window  (~ one beat)
constexpr float    kElgendiBeta       = 0.02f;   // offset = beta * mean(z)
constexpr float    kElgendiMeanTauS   = 10.0f;   // streaming estimate of mean(z)
constexpr uint16_t kMaxBlockMs        = 1500;    // longer "blocks of interest" are artefact
constexpr uint16_t kFootSearchMs      = 400;     // search back from peak for the pulse foot
constexpr uint16_t kRefractoryMs      = 300;
// PRV timing point = maximum upstroke slope (first derivative), sub-sample interpolated.

// ============================================================ IBI acceptance / HR
constexpr uint16_t kIbiMinMs          = 300;
constexpr uint16_t kIbiMaxMs          = 2000;
constexpr float    kIbiMaxDeviation   = 0.25f;   // [REVIEW] vs running median of recent IBIs
constexpr uint8_t  kIbiMedianCount    = 8;       // recent accepted IBIs for the running median
constexpr uint8_t  kMaxRejectsInRow   = 5;       // then the running median restarts
constexpr uint32_t kHrWindowMs        = 10000;   // HR = 60000 / median(IBIs in last 10 s)
constexpr uint8_t  kMinBeatsForHr     = 5;
constexpr uint8_t  kMinHrCoveragePct  = 70;      // [REVIEW] accepted IBI time / window time

// ============================================================ HR rhythm confirmation (autocorrelation)
// Secondary, independent periodicity estimate on the clean band-passed IR signal.
// It never replaces the beat-derived HR; it only grades confidence and flags
// strong disagreement (likely false or missed beats).
constexpr uint8_t  kAcfDecimation     = 4;       // 100 Hz -> 25 Hz
constexpr uint8_t  kAcfWindowS        = 8;       // sliding window
constexpr uint8_t  kAcfMinBpm         = 40;
constexpr uint8_t  kAcfMaxBpm         = 180;
constexpr float    kAcfMinCorr        = 0.50f;   // [REVIEW] normalised ACF peak => rhythm available
constexpr float    kAcfStrongCorr     = 0.70f;   // [REVIEW] strong rhythm: disagreement invalidates HR
constexpr float    kAcfHarmonicRatio  = 0.85f;   // [REVIEW] prefer half lag if its ACF is this close
constexpr uint8_t  kAcfAgreePct       = 10;      // beat vs rhythm BPM agreement for HIGH confidence

// ============================================================ Contact + signal quality
// Contact by IR DC level with hysteresis. Read the real no-finger / finger IR DC
// from the diagnostics characteristic (or serial log) and set these. [REVIEW]
constexpr uint32_t kContactIrEnter    = 50000;
constexpr uint32_t kContactIrExit     = 40000;
constexpr uint32_t kContactLossMs     = 200;     // below exit level this long => no contact
constexpr uint32_t kSaturationLevel   = 255000;  // [REVIEW] ~97 % of 18-bit full scale
constexpr uint32_t kSaturationHoldMs  = 1000;
constexpr uint32_t kSampleLossHoldMs  = 1000;    // after FIFO overflow
constexpr uint32_t kSettleMs          = 4000;    // review: 3-5 s after finger placement
constexpr float    kMinPerfusionPct   = 0.2f;    // [REVIEW] PI = AC/DC (peak-to-trough), %

// ============================================================ Motion gate (IMU)
constexpr float    kMotionRmsThresholdG = 0.05f; // [REVIEW] RMS(|a| - 1 g) over ~1 s
constexpr uint8_t  kMotionWindowSamples = 25;    // ~1 s at 25 Hz
constexpr uint32_t kMotionHoldMs        = 2000;  // keep "moving" this long after motion

// ============================================================ SpO2 (ratio of ratios, per beat)
constexpr uint32_t kSpo2WindowMs      = 8000;    // review: 5-8 s
constexpr uint8_t  kSpo2MinBeats      = 5;
constexpr float    kSpo2MinCorrelation = 0.85f;  // [REVIEW] Red/IR Pearson per beat (0.8-0.9)
constexpr float    kSpo2MaxRSpread    = 0.10f;   // [REVIEW] MAD(R)/median(R) for "stable R"
constexpr uint32_t kSpo2SmoothTauMs   = 12000;   // review: 10-15 s smoothing
constexpr uint32_t kSpo2ResetGapMs    = 15000;   // restart smoothing after a gap this long
constexpr uint32_t kSpo2StaleMs       = 3000;    // invalid if no successful evaluation since
constexpr uint16_t kMaxCycleMs        = 2000;
// Calibration curve: SpO2 = A + B*R + C*R^2.  PROVISIONAL, NOT CALIBRATED for this
// hardware. Generic Maxim-style quadratic. Change version when coefficients change;
// the raw R ratio is published so calibration can change on the phone side too.
constexpr uint8_t  kSpo2CurveVersion  = 1;
constexpr float    kSpo2A             = 94.845f;
constexpr float    kSpo2B             = 30.354f;
constexpr float    kSpo2C             = -45.060f;
constexpr float    kSpo2MinReport     = 70.0f;   // outside [min, max] => invalid, never clamped
constexpr float    kSpo2MaxReport     = 100.0f;

// ============================================================ PRV (RMSSD) session
constexpr uint32_t kPrvWindowMs       = 60000;   // minimum clean rolling window
constexpr uint32_t kPrvUpdateMs       = 30000;   // re-evaluate every 30 s
constexpr uint32_t kPrvFinalWindowMs  = 120000;  // preferred final/stable session window
constexpr uint32_t kPrvHoldMaxMs      = 60000;   // [REVIEW] keep last valid 60 s RMSSD this long
constexpr uint16_t kPrvHistoryBeats   = 512;     // >= 150 s of IBIs at 200 BPM
constexpr uint8_t  kPrvMinCoveragePct = 90;      // valid-beat coverage
constexpr uint8_t  kPrvMaxRejectedPct = 10;      // [REVIEW] reject session above this
constexpr uint16_t kPrvMinDiffs       = 30;      // successive differences of consecutive beats
constexpr uint32_t kMotionFlagHoldMs  = 5000;    // "restarted by motion" shown this long

// ============================================================ AS6221 wrist skin temperature
constexpr uint8_t  kAs6221I2cAddr     = 0x48;    // ProtoCentral default (ADD0 = GND)
constexpr uint8_t  kTempMedianN       = 5;
constexpr float    kTempEmaTauS       = 60.0f;
constexpr float    kSkinTempMinC      = 20.0f;   // [REVIEW] plausible wrist-skin range
constexpr float    kSkinTempMaxC      = 42.0f;
constexpr uint32_t kTempStabilizeMinMs = 180000; // [REVIEW] >= 3 min after placement
constexpr float    kTempStableSlopeCPerMin = 0.10f; // [REVIEW] EMA drift below this => stable
// Optional charge-status input (XIAO BQ25101 CHG, active LOW while charging).
// Charging heats the board and invalidates skin temperature. Leave undefined
// until the pin is confirmed on the target core. [REVIEW]
// #define BAND_CHARGE_STATUS_PIN P0_17

// ============================================================ IMU
constexpr uint8_t  kImuI2cAddr        = 0x6A;

// ============================================================ debug
constexpr bool     kSerialLog         = true;    // 1 Hz human-readable log on USB serial

}  // namespace cfg
