import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_packet_encoder.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';
import 'package:mobile/features/devices/domain/repocare_band_stress.dart';

// Port of dashboard/test/stress.test.mjs from the RepoCare Band firmware
// repository: the app must score stress exactly like the band's dashboard.
BandMeasurement _pkt({
  bool sessionActive = false,
  int sessionSec = 0,
  double? hr,
  HrConfidence confidence = HrConfidence.high,
  double? rmssd,
  bool prvFinal = false,
  bool motion = false,
  bool motionRestarted = false,
  PpgState ppgState = PpgState.valid,
}) => BandMeasurement.decode(
  RepoCareBandPacketEncoder.measurement(
    sessionActive: sessionActive,
    sessionSec: sessionSec,
    heartRateBpm: hr,
    hrConfidence: hr == null ? HrConfidence.none : confidence,
    prvRmssdMs: rmssd,
    prvFinal: prvFinal,
    prvCoveragePct: 98,
    motion: motion,
    motionRestarted: motionRestarted,
    ppgState: ppgState,
    ppgReason: ppgState == PpgState.noContact
        ? PpgReason.noContact
        : PpgReason.ok,
  ),
);

BandMeasurement _noContact() => _pkt(ppgState: PpgState.noContact);

final _t0 = DateTime.utc(2026, 11, 27, 10);

StressView _session(
  StressTracker t,
  int seconds, {
  double rmssd = 45,
  double hr = 64,
  int offsetSec = 0,
  bool keepFinger = false,
}) {
  late StressView view;
  for (var s = 0; s <= seconds; s++) {
    view = t.update(
      _pkt(
        sessionActive: true,
        sessionSec: s,
        hr: hr,
        rmssd: s >= 60 ? rmssd : null,
        prvFinal: s >= 120,
      ),
      _t0.add(Duration(seconds: offsetSec + s)),
    );
  }
  if (!keepFinger) {
    t.update(_noContact(), _t0.add(Duration(seconds: offsetSec + seconds + 1)));
  }
  return view;
}

void main() {
  test(
    'no contact and not calibrated -> unavailable with calibration hint',
    () {
      final v = StressTracker().update(_noContact(), _t0);
      expect(v.state, StressState.unavailable);
      expect(v.message, StressMessage.notCalibrated);
    },
  );

  test('first session calibrates until a valid 120 s window, then saves', () {
    final t = StressTracker();
    expect(_session(t, 90, keepFinger: true).state, StressState.calibrating);
    expect(t.calibrated, isFalse);

    final v = _session(t, 125, rmssd: 48, hr: 62, keepFinger: true);
    expect(v.state, StressState.measuring);
    expect(v.message, StressMessage.calibrationSaved);
    expect(t.calibrated, isTrue);
    expect(t.baselineChanged, isTrue);
    expect(t.baseline!.rmssd, 48);
    expect(t.baseline!.hr!.round(), 62);
  });

  test(
    'hardware sequence: baseline at the first 120 s packet, stress 60 s later',
    () {
      final t = StressTracker();
      final states = <int, StressView>{};
      for (var s = 0; s <= 185; s++) {
        states[s] = t.update(
          _pkt(
            sessionActive: true,
            sessionSec: s,
            hr: 61.0 + (s % 9),
            confidence: s % 5 == 0 ? HrConfidence.medium : HrConfidence.high,
            rmssd: s < 60
                ? null
                : s < 120
                ? 36.0
                : s < 180
                ? 41.8
                : 40.5,
            prvFinal: s >= 120,
          ),
          _t0.add(Duration(seconds: s)),
        );
        if (s == 119) expect(t.calibrated, isFalse);
        if (s == 120) {
          expect(t.calibrated, isTrue);
          expect(t.baseline!.rmssd, 41.8);
          expect(t.baseline!.hrSamples, greaterThanOrEqualTo(100));
        }
      }
      expect(states[60]!.state, StressState.calibrating);
      expect(states[119]!.state, StressState.calibrating);
      expect(states[120]!.state, StressState.measuring);
      expect(states[179]!.state, StressState.measuring);
      expect(states[180]!.state, StressState.available);
      expect(states[185]!.result, isNotNull);

      // Reconnect: a new tracker with the stored baseline measures, then rates.
      final reloaded = StressTracker(baseline: t.baseline);
      expect(
        _session(
          reloaded,
          59,
          rmssd: 30,
          hr: 70,
          offsetSec: 1000,
          keepFinger: true,
        ).state,
        StressState.measuring,
      );
      final next = _session(
        StressTracker(baseline: t.baseline),
        65,
        rmssd: 30,
        hr: 70,
        offsetSec: 2000,
      );
      expect(next.state, StressState.available);
      expect(next.result!.level, StressLevel.moderate);
    },
  );

  test('a final window without valid HR samples creates no baseline', () {
    final t = StressTracker();
    for (var s = 0; s <= 130; s++) {
      t.update(
        _pkt(
          sessionActive: true,
          sessionSec: s,
          rmssd: s >= 60 ? 40 : null,
          prvFinal: s >= 120,
        ),
        _t0.add(Duration(seconds: s)),
      );
    }
    expect(t.calibrated, isFalse);
  });

  test('a session shorter than 120 s creates no baseline', () {
    final t = StressTracker();
    _session(t, 100);
    expect(t.calibrated, isFalse);
  });

  test('after calibration: measuring before 60 s, available from 60 s', () {
    final t = StressTracker();
    _session(t, 125);
    expect(
      _session(t, 30, offsetSec: 1000, keepFinger: true).state,
      StressState.measuring,
    );
    final v = _session(t, 65, offsetSec: 2000);
    expect(v.state, StressState.available);
    expect(v.result!.level, StressLevel.low);
    expect(t.lastResult!.level, StressLevel.low);
  });

  test('lower PRV and higher HR than baseline rate Moderate / High', () {
    final t = StressTracker();
    _session(t, 125, rmssd: 45, hr: 64);
    expect(
      _session(t, 65, rmssd: 32, hr: 68, offsetSec: 1000).result!.level,
      StressLevel.moderate,
    );
    expect(
      _session(t, 65, rmssd: 20, hr: 78, offsetSec: 2000).result!.level,
      StressLevel.high,
    );
  });

  test('movement makes stress unavailable, never a value', () {
    final t = StressTracker();
    _session(t, 125);
    final v = t.update(
      _pkt(sessionActive: true, motion: true, motionRestarted: true, hr: 70),
      _t0.add(const Duration(hours: 1)),
    );
    expect(v.state, StressState.unavailable);
    expect(v.message, StressMessage.movement);
    expect(v.result, isNull);
  });

  test('missing pulse sensor is reported', () {
    final m = BandMeasurement.decode(
      RepoCareBandPacketEncoder.measurement(ppgPresent: false),
    );
    expect(StressTracker().update(m, _t0).message, StressMessage.sensorMissing);
  });

  test('recalibrate clears the baseline', () {
    final t = StressTracker();
    _session(t, 125);
    t.recalibrate();
    expect(t.calibrated, isFalse);
    expect(
      _session(t, 30, offsetSec: 1000, keepFinger: true).state,
      StressState.calibrating,
    );
  });

  test('recalibrating during a check recalibrates instead of failing', () {
    final t = StressTracker();
    _session(t, 125);
    // A check is running (finger still on the sensor) when the user resets.
    _session(t, 30, offsetSec: 1000, keepFinger: true);
    t.recalibrate();
    late StressView v;
    for (var s = 31; s <= 160; s++) {
      v = t.update(
        _pkt(
          sessionActive: true,
          sessionSec: s,
          hr: 64,
          rmssd: 45,
          prvFinal: true,
        ),
        _t0.add(Duration(seconds: 1000 + s)),
      );
    }
    expect(v.result, isNull);
    expect(t.calibrated, isTrue); // the same still session became the baseline
  });

  test('an RMSSD of 0 is never scored', () {
    final t = StressTracker();
    _session(t, 125, rmssd: 0);
    expect(t.calibrated, isFalse);
    _session(t, 125); // valid calibration
    final v = _session(t, 65, rmssd: 0, offsetSec: 1000, keepFinger: true);
    expect(v.result, isNull);
    expect(v.state, StressState.measuring);
  });

  test('baseline survives a JSON round-trip', () {
    final baseline = StressBaseline(
      rmssd: 41.8,
      hr: 63.2,
      hrSamples: 120,
      durationSec: 120,
      at: _t0,
    );
    final copy = StressBaseline.fromJson(baseline.toJson())!;
    expect(copy.rmssd, 41.8);
    expect(copy.hr, 63.2);
    expect(copy.at, _t0);
    expect(StressBaseline.fromJson({'rmssd': 0}), isNull);
  });

  test('S = 0.7(-zR) + 0.3 zHR with heuristic thresholds', () {
    final base = StressBaseline(
      rmssd: 50,
      hr: 63,
      hrSamples: 10,
      durationSec: 120,
      at: _t0,
    );
    expect(stressIndex(50, 63, base), 0);
    expect(stressIndex(65, 60, base), lessThan(0));
    expect(stressIndex(25, 63, base), greaterThan(1.5));
    expect(stressIndex(50, 73, base), greaterThan(0.5));
    expect(classifyStress(0.49), StressLevel.low);
    expect(classifyStress(0.5), StressLevel.moderate);
    expect(classifyStress(1.49), StressLevel.moderate);
    expect(classifyStress(1.5), StressLevel.high);
    expect(scoreFromS(-1), 0);
    expect(scoreFromS(0.5), 50);
    expect(scoreFromS(2), 100);
  });
}
