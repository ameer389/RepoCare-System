// Test-only encoders mirroring firmware/RepoCareBand/src/ble/BandPacket.h.
// Kept in test/ on purpose: the dashboard itself has no way to produce readings.
import { PPG_STATES, PPG_REASONS, SPO2_REASONS, TEMP_STATES, HR_CONFIDENCE } from '../js/packet.js';

const put24 = (b, o, v) => { b.setUint8(o, v & 0xff); b.setUint8(o + 1, (v >> 8) & 0xff); b.setUint8(o + 2, (v >> 16) & 0xff); };

export function encodePacket(r = {}) {
  const b = new DataView(new ArrayBuffer(20));
  let flags = 0;
  if (r.hr != null) flags |= 1;
  if (r.spo2 != null) flags |= 2;
  if (r.temp != null) flags |= 4;
  if (r.rmssd != null) flags |= 16;
  if (r.ppgPresent ?? true) flags |= 32;
  if (r.tempPresent ?? true) flags |= 64;
  if (r.imuPresent ?? true) flags |= 128;

  let status = PPG_STATES.indexOf(r.ppgState ?? 'VALID');
  if (r.motion) status |= 8;
  if (r.sessionActive) status |= 16;
  if (r.motionRestarted) status |= 32;
  if (r.prvFinal) status |= 64;
  if (r.prvHeld) status |= 128;

  b.setUint8(0, r.version ?? 2);
  b.setUint8(1, flags);
  b.setUint8(2, status);
  b.setUint8(3, r.quality ?? 0);
  if (r.hr != null) b.setUint16(4, Math.round(r.hr * 10), true);
  if (r.spo2 != null) b.setUint16(6, Math.round(r.spo2 * 10), true);
  if (r.temp != null) b.setInt16(8, Math.round(r.temp * 100), true);
  b.setUint8(10, HR_CONFIDENCE.indexOf(r.hrConfidence ?? 'NONE'));
  if (r.rhythm != null) b.setUint16(11, Math.round(r.rhythm * 10), true);
  b.setUint8(13, r.coverage ?? 0);
  if (r.rmssd != null) b.setUint16(14, Math.round(r.rmssd * 10), true);
  b.setUint8(16, Math.min(255, r.sessionSec ?? 0));
  b.setUint8(17, PPG_REASONS.indexOf(r.ppgReason ?? 'OK') | (SPO2_REASONS.indexOf(r.spo2Reason ?? 'OK') << 4));
  b.setUint16(18, r.seq ?? 0, true);
  return b;
}

export function encodeDiagnostics(d = {}) {
  const b = new DataView(new ArrayBuffer(20));
  b.setUint8(0, d.version ?? 1);
  b.setUint8(1, TEMP_STATES.indexOf(d.tempState ?? 'VALID'));
  b.setUint32(2, d.uptimeSec ?? 0, true);
  b.setUint16(6, d.bootId ?? 0, true);
  b.setUint16(8, Math.round((d.ratio ?? 0) * 10000), true);
  b.setUint8(10, d.rejectedPct ?? 0);
  b.setUint8(11, d.cleanBeats ?? 0);
  put24(b, 12, d.irDc ?? 0);
  b.setUint16(15, Math.round((d.pi ?? 0) * 1000), true);
  b.setUint8(17, Math.round((d.motionRms ?? 0) * 500));
  b.setUint8(18, d.curveVersion ?? 1);
  b.setUint8(19, Math.round((d.corr ?? 0) * 100));
  return b;
}

export function encodeIbis(seq, ibis) {
  const b = new DataView(new ArrayBuffer(2 + 2 * ibis.length));
  b.setUint8(0, seq);
  b.setUint8(1, ibis.length);
  ibis.forEach(({ ibiMs, contiguous }, i) => {
    b.setUint16(2 + 2 * i, Math.round(ibiMs * 10) | (contiguous ? 0x8000 : 0), true);
  });
  return b;
}

export class MemoryStorage {
  #m = new Map();
  getItem(k) { return this.#m.has(k) ? this.#m.get(k) : null; }
  setItem(k, v) { this.#m.set(k, String(v)); }
  removeItem(k) { this.#m.delete(k); }
}

// Device status (c006) - mirrors bandpacket::encodeDeviceStatus.
export function encodeDeviceStatus(s = {}) {
  const b = new DataView(new ArrayBuffer(8));
  const available = s.batteryAvailable ?? true;
  b.setUint8(0, s.version ?? 1);
  b.setUint8(1, s.sleeping ? 1 : 0);
  b.setUint8(2, (available ? 1 : 0) | (s.charging ? 2 : 0) | (s.rejected ? 4 : 0));
  if (available) {
    b.setUint8(3, s.percent ?? 84);
    b.setUint16(4, s.mv ?? 4040, true);
  }
  b.setUint8(6, (s.commandCount ?? 0) & 0xff);
  return b;
}
