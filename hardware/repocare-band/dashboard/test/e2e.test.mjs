// End-to-end: firmware-format BLE notifications -> real js/app.js (fake DOM + fake
// Web Bluetooth) -> stress UI. Replays the hardware calibration sequence.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { encodePacket, encodeDiagnostics, MemoryStorage } from './helpers.mjs';
import { BAND } from '../js/packet.js';

// ---- fake DOM
const els = new Map();
const el = (id) => {
  if (!els.has(id)) {
    const listeners = {};
    els.set(id, {
      id, textContent: '', hidden: false, disabled: false, dataset: {}, style: {},
      classList: { add() {}, remove() {}, toggle() {} },
      addEventListener(t, f) { listeners[t] = f; },
      fire(t) { return listeners[t]?.(); },
    });
  }
  return els.get(id);
};
globalThis.document = { getElementById: el, querySelectorAll: () => [] };
globalThis.localStorage = new MemoryStorage();
globalThis.confirm = () => true;
globalThis.setInterval = () => 0;

// ---- fake Web Bluetooth device exposing the three characteristics
const notify = {};
const characteristic = (uuid) => ({
  addEventListener(_t, f) { notify[uuid] = f; },
  async startNotifications() {},
  async readValue() {
    return uuid === BAND.diagnosticsUuid
      ? encodeDiagnostics({ tempState: 'STABILIZING' })
      : encodePacket({ ppgState: 'NO_CONTACT', ppgReason: 'NO_CONTACT', seq: 0 });
  },
});
const device = {
  name: BAND.name,
  addEventListener() {},
  gatt: {
    connected: true,
    disconnect() {},
    async connect() {
      return { async getPrimaryService() { return { async getCharacteristic(u) { return characteristic(u); } }; } };
    },
  },
};
Object.defineProperty(globalThis, 'navigator', {
  value: { bluetooth: { requestDevice: async () => device } }, configurable: true,
});

test('hardware calibration sequence reaches Stress through the real dashboard', async () => {
  await import('../js/app.js');
  await el('connectBtn').fire('click');
  await new Promise((r) => setTimeout(r, 10));
  assert.ok(notify[BAND.measurementUuid], 'subscribed to measurement notifications');

  const send = (r) => notify[BAND.measurementUuid]({ target: { value: encodePacket(r) } });
  let seq = 1;
  for (let i = 0; i < 4; i++) send({ ppgState: 'SETTLING', ppgReason: 'SETTLING', sessionActive: true, sessionSec: 0, seq: seq++ });

  const seen = {};
  for (let s = 0; s <= 181; s++) {
    send({
      ppgState: 'VALID', hr: 64, hrConfidence: s % 6 ? 'HIGH' : 'MEDIUM', quality: 96, sessionActive: true,
      sessionSec: s, coverage: 100, rmssd: s < 60 ? null : s < 120 ? 36.0 : 41.8, prvFinal: s >= 120, seq: seq++,
    });
    seen[s] = { badge: el('stressBadge').textContent, flags: el('sdFlags').textContent, stored: el('sdBaseline').textContent };
  }

  assert.equal(seen[90].badge, 'Calibrating');
  assert.equal(seen[90].flags, 'false / false');
  assert.equal(seen[120].flags, 'true / false', 'final 120 s flag reaches the dashboard');
  assert.equal(seen[120].stored, 'true / true', 'baseline stored and persisted at 120 s');
  assert.equal(seen[120].badge, 'Measuring', 'no longer Calibrating after the baseline is saved');
  assert.equal(seen[181].badge, 'Available');
  assert.ok(['Low', 'Moderate', 'High'].includes(el('stressLevel').textContent));
  assert.ok(localStorage.getItem('repocare.band.v1.stressBaseline.v3'));
});
