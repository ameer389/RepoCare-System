import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_packet_encoder.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_repository.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_transport.dart';

// Vectors follow PROTOCOL.md / BandPacket.h in hardware/repocare-band, and
// mirror hardware/repocare-band/dashboard/test/packet.test.mjs.
void main() {
  group('measurement (c002, v2)', () {
    test('decodes a hand-encoded fully valid packet byte for byte', () {
      // HR 72.4, SpO2 97.6, temp 33.25, HIGH, rhythm 71.9, coverage 94,
      // RMSSD 41.3 (final), session 125 s, quality 88, VALID, active, seq 513.
      const bytes = [
        0x02, 0xF7, 0x54, 0x58, 0xD4, 0x02, 0xD0, 0x03, 0xFD, 0x0C, //
        0x03, 0xCF, 0x02, 0x5E, 0x9D, 0x01, 0x7D, 0x00, 0x01, 0x02,
      ];
      final m = BandMeasurement.decode(bytes);

      expect(m.version, 2);
      expect(m.heartRateBpm, 72.4);
      expect(m.hrConfidence, HrConfidence.high);
      expect(m.rhythmBpm, 71.9);
      expect(m.spo2Percent, 97.6);
      expect(m.skinTempC, 33.25);
      expect(m.prvRmssdMs, 41.3);
      expect(m.prvFinal, isTrue);
      expect(m.prvHeld, isFalse);
      expect(m.prvCoveragePct, 94);
      expect(m.sessionSec, 125);
      expect(m.signalQuality, 88);
      expect(m.ppgState, PpgState.valid);
      expect(m.ppgReason, PpgReason.ok);
      expect(m.spo2Reason, Spo2Reason.ok);
      expect(m.sessionActive, isTrue);
      expect(m.motion, isFalse);
      expect(m.ppgPresent && m.tempPresent && m.imuPresent, isTrue);
      expect(m.sequence, 513);
    });

    test('the demo/test encoder matches the hand-encoded vector', () {
      final bytes = RepoCareBandPacketEncoder.measurement(
        heartRateBpm: 72.4,
        hrConfidence: HrConfidence.high,
        rhythmBpm: 71.9,
        spo2Percent: 97.6,
        skinTempC: 33.25,
        prvRmssdMs: 41.3,
        prvFinal: true,
        prvCoveragePct: 94,
        sessionSec: 125,
        sessionActive: true,
        ppgState: PpgState.valid,
        ppgReason: PpgReason.ok,
        spo2Reason: Spo2Reason.ok,
        signalQuality: 88,
        sequence: 513,
      );
      expect(bytes, [
        0x02, 0xF7, 0x54, 0x58, 0xD4, 0x02, 0xD0, 0x03, 0xFD, 0x0C, //
        0x03, 0xCF, 0x02, 0x5E, 0x9D, 0x01, 0x7D, 0x00, 0x01, 0x02,
      ]);
    });

    test('values whose flag bit is 0 decode as unavailable, never 0', () {
      // Flags only report the sensors present; all value fields are 0.
      final bytes = List<int>.filled(20, 0)
        ..[0] = 2
        ..[1] = 0xE0
        ..[2] =
            0x41 // NO_CONTACT + PRV-final bit without PRV valid
        ..[17] = 0x12; // NO_CONTACT / NEEDS_VALID_HR
      final m = BandMeasurement.decode(bytes);

      expect(m.heartRateBpm, isNull);
      expect(m.spo2Percent, isNull);
      expect(m.skinTempC, isNull);
      expect(m.prvRmssdMs, isNull);
      expect(m.rhythmBpm, isNull);
      expect(m.hrConfidence, HrConfidence.none);
      expect(m.prvFinal, isFalse, reason: 'final flag ignored without PRV');
      expect(m.ppgState, PpgState.noContact);
      expect(m.ppgReason, PpgReason.noContact);
      expect(m.spo2Reason, Spo2Reason.needsValidHr);
      expect(m.hasAnyValue, isFalse);
    });

    test(
      'decodes status flags, presence bits, held PRV and negative temperature',
      () {
        final m = BandMeasurement.decode(
          RepoCareBandPacketEncoder.measurement(
            skinTempC: -1.5,
            motion: true,
            motionRestarted: true,
            ppgPresent: false,
            imuPresent: false,
            ppgState: PpgState.sensorMissing,
            ppgReason: PpgReason.sensorMissing,
            prvRmssdMs: 35,
            prvHeld: true,
          ),
        );
        expect(m.skinTempC, -1.5);
        expect(m.motion, isTrue);
        expect(m.motionRestarted, isTrue);
        expect(m.ppgPresent, isFalse);
        expect(m.imuPresent, isFalse);
        expect(m.tempPresent, isTrue);
        expect(m.prvHeld, isTrue);
        expect(m.ppgState, PpgState.sensorMissing);
      },
    );

    test('decodes every PPG and SpO2 reason code', () {
      for (final reason in PpgReason.values.where(
        (r) => r != PpgReason.unknown,
      )) {
        final m = BandMeasurement.decode(
          RepoCareBandPacketEncoder.measurement(
            ppgState: PpgState.measuring,
            ppgReason: reason,
          ),
        );
        expect(m.ppgReason, reason);
      }
      for (final reason in Spo2Reason.values.where(
        (r) => r != Spo2Reason.unknown,
      )) {
        expect(
          BandMeasurement.decode(
            RepoCareBandPacketEncoder.measurement(spo2Reason: reason),
          ).spo2Reason,
          reason,
        );
      }
    });

    test('rejects a short packet', () {
      expect(
        () => BandMeasurement.decode(List<int>.filled(10, 0)..[0] = 2),
        throwsA(
          isA<BandProtocolException>()
              .having((e) => e.kind, 'kind', BandProtocolErrorKind.tooShort)
              .having((e) => e.length, 'length', 10),
        ),
      );
    });

    test('rejects an unsupported version (v1 packets from old firmware)', () {
      expect(
        () => BandMeasurement.decode(
          RepoCareBandPacketEncoder.measurement(version: 1),
        ),
        throwsA(
          isA<BandProtocolException>()
              .having(
                (e) => e.kind,
                'kind',
                BandProtocolErrorKind.unsupportedVersion,
              )
              .having((e) => e.version, 'version', 1)
              .having((e) => e.expectedVersion, 'expected', 2),
        ),
      );
    });

    test('the repository surfaces bad payloads as protocol errors', () {
      final event = RepoCareBandConnection.decode(
        BandChannel.measurement,
        RepoCareBandPacketEncoder.measurement(version: 3),
      );
      expect(event, isA<BandProtocolErrorEvent>());
    });
  });

  group('diagnostics (c003)', () {
    test('decodes all fields', () {
      final d = BandDiagnostics.decode(
        RepoCareBandPacketEncoder.diagnostics(
          tempState: TempState.stabilizing,
          uptimeSec: 86400 * 3,
          bootId: 0xBEEF,
          spo2Ratio: 0.5123,
          prvRejectedPct: 4,
          spo2CleanBeats: 7,
          irDc: 123456,
          perfusionPct: 1.234,
          motionRmsG: 0.03,
          spo2Correlation: 0.93,
        ),
      );
      expect(d.tempState, TempState.stabilizing);
      expect(d.uptimeSec, 259200);
      expect(d.bootId, 0xBEEF);
      expect(d.spo2Ratio, 0.5123);
      expect(d.prvRejectedPct, 4);
      expect(d.spo2CleanBeats, 7);
      expect(d.irDc, 123456);
      expect(d.perfusionPct, 1.234);
      expect(d.motionRmsG, 0.03);
      expect(d.spo2Correlation, 0.93);
    });

    test('a zero SpO2 ratio is unavailable; wrong version is rejected', () {
      expect(
        BandDiagnostics.decode(
          RepoCareBandPacketEncoder.diagnostics(),
        ).spo2Ratio,
        isNull,
      );
      expect(
        () => BandDiagnostics.decode(
          RepoCareBandPacketEncoder.diagnostics(version: 3),
        ),
        throwsA(isA<BandProtocolException>()),
      );
    });
  });

  group('device status (c006) and battery', () {
    test('decodes power state, battery estimate, charging and the counter', () {
      final s = BandDeviceStatus.decode(
        RepoCareBandPacketEncoder.deviceStatus(
          sleeping: true,
          batteryPercent: 84,
          batteryMv: 4040,
          charging: true,
          commandCount: 3,
        ),
      );
      expect(s.sleeping, isTrue);
      expect(s.batteryAvailable, isTrue);
      expect(s.batteryPercent, 84);
      expect(s.batteryVolts, 4.04);
      expect(s.charging, isTrue);
      expect(s.lastCommandRejected, isFalse);
      expect(s.commandCount, 3);
    });

    test('unavailable battery is null, never 0 %', () {
      // Byte layout: version 1, awake, flags 0 (no battery), 0 %, 0 mV.
      final s = BandDeviceStatus.decode(const [1, 0, 0, 0, 0, 0, 5, 0]);
      expect(s.sleeping, isFalse);
      expect(s.batteryAvailable, isFalse);
      expect(s.batteryPercent, isNull);
      expect(s.batteryVolts, isNull);
      expect(s.commandCount, 5);
    });

    test('decodes the rejected-command flag', () {
      final s = BandDeviceStatus.decode(const [
        1,
        0,
        0x05,
        50,
        0x6C,
        0x0E,
        9,
        0,
      ]);
      expect(s.lastCommandRejected, isTrue);
      expect(s.batteryPercent, 50);
      expect(s.batteryVolts, 3.692);
    });

    test('rejects short and wrong-version status payloads', () {
      expect(
        () => BandDeviceStatus.decode(const [1, 0, 0, 0]),
        throwsA(
          isA<BandProtocolException>().having(
            (e) => e.kind,
            'kind',
            BandProtocolErrorKind.tooShort,
          ),
        ),
      );
      expect(
        () => BandDeviceStatus.decode(const [9, 0, 0, 0, 0, 0, 0, 0]),
        throwsA(
          isA<BandProtocolException>().having(
            (e) => e.kind,
            'kind',
            BandProtocolErrorKind.unsupportedVersion,
          ),
        ),
      );
    });

    test('standard Battery Level is clamped to 100', () {
      expect(decodeBatteryLevel(const [84]), 84);
      expect(decodeBatteryLevel(const [250]), 100);
      expect(
        () => decodeBatteryLevel(const []),
        throwsA(isA<BandProtocolException>()),
      );
    });
  });

  group('IBI stream (c004)', () {
    test('decodes intervals and contiguity bits', () {
      final batch = BandIbiBatch.decode(
        RepoCareBandPacketEncoder.ibis(42, const [
          BandIbi(ibiMs: 812.3, contiguous: false),
          BandIbi(ibiMs: 805.7, contiguous: true),
        ]),
      );
      expect(batch.batchSequence, 42);
      expect(batch.ibis.map((i) => (i.ibiMs, i.contiguous)), [
        (812.3, false),
        (805.7, true),
      ]);
    });

    test('rejects a truncated batch', () {
      expect(
        () => BandIbiBatch.decode(const [1, 3, 0, 0]),
        throwsA(
          isA<BandProtocolException>().having(
            (e) => e.kind,
            'kind',
            BandProtocolErrorKind.truncated,
          ),
        ),
      );
    });
  });

  group('control (c005)', () {
    test('sleep and wake are the single compact bytes 0x01 and 0x02', () {
      expect(BandPowerCommand.sleep.encode(), [0x01]);
      expect(BandPowerCommand.wake.encode(), [0x02]);
    });

    test('identifiers match the firmware', () {
      expect(RepoCareBandUuids.deviceName, 'RepoCare Band');
      expect(RepoCareBandUuids.service, 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c001');
      expect(RepoCareBandUuids.measurement, endsWith('c002'));
      expect(RepoCareBandUuids.diagnostics, endsWith('c003'));
      expect(RepoCareBandUuids.ibi, endsWith('c004'));
      expect(RepoCareBandUuids.control, endsWith('c005'));
      expect(RepoCareBandUuids.deviceStatus, endsWith('c006'));
      expect(RepoCareBandUuids.batteryService, '180f');
      expect(RepoCareBandUuids.batteryLevel, '2a19');
    });
  });
}
