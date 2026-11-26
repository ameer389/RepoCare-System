import '../data/repocare_band/repocare_band_protocol.dart';
import 'repocare_band_stress.dart';

// One reading the app should submit to POST /sensor-readings.
class BandReadingUpload {
  const BandReadingUpload({
    required this.readingType,
    required this.value,
    required this.unit,
    required this.recordedAt,
  });

  final String readingType;
  final double value;
  final String unit;
  final DateTime recordedAt;

  @override
  String toString() => '$readingType=$value $unit @ $recordedAt';
}

// Decides which live band values become stored readings, so the backend gets
// meaningful validated measurements instead of every 1 Hz notification.
//
// - Heart rate: band-validated value (PpgState VALID) with at least medium
//   HR confidence, no motion; at most one per [heartRateInterval].
// - SpO2 estimate: band-validated value, no motion; at most one per
//   [spo2Interval].
// - Wrist skin temperature: only once the band reports TempState VALID
//   (stable, not STABILIZING); at most one per [temperatureInterval].
// - Stress estimate: one score per stress check, the first stable (120 s
//   window) result, or the session's final result if it never became stable.
//
// recordedAt is the phone's receive time: the band has no wall clock.
// The backend still validates and assigns quality to everything.
class RepoCareBandUploadPolicy {
  RepoCareBandUploadPolicy({
    this.heartRateInterval = const Duration(minutes: 1),
    this.spo2Interval = const Duration(minutes: 1),
    this.temperatureInterval = const Duration(minutes: 5),
  });

  final Duration heartRateInterval;
  final Duration spo2Interval;
  final Duration temperatureInterval;

  DateTime? _lastHr;
  DateTime? _lastSpo2;
  DateTime? _lastTemp;
  bool _stressUploadedThisCheck = false;
  StressResult? _seenLastResult;

  List<BandReadingUpload> onMeasurement(
    BandMeasurement m,
    BandDiagnostics? diagnostics,
    DateTime now,
  ) {
    final uploads = <BandReadingUpload>[];
    final settled = m.ppgState == PpgState.valid && !m.motion;

    final hr = m.heartRateBpm;
    if (hr != null &&
        settled &&
        m.hrConfidence.index >= HrConfidence.medium.index &&
        _due(_lastHr, heartRateInterval, now)) {
      _lastHr = now;
      uploads.add(_reading('heartRate', hr, 'bpm', now));
    }

    final spo2 = m.spo2Percent;
    if (spo2 != null && settled && _due(_lastSpo2, spo2Interval, now)) {
      _lastSpo2 = now;
      uploads.add(_reading('spo2', spo2, 'percent', now));
    }

    final temp = m.skinTempC;
    if (temp != null &&
        diagnostics?.tempState == TempState.valid &&
        _due(_lastTemp, temperatureInterval, now)) {
      _lastTemp = now;
      uploads.add(_reading('bodyTemperature', temp, 'celsius', now));
    }
    return uploads;
  }

  BandReadingUpload? onStress(StressView view) {
    final result = view.result;
    if (view.state == StressState.available && result != null) {
      if (result.isFinal && !_stressUploadedThisCheck) {
        _stressUploadedThisCheck = true;
        _seenLastResult = view.lastResult;
        return _stress(result);
      }
      return null;
    }

    // The check ended. Upload its result if none was uploaded during it.
    final last = view.lastResult;
    BandReadingUpload? upload;
    if (last != null && !identical(last, _seenLastResult)) {
      if (!_stressUploadedThisCheck) upload = _stress(last);
      _stressUploadedThisCheck = false;
    }
    _seenLastResult = last;
    return upload;
  }

  // Sleep, disconnect or reconnect: start the intervals again.
  void reset() {
    _lastHr = null;
    _lastSpo2 = null;
    _lastTemp = null;
    _stressUploadedThisCheck = false;
    _seenLastResult = null;
  }

  static bool _due(DateTime? last, Duration interval, DateTime now) =>
      last == null || now.difference(last) >= interval;

  static BandReadingUpload _reading(
    String type,
    double value,
    String unit,
    DateTime now,
  ) => BandReadingUpload(
    readingType: type,
    value: value,
    unit: unit,
    recordedAt: now,
  );

  static BandReadingUpload _stress(StressResult result) => BandReadingUpload(
    readingType: 'stressLevel',
    value: result.score.toDouble(),
    unit: 'score',
    recordedAt: result.at,
  );
}
