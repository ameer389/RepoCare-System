// Stress Estimate - EXPERIMENTAL, NON-MEDICAL, NOT VALIDATED.
// Estimated physiological stress relative to the user's OWN resting baseline,
// computed on the phone/web side from band-provided PRV (RMSSD) and HR.
//
// V1 prototype workflow
//   1. Calibration (once): fingertip on, sitting still, ~120 s of clean signal.
//      As soon as the band reports a valid 120 s-window RMSSD (final flag) in a
//      still session with valid HR samples, the provisional personal baseline is
//      stored: resting PRV (RMSSD) and the session's mean HR.
//   2. Stress check: the SAME session continues as a stress check from that moment
//      (or any later session starts as one). After >= 60 s of further clean, still
//      signal, the band's current PRV (rolling 60 s window, updated every 30 s;
//      120 s window from 120 s on) and the HR since the check started are compared
//      with the baseline.
//
// Normalisation against a single calibration session uses fixed, provisional
// within-person scales (there is no baseline spread to estimate yet):
//   zR  = (ln RMSSD - ln RMSSD_base) / LN_RMSSD_SCALE
//   zHR = (HR - HR_base) / HR_SCALE_BPM
//   S   = 0.7 * (-zR) + 0.3 * zHR
// HEURISTIC, NON-VALIDATED V1 THRESHOLDS: S < 0.5 Low, S < 1.5 Moderate, else High.
// No population RMSSD cut-offs are used. Skin temperature has weight 0.
// IMU motion is a gate only: moving -> stress unavailable (the band restarts the window).

export const StressState = Object.freeze({
  UNAVAILABLE: 'UNAVAILABLE',
  MEASURING: 'MEASURING',
  CALIBRATING: 'CALIBRATING',
  AVAILABLE: 'AVAILABLE',
});

export const STRESS_CONFIG = Object.freeze({
  calibrationSec: 120,
  checkMinSec: 60,
  preferredSec: 120,
  minBaselineHrSamples: 10, // valid HR packets (any confidence) needed for the baseline mean
  lnRmssdScale: 0.25,   // provisional within-person SD of ln(RMSSD) - not validated
  hrScaleBpm: 5,        // provisional within-person SD of resting HR - not validated
  prvWeight: 0.7,
  hrWeight: 0.3,
  moderateAt: 0.5,      // heuristic, non-validated
  highAt: 1.5,          // heuristic, non-validated
  storageKey: 'repocare.band.v1.stressBaseline.v3',
});

export function classifyStress(s, cfg = STRESS_CONFIG) {
  if (s < cfg.moderateAt) return 'Low';
  if (s < cfg.highAt) return 'Moderate';
  return 'High';
}

/** Secondary 0-100 display value: S = -1 -> 0, S = 0.5 -> 50, S = 2 -> 100. */
export function scoreFromS(s) {
  return Math.round(Math.min(100, Math.max(0, ((s + 1) / 3) * 100)));
}

/** S for one measurement against the personal baseline {rmssd, hr}. */
export function stressIndex(rmssd, hr, baseline, cfg = STRESS_CONFIG) {
  const zR = (Math.log(rmssd) - Math.log(baseline.rmssd)) / cfg.lnRmssdScale;
  const zHR = Number.isFinite(hr) && Number.isFinite(baseline.hr) ? (hr - baseline.hr) / cfg.hrScaleBpm : 0;
  return cfg.prvWeight * -zR + cfg.hrWeight * zHR;
}

export class StressTracker {
  /** @param {Storage|null} storage  localStorage-like object, or null for in-memory only */
  constructor(storage = null, cfg = STRESS_CONFIG) {
    this.cfg = cfg;
    this.storage = storage;
    this.baseline = this.#load();   // { version, rmssd, hr, hrSamples, at } | null
    this.persisted = this.baseline != null;   // false if the last save to storage failed
    // { phase: 'calibration'|'check', sec, phaseStartSec, rmssd, final, hrSum, hrN, savedNow }
    this.session = null;
    this.lastResult = null;         // last finished stress check
  }

  get calibrated() { return this.baseline != null; }

  /**
   * Feed one decoded measurement packet.
   * @param {ReturnType<import('./packet.js').decodeMeasurement>} m
   * @param {number} now  host wall-clock ms (the band has no clock)
   */
  update(m, now = Date.now()) {
    // Session boundaries: finger removed, or the band restarted the window (motion).
    if (this.session && (!m.sessionActive || m.sessionSec < this.session.sec)) this.#finishSession(now);
    if (m.sessionActive && !this.session) this.session = this.#newPhase(this.calibrated ? 'check' : 'calibration', 0);

    if (!m.ppgPresent) return this.#view(StressState.UNAVAILABLE, 'Pulse sensor not detected');
    if (m.motion || m.motionRestarted) {
      return this.#view(StressState.UNAVAILABLE, 'Movement detected - stress unavailable. Keep still; the window restarts.');
    }
    if (!this.session) {
      return this.#view(StressState.UNAVAILABLE, this.calibrated
        ? 'Place fingertip on the sensor and keep still for a 60 s stress check'
        : 'Not calibrated - place fingertip on the sensor and sit still for 2 minutes');
    }

    const s = this.session;
    // Any valid HR sample counts (HR confidence is not required to be High).
    if (m.sessionSec > s.sec && m.heartRateBpm != null) {
      s.hrSum += m.heartRateBpm;
      s.hrN += 1;
    }
    s.sec = m.sessionSec;
    const elapsed = s.sec - s.phaseStartSec;

    // ---- 1. Calibration ----------------------------------------------------
    if (s.phase === 'calibration') {
      if (m.prvRmssdMs != null) {
        s.rmssd = m.prvRmssdMs;
        s.final = m.prvFinal;
      }
      const ready = elapsed >= this.cfg.calibrationSec && m.prvFinal && m.prvRmssdMs != null;
      if (ready && s.hrN >= this.cfg.minBaselineHrSamples) {
        this.baseline = {
          version: 1, rmssd: m.prvRmssdMs, hr: s.hrSum / s.hrN, hrSamples: s.hrN,
          durationSec: s.sec, at: now,
        };
        this.#save();
        // The same still session continues as a stress check from here.
        this.session = this.#newPhase('check', s.sec);
        this.session.savedNow = true;
        return this.#view(StressState.MEASURING,
          `Calibration saved. Keep still ${this.cfg.checkMinSec} s more for a first stress estimate ` +
          '(or remove your finger and measure later).');
      }
      return this.#view(StressState.CALIBRATING,
        elapsed < this.cfg.calibrationSec
          ? `Calibrating - sit still, ${this.cfg.calibrationSec - elapsed} s remaining`
          : ready ? 'Calibrating - waiting for valid HR samples'
            : 'Calibrating - waiting for a clean 120 s window (keep still)');
    }

    // ---- 2. Stress check ---------------------------------------------------
    // Only PRV published after >= 60 s of this check counts. For a check that
    // continues a calibration session this is the band's re-evaluation at +60 s.
    if (elapsed >= this.cfg.checkMinSec && m.prvRmssdMs != null) {
      s.rmssd = m.prvRmssdMs;
      s.final = m.prvFinal;
    }
    if (elapsed < this.cfg.checkMinSec || s.rmssd == null) {
      const prefix = s.savedNow ? 'Calibration saved. ' : '';
      return this.#view(StressState.MEASURING, elapsed < this.cfg.checkMinSec
        ? `${prefix}Measuring - keep still, ${this.cfg.checkMinSec - elapsed} s remaining`
        : 'Measuring - waiting for clean beats (coverage >= 90 %)');
    }
    const result = this.#evaluate(s, now);
    return this.#view(StressState.AVAILABLE, s.final
      ? 'Stable result (120 s window)'
      : 'Preliminary (60 s window, updates every 30 s) - keep still for 120 s', result);
  }

  #newPhase(phase, startSec) {
    return { phase, sec: startSec, phaseStartSec: startSec, rmssd: null, final: false, hrSum: 0, hrN: 0, savedNow: false };
  }

  /** Call when the BLE link drops so an in-progress check is not lost. */
  endSession(now = Date.now()) {
    if (this.session) this.#finishSession(now);
  }

  /** Read-only view for when no packet is available (does not touch the session). */
  idleView(message) {
    return this.#view(StressState.UNAVAILABLE, message);
  }

  /** Clears the baseline; the next 2-minute still session recalibrates. */
  recalibrate() {
    this.baseline = null;
    this.lastResult = null;
    this.#save();
  }

  #evaluate(s, now) {
    const hr = s.hrN ? s.hrSum / s.hrN : null;
    const S = stressIndex(s.rmssd, hr, this.baseline, this.cfg);
    return { index: S, level: classifyStress(S, this.cfg), score: scoreFromS(S), rmssd: s.rmssd, hr, final: s.final, at: now };
  }

  #finishSession(now) {
    const s = this.session;
    this.session = null;
    if (!s || s.phase !== 'check' || !this.calibrated) return;
    if (s.rmssd == null || s.sec - s.phaseStartSec < this.cfg.checkMinSec) return;   // too short / never valid
    this.lastResult = this.#evaluate(s, now);
  }

  #view(state, message, result = null) {
    const s = this.session;
    const elapsed = s ? s.sec - s.phaseStartSec : 0;
    return {
      state,
      message,
      level: result?.level ?? null,
      score: result?.score ?? null,
      index: result?.index ?? null,
      rmssd: s?.rmssd ?? null,
      sessionSec: elapsed,
      targetSec: s?.phase === 'check' || (!s && this.calibrated) ? this.cfg.checkMinSec : this.cfg.calibrationSec,
      preferredSec: this.cfg.preferredSec,
      baseline: this.baseline,
      lastResult: this.lastResult,
      // Temporary pipeline diagnostics (see dashboard "Stress pipeline debug").
      debug: {
        phase: s?.phase ?? 'none',
        bandSessionSec: s?.sec ?? 0,
        phaseElapsedSec: elapsed,
        hrSamples: s?.hrN ?? 0,
        baselineStored: this.calibrated,
        baselinePersisted: this.persisted,
      },
    };
  }

  #load() {
    try {
      const b = JSON.parse(this.storage?.getItem(this.cfg.storageKey) ?? 'null');
      return b && Number.isFinite(b.rmssd) && b.rmssd > 0 ? b : null;
    } catch {
      return null;
    }
  }

  #save() {
    try {
      if (!this.storage) throw new Error('no storage');
      if (this.baseline) this.storage.setItem(this.cfg.storageKey, JSON.stringify(this.baseline));
      else this.storage.removeItem(this.cfg.storageKey);
      this.persisted = this.baseline != null;
    } catch {
      this.persisted = false;   // baseline kept in memory only - surfaced in the UI
    }
  }
}
