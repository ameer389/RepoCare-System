import 'dart:math' as math;

import '../data/repocare_band/repocare_band_protocol.dart';

// Stress Estimate - EXPERIMENTAL, NON-MEDICAL, NOT VALIDATED.
//
// A physiological stress/arousal estimate relative to the user's OWN resting
// baseline, computed on the phone from the PRV (RMSSD) and HR the band
// publishes. A faithful port of hardware/repocare-band/dashboard/js/stress.js
// (hardware/repocare-band/PROTOCOL.md, "Done on the phone/app"):
//
//   zR  = (ln RMSSD - ln RMSSD_base) / 0.25
//   zHR = (HR - HR_base) / 5 BPM
//   S   = 0.7 * (-zR) + 0.3 * zHR
//   S < 0.5 Low, S < 1.5 Moderate, otherwise High (heuristic V1 thresholds).
//
// It is never a diagnosis. Motion is a gate only; skin temperature has no
// weight.

enum StressState { unavailable, measuring, calibrating, available }

enum StressLevel { low, moderate, high }

// Why the estimate is in its current state (localized by the UI).
enum StressMessage {
  sensorMissing,
  movement,
  notCalibrated,
  placeFingerForCheck,
  calibrating,
  calibratingWaitingHr,
  calibratingWaitingWindow,
  calibrationSaved,
  measuring,
  waitingCleanBeats,
  stableResult,
  preliminaryResult,
  bandSleeping,
  disconnected,
}

class StressConfig {
  const StressConfig({
    this.calibrationSec = 120,
    this.checkMinSec = 60,
    this.preferredSec = 120,
    this.minBaselineHrSamples = 10,
    this.lnRmssdScale = 0.25,
    this.hrScaleBpm = 5,
    this.prvWeight = 0.7,
    this.hrWeight = 0.3,
    this.moderateAt = 0.5,
    this.highAt = 1.5,
  });

  final int calibrationSec;
  final int checkMinSec;
  final int preferredSec;
  final int minBaselineHrSamples;
  final double lnRmssdScale;
  final double hrScaleBpm;
  final double prvWeight;
  final double hrWeight;
  final double moderateAt;
  final double highAt;
}

class StressBaseline {
  const StressBaseline({
    required this.rmssd,
    required this.hr,
    required this.hrSamples,
    required this.durationSec,
    required this.at,
  });

  final double rmssd;
  final double? hr;
  final int hrSamples;
  final int durationSec;
  final DateTime at;

  Map<String, Object?> toJson() => {
    'version': 1,
    'rmssd': rmssd,
    'hr': hr,
    'hrSamples': hrSamples,
    'durationSec': durationSec,
    'at': at.toUtc().toIso8601String(),
  };

  static StressBaseline? fromJson(Object? json) {
    if (json is! Map) return null;
    final rmssd = json['rmssd'];
    if (rmssd is! num || !rmssd.isFinite || rmssd <= 0) return null;
    final hr = json['hr'];
    return StressBaseline(
      rmssd: rmssd.toDouble(),
      hr: hr is num && hr.isFinite ? hr.toDouble() : null,
      hrSamples: (json['hrSamples'] as num?)?.toInt() ?? 0,
      durationSec: (json['durationSec'] as num?)?.toInt() ?? 0,
      at:
          DateTime.tryParse(json['at'] as String? ?? '') ??
          DateTime.fromMillisecondsSinceEpoch(0, isUtc: true),
    );
  }
}

class StressResult {
  const StressResult({
    required this.index,
    required this.level,
    required this.score,
    required this.rmssd,
    required this.hr,
    required this.isFinal,
    required this.at,
  });

  final double index;
  final StressLevel level;
  // Secondary 0-100 display value.
  final int score;
  final double rmssd;
  final double? hr;
  // From the band's 120 s window (stable) rather than the 60 s one.
  final bool isFinal;
  final DateTime at;
}

class StressView {
  const StressView({
    required this.state,
    required this.message,
    this.remainingSec,
    this.result,
    this.sessionSec = 0,
    this.targetSec = 120,
    this.baseline,
    this.lastResult,
    this.rmssd,
  });

  final StressState state;
  final StressMessage message;
  final int? remainingSec;
  final StressResult? result;
  final int sessionSec;
  final int targetSec;
  final StressBaseline? baseline;
  final StressResult? lastResult;
  final double? rmssd;
}

StressLevel classifyStress(
  double s, [
  StressConfig cfg = const StressConfig(),
]) {
  if (s < cfg.moderateAt) return StressLevel.low;
  if (s < cfg.highAt) return StressLevel.moderate;
  return StressLevel.high;
}

// S = -1 -> 0, S = 0.5 -> 50, S = 2 -> 100.
int scoreFromS(double s) => (((s + 1) / 3) * 100).clamp(0, 100).round();

double stressIndex(
  double rmssd,
  double? hr,
  StressBaseline baseline, [
  StressConfig cfg = const StressConfig(),
]) {
  final zR = (math.log(rmssd) - math.log(baseline.rmssd)) / cfg.lnRmssdScale;
  final baseHr = baseline.hr;
  final zHr = hr != null && hr.isFinite && baseHr != null
      ? (hr - baseHr) / cfg.hrScaleBpm
      : 0.0;
  return cfg.prvWeight * -zR + cfg.hrWeight * zHr;
}

enum _Phase { calibration, check }

class _Session {
  _Session(this.phase, int startSec) : sec = startSec, phaseStartSec = startSec;

  final _Phase phase;
  int sec;
  final int phaseStartSec;
  double? rmssd;
  bool isFinal = false;
  double hrSum = 0;
  int hrN = 0;
  bool savedNow = false;
}

class StressTracker {
  StressTracker({StressBaseline? baseline, this.cfg = const StressConfig()})
    // ignore: prefer_initializing_formals
    : _baseline = baseline;

  final StressConfig cfg;
  StressBaseline? _baseline;
  _Session? _session;
  StressResult? _lastResult;
  // Set when a new baseline must be persisted by the caller.
  bool baselineChanged = false;

  StressBaseline? get baseline => _baseline;
  bool get calibrated => _baseline != null;
  StressResult? get lastResult => _lastResult;

  StressView update(BandMeasurement m, DateTime now) {
    // Session boundaries: finger removed, or the band restarted the window.
    final current = _session;
    if (current != null && (!m.sessionActive || m.sessionSec < current.sec)) {
      _finishSession(now);
    }
    if (m.sessionActive && _session == null) {
      _session = _Session(calibrated ? _Phase.check : _Phase.calibration, 0);
    }

    if (!m.ppgPresent) {
      return _view(StressState.unavailable, StressMessage.sensorMissing);
    }
    if (m.motion || m.motionRestarted) {
      return _view(StressState.unavailable, StressMessage.movement);
    }
    final s = _session;
    if (s == null) {
      return _view(
        StressState.unavailable,
        calibrated
            ? StressMessage.placeFingerForCheck
            : StressMessage.notCalibrated,
      );
    }

    // Any valid HR sample counts (confidence need not be high).
    final hr = m.heartRateBpm;
    if (m.sessionSec > s.sec && hr != null) {
      s.hrSum += hr;
      s.hrN += 1;
    }
    s.sec = m.sessionSec;
    final elapsed = s.sec - s.phaseStartSec;

    if (s.phase == _Phase.calibration) {
      final rmssd = _usableRmssd(m.prvRmssdMs);
      if (rmssd != null) {
        s.rmssd = rmssd;
        s.isFinal = m.prvFinal;
      }
      final ready =
          elapsed >= cfg.calibrationSec && m.prvFinal && rmssd != null;
      if (ready && s.hrN >= cfg.minBaselineHrSamples) {
        _baseline = StressBaseline(
          rmssd: rmssd,
          hr: s.hrSum / s.hrN,
          hrSamples: s.hrN,
          durationSec: s.sec,
          at: now,
        );
        baselineChanged = true;
        // The same still session continues as a stress check from here.
        _session = _Session(_Phase.check, s.sec)..savedNow = true;
        return _view(
          StressState.measuring,
          StressMessage.calibrationSaved,
          remainingSec: cfg.checkMinSec,
        );
      }
      if (elapsed < cfg.calibrationSec) {
        return _view(
          StressState.calibrating,
          StressMessage.calibrating,
          remainingSec: cfg.calibrationSec - elapsed,
        );
      }
      return _view(
        StressState.calibrating,
        ready
            ? StressMessage.calibratingWaitingHr
            : StressMessage.calibratingWaitingWindow,
      );
    }

    // Stress check: only PRV published after >= 60 s of this check counts.
    final rmssd = _usableRmssd(m.prvRmssdMs);
    if (elapsed >= cfg.checkMinSec && rmssd != null) {
      s.rmssd = rmssd;
      s.isFinal = m.prvFinal;
    }
    if (elapsed < cfg.checkMinSec || s.rmssd == null) {
      return elapsed < cfg.checkMinSec
          ? _view(
              StressState.measuring,
              s.savedNow
                  ? StressMessage.calibrationSaved
                  : StressMessage.measuring,
              remainingSec: cfg.checkMinSec - elapsed,
            )
          : _view(StressState.measuring, StressMessage.waitingCleanBeats);
    }
    final result = _evaluate(s, now);
    return _view(
      StressState.available,
      s.isFinal ? StressMessage.stableResult : StressMessage.preliminaryResult,
      result: result,
    );
  }

  // Call when the link drops or the band sleeps so a check is not lost.
  void endSession(DateTime now) {
    if (_session != null) _finishSession(now);
  }

  StressView idleView(StressMessage message) =>
      _view(StressState.unavailable, message);

  // Clears the baseline; the next 2-minute still session recalibrates.
  // The running session is dropped too: a check in progress has no baseline
  // to compare against any more (stress.js keeps it and then dereferences the
  // null baseline). The next packet starts a fresh calibration session.
  void recalibrate() {
    _baseline = null;
    _session = null;
    _lastResult = null;
    baselineChanged = true;
  }

  // ln(RMSSD) is undefined at 0: a zero RMSSD (possible after the band's x10
  // rounding) is treated as unavailable rather than turned into a score.
  static double? _usableRmssd(double? rmssd) =>
      rmssd != null && rmssd > 0 ? rmssd : null;

  StressResult _evaluate(_Session s, DateTime now) {
    final hr = s.hrN > 0 ? s.hrSum / s.hrN : null;
    final index = stressIndex(s.rmssd!, hr, _baseline!, cfg);
    return StressResult(
      index: index,
      level: classifyStress(index, cfg),
      score: scoreFromS(index),
      rmssd: s.rmssd!,
      hr: hr,
      isFinal: s.isFinal,
      at: now,
    );
  }

  void _finishSession(DateTime now) {
    final s = _session;
    _session = null;
    if (s == null || s.phase != _Phase.check || !calibrated) return;
    if (s.rmssd == null || s.sec - s.phaseStartSec < cfg.checkMinSec) return;
    _lastResult = _evaluate(s, now);
  }

  StressView _view(
    StressState state,
    StressMessage message, {
    int? remainingSec,
    StressResult? result,
  }) {
    final s = _session;
    final elapsed = s == null ? 0 : s.sec - s.phaseStartSec;
    return StressView(
      state: state,
      message: message,
      remainingSec: remainingSec,
      result: result,
      sessionSec: elapsed,
      targetSec: s?.phase == _Phase.check || (s == null && calibrated)
          ? cfg.checkMinSec
          : cfg.calibrationSec,
      baseline: _baseline,
      lastResult: _lastResult,
      rmssd: s?.rmssd,
    );
  }
}
