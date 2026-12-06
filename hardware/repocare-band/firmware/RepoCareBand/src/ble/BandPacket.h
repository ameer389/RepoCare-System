// RepoCare Band V1 BLE payloads - pure encoding, no BLE dependency.
// Spec: PROTOCOL.md. Decoder: dashboard/js/packet.js.
// NOT FROZEN: layout may change after compile + real-hardware tests.
//
// Measurement (c002, 20 B, 1 Hz) - version 2 (steps removed from V1)
//  0     u8   version (=2)
//  1     u8   flags   b0 HR, b1 SpO2, b2 temp reading, b3 reserved (0), b4 PRV valid,
//                     b5 MAX30102 present, b6 AS6221 present, b7 IMU present
//  2     u8   status  b0-2 PpgState, b3 motion, b4 session active, b5 restarted by motion,
//                     b6 PRV from 120 s window (final), b7 PRV held (last valid 60 s)
//  3     u8   signal quality 0..100
//  4-5   u16  heart rate        x10 BPM
//  6-7   u16  SpO2 estimate     x10 %
//  8-9   i16  wrist skin temp   x100 degC
//  10    u8   HR confidence (0 none, 1 low, 2 medium, 3 high)
//  11-12 u16  autocorrelation rhythm x10 BPM (0 = unavailable; diagnostic, not a user metric)
//  13    u8   PRV valid-beat coverage % (60 s window)
//  14-15 u16  PRV (RMSSD)       x10 ms
//  16    u8   session seconds (still + settled; saturates at 255)
//  17    u8   reasons  low nibble PpgReason, high nibble Spo2Reason
//  18-19 u16  sequence
//
// Diagnostics (c003, 20 B, 1 Hz)
//  0 u8 version | 1 u8 TempState | 2-5 u32 uptime s | 6-7 u16 boot id
//  8-9 u16 SpO2 R x10000 | 10 u8 PRV rejected % | 11 u8 SpO2 clean beats
//  12-14 u24 IR DC | 15-16 u16 PI x1000 (%) | 17 u8 motion RMS (2 mg/LSB)
//  18 u8 SpO2 curve version | 19 u8 Red/IR correlation x100
//
// IBI stream (c004, 2 + 2n B, n <= 9)
//  0 u8 batch sequence | 1 u8 n | n x u16: bits 0-14 IBI x10 ms, bit 15 contiguous
//  Only accepted, clean IBIs are sent.
#pragma once

#include <Arduino.h>
#include "../BandTypes.h"

namespace bandpacket {

constexpr uint8_t kMeasurementVersion = 2;
constexpr uint8_t kDiagnosticsVersion = 1;
constexpr size_t  kMeasurementSize = 20;   // fits one default-MTU (23 B) notification
constexpr size_t  kDiagnosticsSize = 20;
constexpr uint8_t kMaxIbisPerPacket = 9;
constexpr size_t  kIbiMaxSize = 2 + 2 * kMaxIbisPerPacket;

inline void put16(uint8_t* p, uint16_t v) { p[0] = v & 0xFF; p[1] = v >> 8; }
inline void put24(uint8_t* p, uint32_t v) {
  if (v > 0xFFFFFFUL) v = 0xFFFFFFUL;
  p[0] = v & 0xFF; p[1] = (v >> 8) & 0xFF; p[2] = (v >> 16) & 0xFF;
}
inline void put32(uint8_t* p, uint32_t v) { put16(p, v & 0xFFFF); put16(p + 2, v >> 16); }
inline uint16_t scaleU16(float v, float k) {
  const long x = lroundf(v * k);
  return static_cast<uint16_t>(x < 0 ? 0 : (x > 0xFFFF ? 0xFFFF : x));
}
inline uint8_t scaleU8(float v, float k) {
  const long x = lroundf(v * k);
  return static_cast<uint8_t>(x < 0 ? 0 : (x > 0xFF ? 0xFF : x));
}

// Invalid measurements are always encoded as 0 so a stale value can never leak through.
inline void encodeMeasurement(const BandReadings& r, uint8_t out[kMeasurementSize]) {
  memset(out, 0, kMeasurementSize);
  uint8_t flags = 0;
  if (r.hrValid)     flags |= 1 << 0;
  if (r.spo2Valid)   flags |= 1 << 1;
  if (r.tempValid)   flags |= 1 << 2;
  if (r.prvValid)    flags |= 1 << 4;
  if (r.ppgPresent)  flags |= 1 << 5;
  if (r.tempPresent) flags |= 1 << 6;
  if (r.imuPresent)  flags |= 1 << 7;

  uint8_t status = static_cast<uint8_t>(r.ppgState) & 0x07;
  if (r.motion)          status |= 1 << 3;
  if (r.sessionActive)   status |= 1 << 4;
  if (r.motionRestarted) status |= 1 << 5;
  if (r.prvValid && r.prvFinal) status |= 1 << 6;
  if (r.prvValid && r.prvHeld)  status |= 1 << 7;

  out[0] = kMeasurementVersion;
  out[1] = flags;
  out[2] = status;
  out[3] = r.signalQuality;
  if (r.hrValid)   put16(&out[4], scaleU16(r.hrBpm, 10));
  if (r.spo2Valid) put16(&out[6], scaleU16(r.spo2Pct, 10));
  if (r.tempValid) {
    const long t = lroundf(r.skinTempC * 100.0f);
    put16(&out[8], static_cast<uint16_t>(static_cast<int16_t>(constrain(t, -32768L, 32767L))));
  }
  out[10] = static_cast<uint8_t>(r.hrConfidence);
  put16(&out[11], scaleU16(r.rhythmBpm, 10));
  out[13] = r.prvCoveragePct;
  if (r.prvValid) put16(&out[14], scaleU16(r.rmssdMs, 10));
  out[16] = r.sessionSec > 255 ? 255 : static_cast<uint8_t>(r.sessionSec);
  out[17] = (static_cast<uint8_t>(r.ppgReason) & 0x0F) |
            ((static_cast<uint8_t>(r.spo2Reason) & 0x0F) << 4);
  put16(&out[18], r.sequence);
}

inline void encodeDiagnostics(const BandDiagnostics& d, uint8_t out[kDiagnosticsSize]) {
  memset(out, 0, kDiagnosticsSize);
  out[0] = kDiagnosticsVersion;
  out[1] = static_cast<uint8_t>(d.tempState);
  put32(&out[2], d.uptimeSec);
  put16(&out[6], d.bootId);
  put16(&out[8], scaleU16(d.spo2Ratio, 10000));
  out[10] = d.prvRejectedPct;
  out[11] = d.spo2CleanBeats;
  put24(&out[12], d.irDc);
  put16(&out[15], scaleU16(d.perfusionPct, 1000));
  out[17] = scaleU8(d.motionRmsG, 500);         // 2 mg per LSB
  out[18] = d.spo2CurveVersion;
  out[19] = scaleU8(d.spo2Correlation, 100);
}

// Device status (c006, 8 B, on change + every battery update) - version 1
//  0 u8 version | 1 u8 power state (0 awake, 1 sleeping)
//  2 u8 flags b0 battery available, b1 charging, b2 last control write rejected
//  3 u8 battery % (LiPo voltage estimate; 0 when unavailable)
//  4-5 u16 battery mV (0 when unavailable) | 6 u8 control command counter | 7 reserved (0)
constexpr uint8_t kDeviceStatusVersion = 1;
constexpr size_t  kDeviceStatusSize = 8;

inline void encodeDeviceStatus(const DeviceStatus& s, uint8_t out[kDeviceStatusSize]) {
  memset(out, 0, kDeviceStatusSize);
  out[0] = kDeviceStatusVersion;
  out[1] = s.sleeping ? 1 : 0;
  uint8_t flags = 0;
  if (s.batteryAvailable)    flags |= 1 << 0;
  if (s.charging)            flags |= 1 << 1;
  if (s.lastCommandRejected) flags |= 1 << 2;
  out[2] = flags;
  if (s.batteryAvailable) {
    out[3] = s.batteryPct > 100 ? 100 : s.batteryPct;
    put16(&out[4], s.batteryMv);
  }
  out[6] = s.commandCount;
}

// Returns the encoded length.
inline size_t encodeIbis(uint8_t batchSeq, const Ibi* ibis, uint8_t n, uint8_t out[kIbiMaxSize]) {
  if (n > kMaxIbisPerPacket) n = kMaxIbisPerPacket;
  out[0] = batchSeq;
  out[1] = n;
  for (uint8_t i = 0; i < n; i++) {
    uint16_t v = scaleU16(ibis[i].ibiMs, 10);
    if (v > 0x7FFF) v = 0x7FFF;
    if (ibis[i].contiguous) v |= 0x8000;
    put16(&out[2 + 2 * i], v);
  }
  return 2 + 2 * n;
}

}  // namespace bandpacket
