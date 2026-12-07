import { test } from 'node:test';
import assert from 'node:assert/strict';
import { decodeMeasurement } from '../js/packet.js';
import { StressTracker, StressState, stressIndex, classifyStress, scoreFromS } from '../js/stress.js';
import { encodePacket, MemoryStorage } from './helpers.mjs';

const pkt = (r) => decodeMeasurement(encodePacket(r));
const noContact = () => pkt({ ppgState: 'NO_CONTACT', ppgReason: 'NO_CONTACT' });

/**
 * One still fingertip session as the band reports it: RMSSD from 60 s (rolling
 * 60 s window), final 120 s-window flag from 120 s on.
 */
function runSession(t, seconds, { rmssd = 45, hr = 64, t0 = 0, keepFinger = false } = {}) {
  let view;
  for (let s = 0; s <= seconds; s++) {
    view = t.update(pkt({
      sessionActive: true, sessionSec: s, hr, coverage: 98,
      rmssd: s >= 60 ? rmssd : null, prvFinal: s >= 120,
    }), t0 + s * 1000);
  }
  if (!keepFinger) t.update(noContact(), t0 + (seconds + 1) * 1000);
  return view;
}

test('no contact and not calibrated -> UNAVAILABLE with calibration hint', () => {
  const v = new StressTracker().update(noContact(), 0);
  assert.equal(v.state, StressState.UNAVAILABLE);
  assert.match(v.message, /Not calibrated/);
});

test('first session is CALIBRATING until a 120 s window is valid, then saves the baseline', () => {
  const storage = new MemoryStorage();
  const t = new StressTracker(storage);
  assert.equal(runSession(t, 90, { keepFinger: true }).state, StressState.CALIBRATING);
  assert.equal(t.calibrated, false);
  const v = runSession(t, 125, { rmssd: 48, hr: 62, keepFinger: true });
  assert.equal(v.state, StressState.MEASURING, 'leaves Calibrating once the baseline is saved');
  assert.match(v.message, /Calibration saved/);
  assert.equal(t.calibrated, true);
  assert.equal(t.baseline.rmssd, 48);
  assert.equal(Math.round(t.baseline.hr), 62);
  assert.equal(new StressTracker(storage).calibrated, true, 'baseline persists');
});

// Exact sequence observed on hardware: valid HR (mixed confidence), still,
// RMSSD=36.0[60s], continued clean session, RMSSD=41.8[120s] final, stays final.
test('hardware sequence: baseline saved at the first [120s] packet, same session then yields stress', () => {
  const storage = new MemoryStorage();
  const t = new StressTracker(storage);
  let seq = 1;
  const at = (s) => 1_700_000_000_000 + s * 1000;
  for (let i = 0; i < 4; i++) {
    t.update(pkt({ ppgState: 'SETTLING', ppgReason: 'SETTLING', sessionActive: true, sessionSec: 0, seq: seq++ }), at(i - 4));
  }
  const states = {};
  for (let s = 0; s <= 185; s++) {
    const v = t.update(pkt({
      ppgState: 'VALID', hr: 61 + (s % 9), hrConfidence: s % 5 ? 'HIGH' : 'MEDIUM', quality: 95,
      sessionActive: true, sessionSec: s, coverage: 100, temp: null,   // skin temp NOT valid
      rmssd: s < 60 ? null : s < 120 ? 36.0 : s < 180 ? 41.8 : 40.5, prvFinal: s >= 120, seq: seq++,
    }), at(s));
    states[s] = v;
    if (s === 119) assert.equal(t.calibrated, false, 'no baseline before the final 120 s window');
    if (s === 120) {
      assert.equal(t.calibrated, true, 'baseline saved immediately at the first [120s] packet');
      assert.equal(t.baseline.rmssd, 41.8);
      assert.ok(t.baseline.hrSamples >= 100);
      assert.ok(storage.getItem('repocare.band.v1.stressBaseline.v3'), 'persisted under the v3 key');
    }
  }
  assert.equal(states[60].state, StressState.CALIBRATING);
  assert.equal(states[119].state, StressState.CALIBRATING);
  assert.equal(states[120].state, StressState.MEASURING);
  assert.equal(states[179].state, StressState.MEASURING);
  assert.equal(states[180].state, StressState.AVAILABLE, 'stress after 60 s more of the same session');
  assert.ok(['Low', 'Moderate', 'High'].includes(states[185].level));

  // Page refresh / reconnect: a new tracker instance keeps the baseline.
  const reloaded = new StressTracker(storage);
  assert.equal(reloaded.calibrated, true);
  assert.equal(reloaded.baseline.rmssd, 41.8);

  // Next separate session: MEASURING, then a stress level at 60 s.
  assert.equal(runSession(reloaded, 59, { rmssd: 30, hr: 70, t0: at(1000), keepFinger: true }).state, StressState.MEASURING);
  const next = runSession(new StressTracker(storage), 65, { rmssd: 30, hr: 70, t0: at(2000) });
  assert.equal(next.state, StressState.AVAILABLE);
  assert.equal(next.level, 'Moderate');
});

test('final 120 s window without valid HR samples does not create a baseline', () => {
  const t = new StressTracker();
  for (let s = 0; s <= 130; s++) {
    t.update(pkt({ sessionActive: true, sessionSec: s, rmssd: s >= 60 ? 40 : null, prvFinal: s >= 120 }), s * 1000);
  }
  assert.equal(t.calibrated, false);
});

test('calibration session shorter than 120 s does not create a baseline', () => {
  const t = new StressTracker();
  runSession(t, 100);
  assert.equal(t.calibrated, false);
});

test('after calibration: MEASURING before 60 s, AVAILABLE from 60 s', () => {
  const t = new StressTracker();
  runSession(t, 125, { rmssd: 45, hr: 64 });                      // calibration
  const v30 = runSession(t, 30, { t0: 1e6, keepFinger: true });
  assert.equal(v30.state, StressState.MEASURING);
  const v = runSession(t, 65, { rmssd: 45, hr: 64, t0: 2e6 });   // same as baseline
  assert.equal(v.state, StressState.AVAILABLE);
  assert.equal(v.level, 'Low');
  assert.equal(t.lastResult.level, 'Low');
});

test('lower PRV and higher HR than baseline produce Moderate / High (not biased to Low)', () => {
  const t = new StressTracker();
  runSession(t, 125, { rmssd: 45, hr: 64 });
  assert.equal(runSession(t, 65, { rmssd: 32, hr: 68, t0: 1e6 }).level, 'Moderate');
  assert.equal(runSession(t, 65, { rmssd: 20, hr: 78, t0: 2e6 }).level, 'High');
});

test('movement -> UNAVAILABLE, never a stress value', () => {
  const t = new StressTracker();
  runSession(t, 125);
  const v = t.update(pkt({ sessionActive: true, sessionSec: 0, motion: true, motionRestarted: true, hr: 70 }), 5e6);
  assert.equal(v.state, StressState.UNAVAILABLE);
  assert.equal(v.level, null);
});

test('recalibrate clears the baseline', () => {
  const t = new StressTracker(new MemoryStorage());
  runSession(t, 125);
  t.recalibrate();
  assert.equal(t.calibrated, false);
  assert.equal(t.update(noContact(), 9e5).debug.baselineStored, false);
  assert.equal(runSession(t, 30, { t0: 1e6, keepFinger: true }).state, StressState.CALIBRATING);
});

test('S = 0.7(-zR) + 0.3 zHR against a single calibration, heuristic thresholds', () => {
  const base = { rmssd: 50, hr: 63 };
  assert.equal(stressIndex(50, 63, base), 0);
  assert.ok(stressIndex(65, 60, base) < 0);
  assert.ok(stressIndex(25, 63, base) > 1.5, 'halved PRV alone is High');
  assert.ok(stressIndex(50, 73, base) > 0.5, 'HR +10 BPM alone is at least Moderate');
  assert.equal(classifyStress(0.49), 'Low');
  assert.equal(classifyStress(0.5), 'Moderate');
  assert.equal(classifyStress(1.49), 'Moderate');
  assert.equal(classifyStress(1.5), 'High');
  assert.equal(scoreFromS(-1), 0);
  assert.equal(scoreFromS(0.5), 50);
  assert.equal(scoreFromS(2), 100);
});
