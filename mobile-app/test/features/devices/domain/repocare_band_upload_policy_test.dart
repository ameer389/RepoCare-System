import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_packet_encoder.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';
import 'package:mobile/features/devices/domain/repocare_band_stress.dart';
import 'package:mobile/features/devices/domain/repocare_band_upload_policy.dart';

import '../repocare_band_fakes.dart';

BandMeasurement _m(List<int> bytes) => BandMeasurement.decode(bytes);

BandDiagnostics _diag(TempState state) => BandDiagnostics.decode(
  RepoCareBandPacketEncoder.diagnostics(tempState: state),
);

void main() {
  final t0 = DateTime.utc(2026, 11, 27, 10);

  test('maps live values to the backend reading types and units', () {
    final uploads = RepoCareBandUploadPolicy().onMeasurement(
      _m(validPacket(sequence: 1, hr: 79, spo2: 98.5, temp: 32.4)),
      _diag(TempState.valid),
      t0,
    );
    expect(uploads.map((u) => (u.readingType, u.value, u.unit)), [
      ('heartRate', 79.0, 'bpm'),
      ('spo2', 98.5, 'percent'),
      ('bodyTemperature', 32.4, 'celsius'),
    ]);
    expect(uploads.every((u) => u.recordedAt == t0), isTrue);
  });

  test('does not upload every 1 Hz notification', () {
    final policy = RepoCareBandUploadPolicy();
    var count = 0;
    for (var s = 0; s < 120; s++) {
      count += policy
          .onMeasurement(
            _m(validPacket(sequence: s)),
            _diag(TempState.valid),
            t0.add(Duration(seconds: s)),
          )
          .length;
    }
    // 2 minutes: HR and SpO2 at 0 s and 60 s, temperature once.
    expect(count, 5);
  });

  test('skips unsettled, moving, low-confidence and stabilizing values', () {
    final policy = RepoCareBandUploadPolicy();
    final settling = _m(
      RepoCareBandPacketEncoder.measurement(
        heartRateBpm: 80,
        hrConfidence: HrConfidence.high,
        ppgState: PpgState.measuring,
        skinTempC: 31,
      ),
    );
    expect(
      policy.onMeasurement(settling, _diag(TempState.stabilizing), t0),
      isEmpty,
    );
    expect(
      policy.onMeasurement(
        _m(validPacket(sequence: 2, motion: true, temp: null)),
        null,
        t0,
      ),
      isEmpty,
    );
    final low = policy.onMeasurement(
      _m(validPacket(sequence: 3, confidence: HrConfidence.low, temp: null)),
      null,
      t0,
    );
    expect(low.map((u) => u.readingType), ['spo2']);
  });

  test('uploads one stress score per check: the first stable result', () {
    final policy = RepoCareBandUploadPolicy();
    final result = StressResult(
      index: 0.2,
      level: StressLevel.low,
      score: 40,
      rmssd: 44,
      hr: 64,
      isFinal: true,
      at: t0,
    );
    final view = StressView(
      state: StressState.available,
      message: StressMessage.stableResult,
      result: result,
    );
    final upload = policy.onStress(view)!;
    expect(
      (upload.readingType, upload.value, upload.unit),
      ('stressLevel', 40.0, 'score'),
    );
    expect(
      policy.onStress(view),
      isNull,
      reason: 'same check, already uploaded',
    );

    // The check ends: its final result was already uploaded.
    expect(
      policy.onStress(
        StressView(
          state: StressState.unavailable,
          message: StressMessage.placeFingerForCheck,
          lastResult: result,
        ),
      ),
      isNull,
    );
  });

  test('a check that never became stable uploads its final result once', () {
    final policy = RepoCareBandUploadPolicy();
    final preliminary = StressResult(
      index: 1,
      level: StressLevel.moderate,
      score: 67,
      rmssd: 30,
      hr: 70,
      isFinal: false,
      at: t0,
    );
    expect(
      policy.onStress(
        StressView(
          state: StressState.available,
          message: StressMessage.preliminaryResult,
          result: preliminary,
        ),
      ),
      isNull,
    );
    final ended = StressView(
      state: StressState.unavailable,
      message: StressMessage.placeFingerForCheck,
      lastResult: preliminary,
    );
    expect(policy.onStress(ended)?.value, 67);
    expect(policy.onStress(ended), isNull);
  });
}
