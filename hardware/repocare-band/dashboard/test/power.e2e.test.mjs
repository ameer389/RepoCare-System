// End-to-end: battery indicator and Sleep / Wake through the real js/app.js, against a
// fake band that behaves like the firmware. Tests run in order and share one page.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { installFakeDom, FakeBand, flush } from './fakeBand.mjs';
import { POWER_COMMAND } from '../js/packet.js';

const { el, body } = installFakeDom();
const band = new FakeBand();
const live = { ppgState: 'VALID', hr: 64, hrConfidence: 'HIGH', spo2: 98, temp: 33.1, quality: 95, sessionActive: true, sessionSec: 30 };

test('connects; battery estimate and Sleep Band appear next to the connection status', async () => {
  await import('../js/app.js');
  await el('connectBtn').fire('click');
  await flush();
  assert.equal(el('connPill').textContent, 'Connected - RepoCare Band');
  assert.equal(el('batteryPill').hidden, false);
  assert.equal(el('batteryPill').textContent, 'Battery 84% · 4.04V');
  assert.equal(el('batteryPill').dataset.tone, 'ok');
  assert.match(el('batteryPill').title, /estimate/i);
  assert.equal(el('sleepBtn').hidden, false);
  assert.equal(el('sleepBtn').textContent, 'Sleep Band');
  assert.equal(el('sleepBtn').disabled, false);

  band.sendMeasurement(live);
  assert.equal(el('hrValue').textContent, '64');
  assert.equal(el('spo2Value').textContent, '98');
});

test('battery: low tone, unavailable reading, charging hint', () => {
  band.sendBattery({ percent: 12, mv: 3660 });
  assert.equal(el('batteryPill').textContent, 'Battery 12% · 3.66V');
  assert.equal(el('batteryPill').dataset.tone, 'warn');
  band.sendBattery({ available: false });
  assert.equal(el('batteryPill').hidden, false);
  assert.equal(el('batteryPill').textContent, 'Battery —');
  band.sendBattery({ available: true, percent: 100, mv: 4190, charging: true });
  assert.equal(el('batteryPill').textContent, 'Battery 100% · 4.19V · charging');
  band.sendBattery({ percent: 84, mv: 4040, charging: false });
});

test('Sleep Band: sends SLEEP, shows Sleeping, clears live values', async () => {
  await el('sleepBtn').fire('click');
  assert.equal(el('sleepBtn').textContent, 'Sleeping…', 'pending while the command is in flight');
  await flush();
  assert.deepEqual(band.writes.at(-1), [POWER_COMMAND.SLEEP]);
  assert.equal(el('connPill').textContent, 'Sleeping - RepoCare Band');
  assert.equal(el('connPill').dataset.state, 'sleeping');
  assert.equal(el('sleepBtn').textContent, 'Wake Band');
  assert.equal(el('sleepBtn').disabled, false);
  assert.equal(el('hrValue').textContent, '—');
  assert.equal(el('spo2Value').textContent, '—');
  assert.equal(el('tempValue').textContent, '—');
  assert.match(el('hrNote').textContent, /sleeping/i);
  assert.equal(el('lastUpdate').textContent, 'Sleeping');
  assert.ok(body.classList.contains('band-inactive'), 'measurement areas marked inactive');
  assert.equal(el('errorBanner').hidden, true);
});

test('while sleeping, no packet is shown as live and the link is not reported stale', () => {
  band.sendMeasurement(live);   // must never happen with real firmware; still ignored
  assert.equal(el('hrValue').textContent, '—');
  assert.equal(el('connPill').textContent, 'Sleeping - RepoCare Band');
  band.sendBattery({ percent: 83, mv: 4030 });   // battery keeps updating in standby
  assert.equal(el('batteryPill').textContent, 'Battery 83% · 4.03V');
  assert.equal(el('sleepBtn').textContent, 'Wake Band');
});

test('Wake Band: sends WAKE, shows Waking… until the first real packet', async () => {
  await el('sleepBtn').fire('click');
  await flush();
  assert.deepEqual(band.writes.at(-1), [POWER_COMMAND.WAKE]);
  assert.equal(el('connPill').textContent, 'Waking… - RepoCare Band');
  assert.equal(el('sleepBtn').textContent, 'Waking…');
  assert.equal(el('sleepBtn').disabled, true);
  assert.equal(el('hrValue').textContent, '—', 'nothing shown before a real packet');
  assert.ok(body.classList.contains('band-inactive'));

  band.sendMeasurement({ ppgState: 'NO_CONTACT', ppgReason: 'NO_CONTACT', temp: null });
  assert.equal(el('connPill').textContent, 'Connected - RepoCare Band');
  assert.equal(el('sleepBtn').textContent, 'Sleep Band');
  assert.equal(el('contactState').textContent, 'No contact', 'normal contact flow after wake');
  assert.ok(!body.classList.contains('band-inactive'));
  band.sendMeasurement(live);
  assert.equal(el('hrValue').textContent, '64');
});

test('command failure leaves the state unchanged and reports it', async () => {
  band.failWrites = true;
  await el('sleepBtn').fire('click');
  await flush();
  band.failWrites = false;
  assert.equal(el('errorBanner').hidden, false);
  assert.match(el('errorBanner').textContent, /Sleep command failed/);
  assert.equal(el('sleepBtn').textContent, 'Sleep Band');
  assert.equal(el('sleepBtn').disabled, false);
  assert.equal(el('connPill').textContent, 'Connected - RepoCare Band');
  band.sendMeasurement(live);
  assert.equal(el('hrValue').textContent, '64', 'still live');
});

test('BLE disconnect while sleeping, then reconnect restores the real (sleeping) state', async () => {
  await el('sleepBtn').fire('click');
  await flush();
  assert.equal(el('sleepBtn').textContent, 'Wake Band');

  band.dropLink();
  assert.equal(el('connPill').textContent, 'Connection lost');
  assert.equal(el('sleepBtn').hidden, true);
  assert.equal(el('batteryPill').hidden, true, 'no stale battery value while disconnected');
  assert.ok(!body.classList.contains('band-inactive'));
  assert.equal(el('connectBtn').textContent, 'Reconnect');

  await el('connectBtn').fire('click');
  await flush();
  assert.equal(el('connPill').textContent, 'Sleeping - RepoCare Band');
  assert.equal(el('sleepBtn').textContent, 'Wake Band');
  assert.equal(el('hrValue').textContent, '—');
  assert.equal(el('batteryPill').hidden, false);

  await el('sleepBtn').fire('click');
  await flush();
  band.sendMeasurement(live);
  assert.equal(el('hrValue').textContent, '64');
  assert.equal(el('sleepBtn').textContent, 'Sleep Band');
});

test('an unacknowledged command times out and is reported', async () => {
  band.ackWrites = false;
  await el('sleepBtn').fire('click');
  await flush();
  assert.equal(el('sleepBtn').textContent, 'Sleeping…');
  await flush(3200);   // STATUS_SYNC_MS + margin
  band.ackWrites = true;
  assert.match(el('errorBanner').textContent, /did not confirm/);
  assert.equal(el('sleepBtn').textContent, 'Sleep Band');
  assert.equal(el('sleepBtn').disabled, false);
});

test('Disconnect button still works while the band sleeps', async () => {
  await el('sleepBtn').fire('click');
  await flush();
  assert.equal(el('connPill').dataset.state, 'sleeping');
  assert.equal(el('connectBtn').textContent, 'Disconnect');
  await el('connectBtn').fire('click');
  assert.equal(el('connPill').textContent, 'Disconnected');
});
