import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decodeMeasurement, decodeDiagnostics, decodeIbis } from '../js/packet.js';
import { encodePacket, encodeDiagnostics, encodeIbis } from './helpers.mjs';

test('decodes a fully valid v2 measurement packet', () => {
  const m = decodeMeasurement(encodePacket({
    hr: 72.4, hrConfidence: 'HIGH', rhythm: 71.9, spo2: 97.6, temp: 33.25, rmssd: 41.3, prvFinal: true,
    coverage: 94, sessionSec: 125, quality: 88, sessionActive: true, seq: 513,
  }));
  assert.equal(m.version, 2);
  assert.equal(m.heartRateBpm, 72.4);
  assert.equal(m.hrConfidence, 'HIGH');
  assert.equal(m.rhythmBpm, 71.9);
  assert.equal(m.spo2Percent, 97.6);
  assert.equal(m.skinTempC, 33.25);
  assert.equal(m.prvRmssdMs, 41.3);
  assert.equal(m.prvFinal, true);
  assert.equal(m.prvHeld, false);
  assert.equal(m.prvCoveragePct, 94);
  assert.equal(m.sessionSec, 125);
  assert.equal(m.signalQuality, 88);
  assert.equal(m.ppgState, 'VALID');
  assert.equal(m.ppgReason, 'OK');
  assert.equal(m.sessionActive, true);
  assert.equal(m.sequence, 513);
  assert.equal('stepsSinceBoot' in m, false, 'steps are not a V1 metric');
});

test('invalid measurements decode as null, never as numbers', () => {
  const m = decodeMeasurement(encodePacket({
    ppgState: 'NO_CONTACT', ppgReason: 'NO_CONTACT', spo2Reason: 'NEEDS_VALID_HR', prvFinal: true,
  }));
  assert.equal(m.heartRateBpm, null);
  assert.equal(m.hrConfidence, 'NONE');
  assert.equal(m.rhythmBpm, null);
  assert.equal(m.spo2Percent, null);
  assert.equal(m.prvRmssdMs, null);
  assert.equal(m.prvFinal, false, 'final flag ignored when PRV is invalid');
  assert.equal(m.skinTempC, null);
  assert.equal(m.ppgState, 'NO_CONTACT');
  assert.equal(m.spo2Reason, 'NEEDS_VALID_HR');
});

test('decodes every reason code including RHYTHM_MISMATCH', () => {
  for (const reason of ['MOTION', 'LOW_PERFUSION', 'SATURATED', 'INSUFFICIENT_BEATS', 'SETTLING',
    'POOR_COVERAGE', 'SAMPLE_LOSS', 'RHYTHM_MISMATCH']) {
    assert.equal(decodeMeasurement(encodePacket({ ppgState: 'MEASURING', ppgReason: reason })).ppgReason, reason);
  }
  for (const reason of ['LOW_CORRELATION', 'UNSTABLE_RATIO', 'OUT_OF_CURVE_RANGE']) {
    assert.equal(decodeMeasurement(encodePacket({ spo2Reason: reason })).spo2Reason, reason);
  }
});

test('decodes status bits, presence flags, held PRV and negative temperature', () => {
  const m = decodeMeasurement(encodePacket({
    temp: -1.5, motion: true, motionRestarted: true, ppgPresent: false, imuPresent: false,
    ppgState: 'SENSOR_MISSING', ppgReason: 'SENSOR_MISSING', rmssd: 35, prvHeld: true,
  }));
  assert.equal(m.skinTempC, -1.5);
  assert.equal(m.motion, true);
  assert.equal(m.motionRestarted, true);
  assert.equal(m.ppgPresent, false);
  assert.equal(m.imuPresent, false);
  assert.equal(m.tempPresent, true);
  assert.equal(m.prvHeld, true);
});

test('decodes diagnostics', () => {
  const d = decodeDiagnostics(encodeDiagnostics({
    tempState: 'STABILIZING', uptimeSec: 86400 * 3, bootId: 0xbeef, ratio: 0.5123, rejectedPct: 4,
    cleanBeats: 7, irDc: 123456, pi: 1.234, motionRms: 0.03, curveVersion: 1, corr: 0.93,
  }));
  assert.equal(d.tempState, 'STABILIZING');
  assert.equal(d.uptimeSec, 259200);
  assert.equal(d.bootId, 0xbeef);
  assert.equal(d.spo2Ratio, 0.5123);
  assert.equal(d.prvRejectedPct, 4);
  assert.equal(d.spo2CleanBeats, 7);
  assert.equal(d.irDc, 123456);
  assert.equal(d.perfusionPct, 1.234);
  assert.equal(d.motionRmsG, 0.03);
  assert.equal(d.spo2Correlation, 0.93);
  assert.equal(decodeDiagnostics(encodeDiagnostics({ ratio: 0 })).spo2Ratio, null);
});

test('decodes the IBI stream with contiguity bits', () => {
  const p = decodeIbis(encodeIbis(42, [{ ibiMs: 812.3, contiguous: false }, { ibiMs: 805.7, contiguous: true }]));
  assert.equal(p.batchSequence, 42);
  assert.deepEqual(p.ibis, [{ ibiMs: 812.3, contiguous: false }, { ibiMs: 805.7, contiguous: true }]);
});

test('rejects short packets and wrong versions (v1 measurement from old firmware)', () => {
  assert.throws(() => decodeMeasurement(new DataView(new ArrayBuffer(10))), /too short/);
  assert.throws(() => decodeMeasurement(encodePacket({ version: 1 })), /version 1/);
  assert.throws(() => decodeDiagnostics(encodeDiagnostics({ version: 3 })), /version/);
  assert.throws(() => decodeIbis(new DataView(new Uint8Array([1, 3, 0, 0]).buffer)), /truncated/);
});

test('decodes device status (c006): power state and battery estimate', async () => {
  const { decodeDeviceStatus, decodeBatteryLevel } = await import('../js/packet.js');
  const { encodeDeviceStatus } = await import('./helpers.mjs');
  const s = decodeDeviceStatus(encodeDeviceStatus({ sleeping: true, percent: 84, mv: 4040, charging: true, commandCount: 3 }));
  assert.equal(s.sleeping, true);
  assert.equal(s.batteryPercent, 84);
  assert.equal(s.batteryVolts, 4.04);
  assert.equal(s.charging, true);
  assert.equal(s.commandCount, 3);
  assert.equal(s.lastCommandRejected, false);

  const none = decodeDeviceStatus(encodeDeviceStatus({ batteryAvailable: false }));
  assert.equal(none.sleeping, false);
  assert.equal(none.batteryPercent, null, 'unavailable battery is null, never a number');
  assert.equal(none.batteryVolts, null);

  assert.throws(() => decodeDeviceStatus(new DataView(new ArrayBuffer(4))), /too short/);
  assert.throws(() => decodeDeviceStatus(encodeDeviceStatus({ version: 9 })), /version/);
  assert.equal(decodeBatteryLevel(new DataView(Uint8Array.of(250).buffer)), 100, 'clamped to 100');
});
