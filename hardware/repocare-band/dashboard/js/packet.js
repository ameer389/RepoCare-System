// RepoCare Band V1 BLE payload decoders.
// Mirrors firmware/RepoCareBand/src/ble/BandPacket.h - see PROTOCOL.md (not frozen yet).

export const BAND = Object.freeze({
  name: 'RepoCare Band',
  serviceUuid: 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c001',
  measurementUuid: 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c002',
  diagnosticsUuid: 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c003',
  ibiUuid: 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c004',
  // Battery + standby (added in V1; absent on older firmware - always optional)
  controlUuid: 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c005',
  statusUuid: 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c006',
  batteryServiceUuid: 'battery_service',   // standard 0x180F
  batteryLevelUuid: 'battery_level',       // standard 0x2A19
});

export const MEASUREMENT_VERSION = 2;   // v2: steps removed, HR confidence + rhythm BPM added
export const DIAGNOSTICS_VERSION = 1;
export const MEASUREMENT_SIZE = 20;
export const DIAGNOSTICS_SIZE = 20;
export const DEVICE_STATUS_VERSION = 1;
export const DEVICE_STATUS_SIZE = 8;

/** Control characteristic (c005) commands, written as a single byte. */
export const POWER_COMMAND = Object.freeze({ SLEEP: 0x01, WAKE: 0x02 });

export const PPG_STATES = ['SENSOR_MISSING', 'NO_CONTACT', 'SETTLING', 'MEASURING', 'VALID'];
export const PPG_REASONS = [
  'OK', 'SENSOR_MISSING', 'NO_CONTACT', 'SETTLING', 'SAMPLE_LOSS',
  'MOTION', 'SATURATED', 'LOW_PERFUSION', 'INSUFFICIENT_BEATS', 'POOR_COVERAGE', 'RHYTHM_MISMATCH',
];
export const SPO2_REASONS = [
  'OK', 'NEEDS_VALID_HR', 'INSUFFICIENT_BEATS', 'LOW_CORRELATION', 'UNSTABLE_RATIO', 'OUT_OF_CURVE_RANGE',
];
export const HR_CONFIDENCE = ['NONE', 'LOW', 'MEDIUM', 'HIGH'];
export const TEMP_STATES = ['SENSOR_MISSING', 'OUT_OF_RANGE', 'STABILIZING', 'VALID', 'DEVICE_HEAT'];

const FLAG = { HR: 1, SPO2: 2, TEMP: 4, PRV: 16, PPG_PRESENT: 32, TEMP_PRESENT: 64, IMU_PRESENT: 128 };
const STATUS = { MOTION: 8, SESSION_ACTIVE: 16, MOTION_RESTARTED: 32, PRV_FINAL: 64, PRV_HELD: 128 };

const u24 = (v, o) => v.getUint8(o) | (v.getUint8(o + 1) << 8) | (v.getUint8(o + 2) << 16);

function checkHeader(view, size, expectedVersion, what) {
  if (view.byteLength < size) throw new Error(`${what} too short: ${view.byteLength} bytes (expected ${size})`);
  const version = view.getUint8(0);
  if (version !== expectedVersion) {
    throw new Error(`Unsupported ${what} version ${version} (expected ${expectedVersion}) - update firmware/dashboard`);
  }
  return version;
}

/**
 * Measurement characteristic (c002), version 2.
 * Invalid measurements are returned as `null` - never as a number.
 * @param {DataView} view
 */
export function decodeMeasurement(view) {
  const version = checkHeader(view, MEASUREMENT_SIZE, MEASUREMENT_VERSION, 'Packet');
  const flags = view.getUint8(1);
  const status = view.getUint8(2);
  const reasons = view.getUint8(17);
  const has = (bit) => (flags & bit) !== 0;
  const prvValid = has(FLAG.PRV);
  const rhythm = view.getUint16(11, true);

  return {
    version,
    // Fingertip session
    heartRateBpm: has(FLAG.HR) ? view.getUint16(4, true) / 10 : null,
    hrConfidence: HR_CONFIDENCE[view.getUint8(10)] ?? 'NONE',
    rhythmBpm: rhythm ? rhythm / 10 : null,
    spo2Percent: has(FLAG.SPO2) ? view.getUint16(6, true) / 10 : null,
    prvRmssdMs: prvValid ? view.getUint16(14, true) / 10 : null,
    prvFinal: prvValid && (status & STATUS.PRV_FINAL) !== 0,
    prvHeld: prvValid && (status & STATUS.PRV_HELD) !== 0,
    prvCoveragePct: view.getUint8(13),
    sessionSec: view.getUint8(16),
    sessionActive: (status & STATUS.SESSION_ACTIVE) !== 0,
    motionRestarted: (status & STATUS.MOTION_RESTARTED) !== 0,
    ppgState: PPG_STATES[status & 0x07] ?? 'SENSOR_MISSING',
    ppgReason: PPG_REASONS[reasons & 0x0f] ?? 'UNKNOWN',
    spo2Reason: SPO2_REASONS[reasons >> 4] ?? 'UNKNOWN',
    signalQuality: view.getUint8(3),
    // Continuous
    skinTempC: has(FLAG.TEMP) ? view.getInt16(8, true) / 100 : null,
    motion: (status & STATUS.MOTION) !== 0,
    // Hardware presence
    ppgPresent: has(FLAG.PPG_PRESENT),
    tempPresent: has(FLAG.TEMP_PRESENT),
    imuPresent: has(FLAG.IMU_PRESENT),
    sequence: view.getUint16(18, true),
  };
}

/** Diagnostics characteristic (c003): quality, identity and tuning data. */
export function decodeDiagnostics(view) {
  const version = checkHeader(view, DIAGNOSTICS_SIZE, DIAGNOSTICS_VERSION, 'Diagnostics');
  const r = view.getUint16(8, true);
  return {
    version,
    tempState: TEMP_STATES[view.getUint8(1)] ?? 'SENSOR_MISSING',
    uptimeSec: view.getUint32(2, true),
    bootId: view.getUint16(6, true),
    spo2Ratio: r ? r / 10000 : null,
    prvRejectedPct: view.getUint8(10),
    spo2CleanBeats: view.getUint8(11),
    irDc: u24(view, 12),
    perfusionPct: view.getUint16(15, true) / 1000,
    motionRmsG: view.getUint8(17) / 500,
    spo2CurveVersion: view.getUint8(18),
    spo2Correlation: view.getUint8(19) / 100,
  };
}

/** IBI stream (c004): accepted, clean inter-beat intervals. */
export function decodeIbis(view) {
  if (view.byteLength < 2) throw new Error('IBI packet too short');
  const n = view.getUint8(1);
  if (view.byteLength < 2 + 2 * n) throw new Error('IBI packet truncated');
  const ibis = [];
  for (let i = 0; i < n; i++) {
    const v = view.getUint16(2 + 2 * i, true);
    ibis.push({ ibiMs: (v & 0x7fff) / 10, contiguous: (v & 0x8000) !== 0 });
  }
  return { batchSequence: view.getUint8(0), ibis };
}

export function toHex(view) {
  return Array.from(new Uint8Array(view.buffer, view.byteOffset, view.byteLength))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join(' ');
}

/**
 * Device status (c006): power state and battery estimate.
 * The battery percentage is an ESTIMATE from LiPo voltage, not a fuel gauge.
 * Unavailable battery values are returned as `null`.
 */
export function decodeDeviceStatus(view) {
  const version = checkHeader(view, DEVICE_STATUS_SIZE, DEVICE_STATUS_VERSION, 'Device status');
  const flags = view.getUint8(2);
  const batteryAvailable = (flags & 1) !== 0;
  return {
    version,
    sleeping: view.getUint8(1) === 1,
    batteryAvailable,
    batteryPercent: batteryAvailable ? Math.min(100, view.getUint8(3)) : null,
    batteryVolts: batteryAvailable ? view.getUint16(4, true) / 1000 : null,
    charging: (flags & 2) !== 0,
    lastCommandRejected: (flags & 4) !== 0,
    commandCount: view.getUint8(6),
  };
}

/** Standard Battery Level (0x2A19): 0-100 %. */
export function decodeBatteryLevel(view) {
  if (view.byteLength < 1) throw new Error('Battery level too short');
  return Math.min(100, view.getUint8(0));
}
