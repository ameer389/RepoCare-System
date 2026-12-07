// Older firmware: no control (c005), no device status (c006), maybe no Battery Service.
// The dashboard must keep working exactly as before and simply hide the new controls.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { installFakeDom, FakeBand, flush } from './fakeBand.mjs';

const { el } = installFakeDom();
const band = new FakeBand({ hasPower: false, hasBatteryService: false });

test('firmware without battery/control characteristics: no crash, controls hidden', async () => {
  await import('../js/app.js');
  await el('connectBtn').fire('click');
  await flush();
  assert.equal(el('connPill').textContent, 'Connected - RepoCare Band');
  assert.equal(el('errorBanner').hidden, true, 'absent characteristics are not an error');
  assert.equal(el('sleepBtn').hidden, true);
  assert.equal(el('batteryPill').hidden, true);
  band.sendMeasurement({ ppgState: 'VALID', hr: 66, hrConfidence: 'HIGH', quality: 90 });
  assert.equal(el('hrValue').textContent, '66');
  await el('connectBtn').fire('click');   // disconnect
});

test('firmware with only the standard Battery Service: percentage shown, no Sleep control', async () => {
  band.hasBatteryService = true;
  band.battery.percent = 77;
  await el('connectBtn').fire('click');
  await flush();
  assert.equal(el('batteryPill').hidden, false);
  assert.equal(el('batteryPill').textContent, 'Battery 77%');
  assert.equal(el('sleepBtn').hidden, true);
  assert.equal(el('errorBanner').hidden, true);
});
