// A fresh page (reload) connecting to a band that is already sleeping must show the
// band's real state from the device-status characteristic, not local page state.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { installFakeDom, FakeBand, flush } from './fakeBand.mjs';
import { encodePacket } from './helpers.mjs';

const { el, body } = installFakeDom();
// Worst case: the measurement characteristic still holds a live-looking value.
const band = new FakeBand({
  sleeping: true,
  measurementValue: encodePacket({ ppgState: 'VALID', hr: 71, spo2: 97, temp: 33.4, seq: 900 }),
});

test('page reload while the band sleeps shows Sleeping and no stale values', async () => {
  await import('../js/app.js');
  await el('connectBtn').fire('click');
  await flush();
  assert.equal(el('connPill').textContent, 'Sleeping - RepoCare Band');
  assert.equal(el('sleepBtn').textContent, 'Wake Band');
  assert.equal(el('hrValue').textContent, '—');
  assert.equal(el('spo2Value').textContent, '—');
  assert.equal(el('tempValue').textContent, '—');
  assert.ok(body.classList.contains('band-inactive'));
  assert.equal(el('batteryPill').textContent, 'Battery 84% · 4.04V');

  await el('sleepBtn').fire('click');
  await flush();
  assert.equal(el('sleepBtn').textContent, 'Waking…');
  band.sendMeasurement({ ppgState: 'SETTLING', ppgReason: 'SETTLING', sessionActive: true });
  assert.equal(el('contactState').textContent, 'Settling');
  assert.equal(el('sleepBtn').textContent, 'Sleep Band');
});
