// RepoCare Band V1 dashboard: Web Bluetooth link + UI.
// V1 user metrics: Heart Rate, SpO2 Estimate, Wrist Skin Temperature, Stress Estimate.
// Wall-clock timestamps and the stress baseline/classification are computed here -
// the band has no calendar clock. The IMU is used only as a motion gate.

import {
  BAND, POWER_COMMAND, decodeMeasurement, decodeDiagnostics, decodeIbis, decodeDeviceStatus,
  decodeBatteryLevel, toHex,
} from './packet.js';
import { StressTracker, StressState } from './stress.js';

const STALE_AFTER_MS = 5000;
const TEMP_DISPLAY_MS = 30000;   // review: UI update every 30-60 s
const WAKE_TIMEOUT_MS = 8000;     // after WAKE is confirmed, a live packet should follow within ~1 s
const STATUS_SYNC_MS = 3000;      // re-read the device status if a command ack does not arrive
const SLEEPING_TEXT = 'Band is sleeping - press Wake Band to resume measurements';

const PPG_STATE_TEXT = {
  SENSOR_MISSING: ['Sensor missing', 'bad'],
  NO_CONTACT: ['No contact', 'warn'],
  SETTLING: ['Settling', 'warn'],
  MEASURING: ['Measuring', 'warn'],
  VALID: ['Valid', 'ok'],
};
const PPG_REASON_TEXT = {
  OK: 'Signal passes quality checks',
  SENSOR_MISSING: 'Pulse sensor not detected - check Pulse 3+ wiring',
  NO_CONTACT: 'Place your fingertip on the sensor',
  SETTLING: 'Hold still - signal settling',
  SAMPLE_LOSS: 'Samples were lost - restarting the measurement window',
  MOTION: 'Movement detected - keep your hand still',
  SATURATED: 'Signal clipping - press more lightly or shield from light',
  LOW_PERFUSION: 'Weak pulse - adjust finger pressure or warm your finger',
  INSUFFICIENT_BEATS: 'Collecting beats...',
  POOR_COVERAGE: 'Too many missed or irregular beats - keep still',
  RHYTHM_MISMATCH: 'Beat detection disagrees with the pulse rhythm - keep still',
};
const HR_CONFIDENCE_TEXT = { HIGH: 'High confidence', MEDIUM: 'Medium confidence', LOW: 'Low confidence', NONE: '—' };
const SPO2_REASON_TEXT = {
  OK: 'Uncalibrated optical estimate',
  NEEDS_VALID_HR: 'Waiting for a valid pulse signal',
  INSUFFICIENT_BEATS: 'Collecting clean beats (needs 5)...',
  LOW_CORRELATION: 'Red/IR signals disagree - reposition finger',
  UNSTABLE_RATIO: 'Ratio not stable yet - keep still',
  OUT_OF_CURVE_RANGE: 'Result outside the reportable range - not shown',
};
const TEMP_STATE_TEXT = {
  SENSOR_MISSING: 'AS6221 not detected - check wiring',
  OUT_OF_RANGE: 'Outside wrist-skin range - is the band worn?',
  STABILIZING: 'Stabilizing after placement (several minutes)',
  VALID: 'Wrist skin surface (not core body temperature)',
  DEVICE_HEAT: 'Charging / device heat - reading not trustworthy',
};
const STRESS_LABEL = {
  [StressState.UNAVAILABLE]: 'Unavailable',
  [StressState.MEASURING]: 'Measuring',
  [StressState.CALIBRATING]: 'Calibrating',
  [StressState.AVAILABLE]: 'Available',
};

const $ = (id) => document.getElementById(id);

function safeStorage() {
  try {
    const k = '__repocare_probe__';
    localStorage.setItem(k, '1');
    localStorage.removeItem(k);
    return localStorage;
  } catch {
    return null;
  }
}

const storage = safeStorage();
const stress = new StressTracker(storage);

let device = null;
let measurementChar = null;
let userDisconnect = false;
let lastPacketAt = null;
let lastSequence = null;
let missedPackets = 0;
let diag = null;
let ibiCount = 0;
let tempShownAt = 0;
let tempShownState = null;

// Battery + standby. powerUi: null (unknown / old firmware), 'awake', 'sleeping',
// 'sleep-pending' (SLEEP sent), 'wake-pending' (WAKE sent), 'waking' (band awake,
// waiting for the first live packet). The band's status characteristic is the source
// of truth, so a page reload always picks up the real state.
let controlChar = null;
let statusChar = null;
let hasBatteryLevel = false;
let powerUi = null;
let wakingSince = 0;
let battery = null;          // { percent, volts, charging } or { percent: null } when unavailable
let lastCommandCount = null;
let statusSyncTimer = null;

// ------------------------------------------------------------------ connection

function setConnection(state, text) {
  const pill = $('connPill');
  pill.dataset.state = state;
  pill.textContent = text;
  const btn = $('connectBtn');
  btn.disabled = state === 'connecting';
  btn.textContent = isLinkUp(state) ? 'Disconnect' : device ? 'Reconnect' : 'Connect';
}

function isLinkUp(state = $('connPill').dataset.state) {
  return state === 'connected' || state === 'stale' || state === 'sleeping' || state === 'waking';
}

// Connection pill text for a live link, depending on the band's power state.
function showLinkState() {
  const name = device?.name ?? BAND.name;
  if (powerUi === 'sleeping' || powerUi === 'wake-pending') setConnection('sleeping', `Sleeping - ${name}`);
  else if (powerUi === 'waking') setConnection('waking', `Waking… - ${name}`);
  else setConnection('connected', `Connected - ${name}`);
}

function showError(message) {
  const el = $('errorBanner');
  el.hidden = !message;
  el.textContent = message ?? '';
}

async function subscribe(service, uuid, handler, optional) {
  try {
    const ch = await service.getCharacteristic(uuid);
    ch.addEventListener('characteristicvaluechanged', (e) => handler(e.target.value));
    await ch.startNotifications();
    return ch;
  } catch (err) {
    if (optional) return null;   // older firmware without this characteristic
    throw err;
  }
}

async function connect() {
  showError(null);
  try {
    if (!device) {
      device = await navigator.bluetooth.requestDevice({
        filters: [{ services: [BAND.serviceUuid] }, { name: BAND.name }],
        optionalServices: [BAND.serviceUuid, BAND.batteryServiceUuid],
      });
      device.addEventListener('gattserverdisconnected', onDisconnected);
    }
    setConnection('connecting', 'Connecting...');
    userDisconnect = false;
    const server = await device.gatt.connect();
    const service = await server.getPrimaryService(BAND.serviceUuid);
    lastSequence = null;
    missedPackets = 0;
    diag = null;

    const diagChar = await subscribe(service, BAND.diagnosticsUuid, onDiagnostics, true);
    if (diagChar) onDiagnostics(await diagChar.readValue());
    await subscribe(service, BAND.ibiUuid, onIbis, true);
    // Power state first, so a band that is already sleeping (e.g. after a page
    // reload) is never rendered as if its last measurement were live.
    await connectPowerAndBattery(server, service);
    measurementChar = await subscribe(service, BAND.measurementUuid, onMeasurement, false);
    showLinkState();
    onMeasurement(await measurementChar.readValue());
  } catch (err) {
    if (err?.name === 'NotFoundError') {
      setConnection('disconnected', 'Disconnected');   // user closed the chooser
      return;
    }
    console.error(err);
    showError(`Bluetooth error: ${err?.message ?? err}`);
    resetPowerAndBattery();
    renderPower();
    renderBattery();
    setConnection('disconnected', 'Disconnected');
  }
}

function disconnect() {
  userDisconnect = true;
  if (device?.gatt?.connected) device.gatt.disconnect();
}

// Battery + standby support is optional: older firmware has neither, and the
// dashboard keeps working exactly as before without them.
async function connectPowerAndBattery(server, service) {
  resetPowerAndBattery();
  try {
    controlChar = await service.getCharacteristic(BAND.controlUuid);
  } catch {
    controlChar = null;
  }
  statusChar = await subscribe(service, BAND.statusUuid, onDeviceStatus, true);
  if (statusChar) {
    try {
      onDeviceStatus(await statusChar.readValue());
    } catch (err) {
      console.warn('Device status read failed', err);
    }
  }
  if (!statusChar) {
    // No device-status characteristic: fall back to the standard Battery Level.
    try {
      const batteryService = await server.getPrimaryService(BAND.batteryServiceUuid);
      const levelChar = await subscribe(batteryService, BAND.batteryLevelUuid, onBatteryLevel, true);
      if (levelChar) {
        hasBatteryLevel = true;
        onBatteryLevel(await levelChar.readValue());
      }
    } catch {
      /* no Battery Service: battery stays hidden */
    }
  }
  if (controlChar && powerUi == null) powerUi = 'awake';   // control without status: assume awake
  renderPower();
  renderBattery();
}

function resetPowerAndBattery() {
  controlChar = null;
  statusChar = null;
  hasBatteryLevel = false;
  powerUi = null;
  wakingSince = 0;
  battery = null;
  lastCommandCount = null;
  clearTimeout(statusSyncTimer);
  statusSyncTimer = null;
  setInactive(false);
}

function onDisconnected() {
  measurementChar = null;
  resetPowerAndBattery();
  renderPower();
  renderBattery();
  stress.endSession();
  setConnection('disconnected', userDisconnect ? 'Disconnected' : 'Connection lost');
  renderEmpty(userDisconnect ? 'Disconnected' : 'Connection lost - press Reconnect');
}

// ------------------------------------------------------------------ data

function onDiagnostics(view) {
  try {
    diag = decodeDiagnostics(view);
  } catch (err) {
    showError(err.message);
    return;
  }
  $('dIrDc').textContent = diag.irDc.toLocaleString();
  $('dPi').textContent = `${diag.perfusionPct.toFixed(2)} %`;
  $('dR').textContent = diag.spo2Ratio != null ? diag.spo2Ratio.toFixed(4) : '—';
  $('dCorr').textContent = diag.spo2Correlation.toFixed(2);
  $('dBeats').textContent = `${diag.spo2CleanBeats} · curve v${diag.spo2CurveVersion}`;
  $('dMotion').textContent = `${diag.motionRmsG.toFixed(3)} g`;
  $('dBoot').textContent = `${diag.uptimeSec} s · 0x${diag.bootId.toString(16).padStart(4, '0')}`;
}

function onIbis(view) {
  try {
    ibiCount += decodeIbis(view).ibis.length;
    $('dIbis').textContent = String(ibiCount);
  } catch {
    /* ignore malformed batch */
  }
}

// ------------------------------------------------------------------ battery + standby

function onDeviceStatus(view) {
  let s;
  try {
    s = decodeDeviceStatus(view);
  } catch (err) {
    console.warn('Ignoring device status:', err.message);
    return;
  }
  battery = s.batteryAvailable
    ? { percent: s.batteryPercent, volts: s.batteryVolts, charging: s.charging }
    : { percent: null, volts: null, charging: s.charging };
  const acked = lastCommandCount != null && s.commandCount !== lastCommandCount;
  lastCommandCount = s.commandCount;
  if (acked) {
    clearTimeout(statusSyncTimer);
    statusSyncTimer = null;
    if (s.lastCommandRejected) showError('The band did not accept the command - try again');
  }

  // A periodic battery update can arrive between sending a command and its ack:
  // keep the pending state until the band acknowledges (command counter changes).
  if (s.sleeping) {
    if (powerUi !== 'sleeping' && !(powerUi === 'wake-pending' && !acked)) enterSleepingUi();
  } else if (!(powerUi === 'sleep-pending' && !acked)) {
    if (powerUi === 'sleeping' || powerUi === 'wake-pending') {
      powerUi = 'waking';                     // awake, but wait for a real packet
      wakingSince = Date.now();
    } else if (powerUi !== 'waking') {
      powerUi = 'awake';
    }
  }
  renderPower();
  renderBattery();
}

function onBatteryLevel(view) {
  try {
    battery = { percent: decodeBatteryLevel(view), volts: null, charging: false };
  } catch {
    battery = { percent: null, volts: null, charging: false };
  }
  renderBattery();
}

function enterSleepingUi() {
  powerUi = 'sleeping';
  stress.endSession();                       // the band ended its session too
  renderEmpty(SLEEPING_TEXT);                // never leave pre-sleep values on screen
  $('lastUpdate').textContent = 'Sleeping';
  delete $('lastUpdate').dataset.tone;
  $('lastUpdateHint').textContent = 'No measurements while the band sleeps';
}

async function sendPowerCommand(sleep) {
  if (!controlChar) return;
  showError(null);
  const previous = powerUi;
  const pending = sleep ? 'sleep-pending' : 'wake-pending';
  powerUi = pending;
  renderPower();
  try {
    const data = Uint8Array.of(sleep ? POWER_COMMAND.SLEEP : POWER_COMMAND.WAKE);
    if (typeof controlChar.writeValueWithResponse === 'function') await controlChar.writeValueWithResponse(data);
    else await controlChar.writeValue(data);
  } catch (err) {
    if (powerUi === pending) powerUi = previous;
    showError(`${sleep ? 'Sleep' : 'Wake'} command failed: ${err?.message ?? err}`);
    renderPower();
    return;
  }
  if (!statusChar) {                          // no acknowledgement channel
    if (sleep) enterSleepingUi();
    else {
      powerUi = 'waking';
      wakingSince = Date.now();
    }
    renderPower();
    return;
  }
  // The acknowledgement normally arrives as a status notification within ~0.1 s.
  if (powerUi === pending) statusSyncTimer = setTimeout(() => syncStatus(pending, previous), STATUS_SYNC_MS);
}

async function syncStatus(pending, previous) {
  statusSyncTimer = null;
  if (!statusChar || powerUi !== pending) return;
  try {
    onDeviceStatus(await statusChar.readValue());
  } catch (err) {
    console.warn('Device status read failed', err);
  }
  if (powerUi === pending) {
    powerUi = previous;
    showError('The band did not confirm the command - check the connection and try again');
    renderPower();
  }
}

function renderPower() {
  const btn = $('sleepBtn');
  btn.hidden = !controlChar || powerUi == null;
  const [label, enabled] = {
    awake: ['Sleep Band', true],
    'sleep-pending': ['Sleeping…', false],
    sleeping: ['Wake Band', true],
    'wake-pending': ['Waking…', false],
    waking: ['Waking…', false],
  }[powerUi] ?? ['Sleep Band', false];
  btn.textContent = label;
  btn.disabled = !enabled;
  setInactive(
    powerUi === 'sleeping' || powerUi === 'wake-pending' || powerUi === 'waking');
  const pill = $('connPill').dataset.state;
  if (isLinkUp(pill) && !(pill === 'stale' && powerUi === 'awake')) showLinkState();
}

// Dims the measurement areas while the band is not producing live data.
function setInactive(on) {
  document.body?.classList.toggle('band-inactive', on);
}

function renderBattery() {
  const pill = $('batteryPill');
  pill.hidden = battery == null || (!statusChar && !hasBatteryLevel);
  if (pill.hidden) return;
  if (battery.percent == null) {
    pill.textContent = 'Battery —';
    delete pill.dataset.tone;
    pill.title = 'Battery reading unavailable';
    return;
  }
  let text = `Battery ${battery.percent}%`;
  if (battery.volts != null) text += ` · ${battery.volts.toFixed(2)}V`;
  if (battery.charging) text += ' · charging';
  pill.textContent = text;
  pill.dataset.tone = battery.percent <= 5 ? 'bad' : battery.percent <= 15 ? 'warn' : 'ok';
  pill.title = 'Estimated from LiPo battery voltage - not a precise fuel gauge' +
    (battery.charging ? '. While charging the voltage, and so the estimate, reads high.' : '');
}

// ------------------------------------------------------------------ measurements

function onMeasurement(view) {
  let m;
  try {
    m = decodeMeasurement(view);
  } catch (err) {
    showError(err.message);
    return;
  }
  if (lastSequence === m.sequence) return;   // initial read + first notify can duplicate
  if (powerUi === 'sleeping' || powerUi === 'wake-pending') {
    lastSequence = m.sequence;               // standby: nothing is live, show nothing
    return;
  }
  if (powerUi === 'waking') {                // first real packet after Wake
    powerUi = 'awake';
    renderPower();
  }
  const now = Date.now();                    // timestamps come from this host, not the band
  if (lastSequence != null) {
    const gap = (m.sequence - lastSequence - 1 + 0x10000) & 0xffff;
    if (gap > 0 && gap < 1000) missedPackets += gap;
  }
  lastSequence = m.sequence;
  lastPacketAt = now;

  render(m, now);
  $('rawPacket').textContent = toHex(view);
  $('decodedPacket').textContent = JSON.stringify({ receivedAt: new Date(now).toISOString(), ...m, diagnostics: diag }, null, 2);
}

// ------------------------------------------------------------------ rendering

function setMetric(cardId, valueId, noteId, value, digits, note) {
  const card = $(cardId);
  card.classList.toggle('invalid', value == null);
  card.classList.remove('stale');
  $(valueId).textContent = value != null ? value.toFixed(digits) : '—';
  $(noteId).textContent = note;
}

function render(m, now) {
  // Fingertip PPG state
  const [stateText, tone] = PPG_STATE_TEXT[m.ppgState] ?? ['Unknown', 'warn'];
  const withQuality = m.ppgState === 'MEASURING' || m.ppgState === 'VALID';
  $('contactState').textContent = withQuality ? `${stateText} · ${m.signalQuality}%` : stateText;
  $('contactState').dataset.tone = tone;
  $('qualityBar').style.width = `${m.signalQuality}%`;
  $('contactReason').textContent = PPG_REASON_TEXT[m.ppgReason] ?? m.ppgReason;

  // Motion
  $('motionState').textContent = !m.imuPresent ? 'IMU missing' : m.motion ? 'Moving' : 'Still';
  $('motionState').dataset.tone = !m.imuPresent ? 'bad' : m.motion ? 'warn' : 'ok';
  $('motionHint').textContent = m.motionRestarted
    ? 'Session restarted because of movement'
    : 'Motion pauses fingertip measurements and stress';

  // Heart rate & SpO2 Estimate: only when quality gates pass
  setMetric('card-hr', 'hrValue', 'hrNote', m.heartRateBpm, 0,
    m.heartRateBpm != null ? 'Fingertip PPG · 10 s beat median' : PPG_REASON_TEXT[m.ppgReason]);
  $('hrConfidence').textContent = m.heartRateBpm != null ? HR_CONFIDENCE_TEXT[m.hrConfidence] : '—';
  setMetric('card-spo2', 'spo2Value', 'spo2Note', m.spo2Percent, 0, SPO2_REASON_TEXT[m.spo2Reason] ?? m.spo2Reason);
  $('dRhythm').textContent = m.rhythmBpm != null ? `${m.rhythmBpm.toFixed(1)} BPM · ${m.hrConfidence.toLowerCase()}` : '—';
  $('dPrvWindow').textContent = m.prvRmssdMs == null ? '—'
    : m.prvFinal ? '120 s (final)' : m.prvHeld ? 'last valid 60 s (held)' : 'rolling 60 s';

  renderTemperature(m, now);

  const view = stress.update(m, now);
  renderStress(view, m);
  renderLastUpdate();
}

function renderTemperature(m, now) {
  const state = diag?.tempState ?? (m.skinTempC != null ? 'VALID' : m.tempPresent ? 'OUT_OF_RANGE' : 'SENSOR_MISSING');
  const badge = { STABILIZING: 'Stabilizing', VALID: 'Stable', DEVICE_HEAT: 'Device heat' }[state] ?? 'Unavailable';
  $('tempBadge').textContent = badge;
  $('tempNote').textContent = TEMP_STATE_TEXT[state] ?? '';
  // Update the number every 30 s (or immediately when the state changes).
  const due = now - tempShownAt >= TEMP_DISPLAY_MS || state !== tempShownState;
  if (m.skinTempC == null) {
    setMetric('card-temp', 'tempValue', 'tempNote', null, 1, TEMP_STATE_TEXT[state] ?? 'Unavailable');
    tempShownState = state;
  } else if (due) {
    setMetric('card-temp', 'tempValue', 'tempNote', m.skinTempC, 1, TEMP_STATE_TEXT[state]);
    tempShownAt = now;
    tempShownState = state;
  } else {
    $('card-temp').classList.remove('stale');
  }
}

function renderStress(v, m) {
  $('card-stress').classList.remove('stale');
  $('card-stress').classList.toggle('invalid', v.state !== StressState.AVAILABLE);
  const badge = $('stressBadge');
  badge.dataset.state = v.state;
  badge.textContent = STRESS_LABEL[v.state];

  $('stressLevel').textContent = v.level ?? '—';
  $('stressLevel').dataset.level = v.level ?? '';
  $('stressScore').textContent = v.score != null ? `${v.score}/100` : '';
  const showPpgReason = v.state === StressState.MEASURING && m && m.ppgReason !== 'OK' && !m.motion;
  $('stressNote').textContent = showPpgReason ? `${v.message} (${PPG_REASON_TEXT[m.ppgReason]})` : v.message;

  const sec = v.sessionSec;
  $('stressProgress').style.width = `${Math.min(100, (sec / v.preferredSec) * 100)}%`;
  $('sessionTime').textContent = `${sec}${sec >= 255 ? '+' : ''} s / ${v.targetSec} s` +
    (v.targetSec < v.preferredSec ? ` (${v.preferredSec} s preferred)` : '');
  $('prvValue').textContent = v.rmssd != null ? `${v.rmssd.toFixed(1)} ms` : '—';
  $('prvCoverage').textContent = m?.sessionActive ? `${m.prvCoveragePct}% (needs 90%)` : '—';
  $('prvRejected').textContent = m?.sessionActive && diag ? `${diag.prvRejectedPct}% (max 10%)` : '—';
  const b = v.baseline;
  $('baselineInfo').textContent = b
    ? `RMSSD ${b.rmssd.toFixed(1)} ms · HR ${b.hr != null ? b.hr.toFixed(0) : '—'} BPM · ${new Date(b.at).toLocaleString()}`
    : 'Not calibrated (2 min still session needed)';
  renderStressDebug(v, m);
  const last = v.lastResult;
  $('lastStress').textContent = last
    ? `${last.level} (${last.score}) · RMSSD ${last.rmssd.toFixed(1)} ms · ${new Date(last.at).toLocaleTimeString()}`
    : '—';
}

// TEMPORARY: raw values entering the stress pipeline, for hardware debugging.
function renderStressDebug(v, m) {
  const d = v.debug;
  $('sdRmssd').textContent = m?.prvRmssdMs != null ? `${m.prvRmssdMs.toFixed(1)} ms` : '— (invalid)';
  $('sdFlags').textContent = m ? `${m.prvFinal} / ${m.prvHeld}` : '—';
  $('sdMotion').textContent = m ? `${m.motion}${m.motionRestarted ? ' (restarted)' : ''}` : '—';
  $('sdHr').textContent = m?.heartRateBpm != null ? `${m.heartRateBpm.toFixed(1)} BPM (${m.hrConfidence})` : '— (invalid)';
  $('sdPhase').textContent = d.phase;
  $('sdElapsed').textContent = `${d.phaseElapsedSec} s / ${d.bandSessionSec} s`;
  $('sdHrN').textContent = String(d.hrSamples);
  $('sdBaseline').textContent = `${d.baselineStored} / ${d.baselinePersisted}`;
}

function renderEmpty(reason) {
  for (const [card, value, note] of [
    ['card-hr', 'hrValue', 'hrNote'], ['card-spo2', 'spo2Value', 'spo2Note'],
    ['card-temp', 'tempValue', 'tempNote'],
  ]) {
    setMetric(card, value, note, null, 0, reason);
  }
  $('tempBadge').textContent = '—';
  $('hrConfidence').textContent = '—';
  tempShownAt = 0;
  tempShownState = null;
  $('contactState').textContent = '—';
  delete $('contactState').dataset.tone;
  $('qualityBar').style.width = '0%';
  $('contactReason').textContent = reason;
  $('motionState').textContent = '—';
  delete $('motionState').dataset.tone;
  renderStress(stress.idleView(reason), null);
}

function renderLastUpdate() {
  if (powerUi === 'sleeping' || powerUi === 'wake-pending') return;   // no packets expected
  if (powerUi === 'waking') {
    if (Date.now() - wakingSince < WAKE_TIMEOUT_MS) return;
    powerUi = 'awake';                       // fall back to the normal "no data" handling
    showError('The band confirmed Wake but has not sent measurements yet');
    renderPower();
  }
  if (lastPacketAt == null) return;
  const age = Date.now() - lastPacketAt;
  $('lastUpdate').textContent = new Date(lastPacketAt).toLocaleTimeString();
  const missed = missedPackets ? ` · ${missedPackets} missed` : '';
  $('lastUpdateHint').textContent = `${Math.round(age / 1000)} s ago${missed}`;
  const stale = measurementChar && age > STALE_AFTER_MS;
  $('lastUpdate').dataset.tone = stale ? 'warn' : 'ok';
  if (stale) {
    document.querySelectorAll('.card').forEach((c) => c.classList.add('stale'));
    setConnection('stale', 'Connected - no data');
  } else if (measurementChar && $('connPill').dataset.state === 'stale') {
    showLinkState();
  }
}

// ------------------------------------------------------------------ init

function init() {
  if (!('bluetooth' in navigator)) {
    $('unsupported').hidden = false;
    $('connectBtn').disabled = true;
  }
  $('connectBtn').addEventListener('click', () => {
    if (isLinkUp()) disconnect();
    else connect();
  });
  $('sleepBtn').addEventListener('click', () => {
    if (powerUi === 'awake') sendPowerCommand(true);
    else if (powerUi === 'sleeping') sendPowerCommand(false);
  });
  $('recalibrateBtn').addEventListener('click', () => {
    if (confirm('Clear the stored resting baseline? The next 2-minute still session recalibrates.')) {
      stress.recalibrate();
      // While connected the next packet (<= 1 s) re-renders with live session state.
      if (!measurementChar) renderStress(stress.idleView('Baseline cleared - calibration needed'), null);
    }
  });
  renderEmpty('Connect the band to begin');
  setInterval(renderLastUpdate, 1000);
}

init();
