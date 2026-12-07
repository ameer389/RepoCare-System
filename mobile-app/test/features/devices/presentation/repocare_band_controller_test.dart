import 'package:fake_async/fake_async.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_packet_encoder.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_transport.dart';
import 'package:mobile/features/devices/domain/repocare_band_stress.dart';
import 'package:mobile/features/devices/presentation/controllers/repocare_band_controller.dart';
import 'package:mobile/features/devices/presentation/providers/repocare_band_providers.dart';

import '../repocare_band_fakes.dart';

class _Harness {
  _Harness({FakeBandTransport? transport, FakeBandBackend? backend})
    : transport = transport ?? FakeBandTransport(),
      backend = backend ?? FakeBandBackend() {
    container = ProviderContainer(
      overrides: bandOverrides(
        transport: this.transport,
        backend: this.backend,
        clock: clock,
      ),
    );
    container.listen(repoCareBandControllerProvider, (_, _) {});
  }

  final FakeBandTransport transport;
  final FakeBandBackend backend;
  final clock = TestClock();
  late final ProviderContainer container;

  RepoCareBandController get controller =>
      container.read(repoCareBandControllerProvider.notifier);
  RepoCareBandState get state => container.read(repoCareBandControllerProvider);
  FakeBandSession get session => transport.session;

  void elapse(FakeAsync async, Duration d) {
    clock.advance(d);
    async.elapse(d);
  }

  void connect(FakeAsync async) {
    controller.connect();
    async.flushMicrotasks();
  }

  void packet(FakeAsync async, List<int> bytes) {
    session.emitMeasurement(bytes);
    async.flushMicrotasks();
  }
}

void main() {
  test('scans, connects, validates and reads the initial status', () {
    fakeAsync((async) {
      final h = _Harness();
      expect(h.state.phase, BandPhase.disconnected);

      h.connect(async);

      expect(h.transport.scanCalls, 1);
      expect(h.transport.connectCalls, 1);
      expect(h.state.phase, BandPhase.connected);
      expect(h.state.power, BandPower.awake);
      expect(h.state.hasControl, isTrue);
      expect(h.state.battery?.percent, 84);
      expect(h.state.battery?.volts, 4.04);
      expect(h.state.isDemo, isFalse);
      expect(h.state.registration, BandRegistration.registered);
      expect(h.state.deviceId, 'dev_band_1');
      expect(h.backend.registerCalls, 1);
      h.container.dispose();
    });
  });

  test('shows scanning then connecting while the attempt runs', () {
    fakeAsync((async) {
      final h = _Harness();
      final phases = <BandPhase>[];
      h.container.listen(
        repoCareBandControllerProvider,
        (_, next) => phases.add(next.phase),
      );
      h.connect(async);
      expect(
        phases.where((p) => p != BandPhase.disconnected).toSet().toList(),
        [BandPhase.scanning, BandPhase.connecting, BandPhase.connected],
      );
      h.container.dispose();
    });
  });

  for (final (kind, issue) in [
    (BandTransportErrorKind.deviceNotFound, BandIssue.deviceNotFound),
    (BandTransportErrorKind.permissionDenied, BandIssue.permissionDenied),
    (BandTransportErrorKind.bluetoothOff, BandIssue.bluetoothOff),
    (
      BandTransportErrorKind.bluetoothUnsupported,
      BandIssue.bluetoothUnsupported,
    ),
  ]) {
    test('scan failure ${kind.name} -> disconnected with ${issue.name}', () {
      fakeAsync((async) {
        final h = _Harness()
          ..transport.scanError = BandTransportException(kind);
        h.connect(async);
        expect(h.state.phase, BandPhase.disconnected);
        expect(h.state.issue, issue);
        expect(h.transport.connectCalls, 0);
        expect(h.backend.registerCalls, 0);
        h.container.dispose();
      });
    });
  }

  test('connection failure is reported, never shown as connected', () {
    fakeAsync((async) {
      final h = _Harness()
        ..transport.connectError = const BandTransportException(
          BandTransportErrorKind.connectionFailed,
        );
      h.connect(async);
      expect(h.state.phase, BandPhase.disconnected);
      expect(h.state.issue, BandIssue.connectionFailed);
      expect(h.state.measurement, isNull);
      h.container.dispose();
    });
  });

  test(
    'measurement updates the live values and uploads validated readings',
    () {
      fakeAsync((async) {
        final h = _Harness();
        h.connect(async);

        h.packet(async, validPacket(sequence: 1, hr: 79, spo2: 99, temp: 29));

        final m = h.state.measurement!;
        expect(m.heartRateBpm, 79);
        expect(m.spo2Percent, 99);
        expect(h.state.displayedTempC, 29);
        expect(h.state.lastPacketAt, h.clock.now);
        // Temperature is still stabilizing (diagnostics), so not uploaded.
        expect(
          h.backend.submitted.map((r) => (r.readingType, r.value, r.unit)),
          [('heartRate', 79.0, 'bpm'), ('spo2', 99.0, 'percent')],
        );
        expect(
          h.backend.submitted.every((r) => r.deviceId == 'dev_band_1'),
          isTrue,
        );
        expect(
          h.backend.submitted.every((r) => r.source == 'FLUTTER_BLE'),
          isTrue,
        );
        expect(
          h.backend.submitted.every((r) => r.clientReadingId == null),
          isTrue,
        );
        expect(h.state.savedReadings, 2);

        // Next second: same minute, nothing new is uploaded.
        h.elapse(async, const Duration(seconds: 1));
        h.packet(async, validPacket(sequence: 2, hr: 80));
        expect(h.backend.submitted, hasLength(2));
        expect(h.state.measurement!.heartRateBpm, 80);
        h.container.dispose();
      });
    },
  );

  test('stable skin temperature (TempState VALID) is uploaded', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.session.emit(
        BandChannel.diagnostics,
        RepoCareBandPacketEncoder.diagnostics(tempState: TempState.valid),
      );
      async.flushMicrotasks();
      h.packet(async, validPacket(sequence: 1, temp: 32.4));
      expect(
        h.backend.submitted.map((r) => r.readingType),
        contains('bodyTemperature'),
      );
      h.container.dispose();
    });
  });

  test('duplicate sequence numbers are ignored and gaps are counted', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.packet(async, validPacket(sequence: 10));
      h.packet(async, validPacket(sequence: 10, hr: 120));
      expect(h.state.measurement!.heartRateBpm, 79);
      final before = h.state.missedPackets;
      h.packet(async, validPacket(sequence: 14));
      expect(h.state.missedPackets - before, 3);
      h.container.dispose();
    });
  });

  test('battery updates, charging and unavailable battery', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);

      h.session.emit(
        BandChannel.deviceStatus,
        h.session.status(batteryPercent: 50, batteryMv: 3692, charging: true),
      );
      async.flushMicrotasks();
      expect(h.state.battery?.percent, 50);
      expect(h.state.battery?.charging, isTrue);

      h.session.emit(
        BandChannel.deviceStatus,
        h.session.status(batteryAvailable: false),
      );
      async.flushMicrotasks();
      expect(h.state.battery, isNotNull);
      expect(h.state.battery!.percent, isNull, reason: 'never shown as 0 %');
      expect(h.state.power, BandPower.awake, reason: 'no command pending');
      h.container.dispose();
    });
  });

  test('sleep: c005 0x01, acked by the counter, values cleared, link kept', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.packet(async, validPacket(sequence: 1));

      h.controller.sleep();
      async.flushMicrotasks();

      expect(h.session.writes, [
        [0x01],
      ]);
      expect(h.state.power, BandPower.sleeping);
      expect(h.state.phase, BandPhase.connected);
      expect(h.state.measurement, isNull);
      expect(h.state.displayedTempC, isNull);
      expect(h.state.battery?.percent, 84, reason: 'battery stays visible');
      expect(h.state.stress?.message, StressMessage.bandSleeping);

      // Nothing measured while sleeping is shown, even if a packet arrives.
      h.packet(async, validPacket(sequence: 2));
      expect(h.state.measurement, isNull);

      // No stale warning while sleeping.
      h.elapse(async, const Duration(seconds: 10));
      expect(h.state.stale, isFalse);
      h.container.dispose();
    });
  });

  test('wake: c005 0x02, waking until real packets resume', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.controller.sleep();
      async.flushMicrotasks();

      h.controller.wake();
      async.flushMicrotasks();

      expect(h.session.writes.last, [0x02]);
      expect(h.state.power, BandPower.waking);
      expect(h.state.measurement, isNull);

      h.packet(
        async,
        RepoCareBandPacketEncoder.measurement(
          ppgState: PpgState.noContact,
          sequence: 1,
        ),
      );
      expect(h.state.power, BandPower.awake);
      expect(h.state.measurement!.ppgState, PpgState.noContact);
      h.container.dispose();
    });
  });

  test('wake confirmed but no packets within the timeout is reported', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.controller.sleep();
      async.flushMicrotasks();
      h.controller.wake();
      async.flushMicrotasks();

      h.elapse(async, const Duration(seconds: 9));
      expect(h.state.power, BandPower.awake);
      expect(h.state.issue, BandIssue.wakeNoData);
      h.container.dispose();
    });
  });

  test('an unacknowledged command falls back with "not confirmed"', () {
    fakeAsync((async) {
      final transport = FakeBandTransport(
        session: FakeBandSession(autoAck: false),
      );
      final h = _Harness(transport: transport);
      h.connect(async);

      h.controller.sleep();
      async.flushMicrotasks();
      expect(h.state.power, BandPower.sleepPending);

      // A periodic battery update with the same counter is not an ack.
      h.session.emit(
        BandChannel.deviceStatus,
        h.session.status(batteryPercent: 83),
      );
      async.flushMicrotasks();
      expect(h.state.power, BandPower.sleepPending);

      h.elapse(async, const Duration(seconds: 3));
      expect(h.state.power, BandPower.awake);
      expect(h.state.issue, BandIssue.commandNotConfirmed);
      h.container.dispose();
    });
  });

  test('a failed write restores the previous power state', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.session.writeError = const BandTransportException(
        BandTransportErrorKind.writeFailed,
      );
      h.controller.sleep();
      async.flushMicrotasks();
      expect(h.state.power, BandPower.awake);
      expect(h.state.issue, BandIssue.commandFailed);
      h.container.dispose();
    });
  });

  test('a band that is already sleeping is shown as sleeping on connect', () {
    fakeAsync((async) {
      final session = FakeBandSession()..sleeping = true;
      session.values[BandChannel.deviceStatus] = session.status();
      session.values[BandChannel.measurement] = validPacket(sequence: 3);
      final h = _Harness(transport: FakeBandTransport(session: session));
      h.connect(async);
      expect(h.state.phase, BandPhase.connected);
      expect(h.state.power, BandPower.sleeping);
      expect(h.state.measurement, isNull);
      h.container.dispose();
    });
  });

  test('no packets for more than 5 s marks the values stale', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.packet(async, validPacket(sequence: 1));
      h.elapse(async, const Duration(seconds: 3));
      expect(h.state.stale, isFalse);
      h.elapse(async, const Duration(seconds: 3));
      expect(h.state.stale, isTrue);
      h.packet(async, validPacket(sequence: 2));
      expect(h.state.stale, isFalse);
      h.container.dispose();
    });
  });

  test('lost connection reconnects automatically once the band is back', () {
    fakeAsync((async) {
      final transport = FakeBandTransport()..sessions.add(FakeBandSession());
      final h = _Harness(transport: transport);
      h.connect(async);
      h.packet(async, validPacket(sequence: 1));

      h.session.dropLink();
      async.flushMicrotasks();
      expect(h.state.phase, BandPhase.reconnecting);
      expect(h.state.issue, BandIssue.connectionLost);
      expect(
        h.state.measurement,
        isNull,
        reason: 'no stale value shown as live',
      );

      h.elapse(async, const Duration(seconds: 2));
      expect(transport.connectCalls, 2);
      expect(h.state.phase, BandPhase.connected);
      expect(h.state.issue, isNull);
      h.container.dispose();
    });
  });

  test('reconnect attempts are bounded, then the loss is reported', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.session.dropLink();
      async.flushMicrotasks();
      h.transport.scanError = const BandTransportException(
        BandTransportErrorKind.deviceNotFound,
      );

      h.elapse(async, const Duration(minutes: 2));

      expect(h.transport.scanCalls, 1 + 3);
      expect(h.state.phase, BandPhase.disconnected);
      expect(h.state.issue, BandIssue.connectionLost);
      h.elapse(async, const Duration(minutes: 5));
      expect(h.transport.scanCalls, 4, reason: 'no endless reconnect loop');
      h.container.dispose();
    });
  });

  test('explicit disconnect is respected: no automatic reconnect', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      final session = h.session;

      h.controller.disconnect();
      async.flushMicrotasks();
      session.dropLink();
      async.flushMicrotasks();
      h.elapse(async, const Duration(minutes: 1));

      expect(session.disconnectCalls, 1);
      expect(h.state.phase, BandPhase.disconnected);
      expect(h.state.issue, isNull);
      expect(h.state.battery, isNull);
      expect(h.transport.scanCalls, 1);
      h.container.dispose();
    });
  });

  test('an unsupported measurement version is rejected and disconnects', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      h.packet(async, RepoCareBandPacketEncoder.measurement(version: 1));
      expect(h.state.phase, BandPhase.disconnected);
      expect(h.state.issue, BandIssue.protocolUnsupported);
      expect(h.state.measurement, isNull);
      expect(h.session.disconnectCalls, 1);
      h.elapse(async, const Duration(minutes: 1));
      expect(h.transport.scanCalls, 1);
      h.container.dispose();
    });
  });

  test('failed registration keeps BLE working but stores nothing', () {
    fakeAsync((async) {
      final backend = FakeBandBackend()..registerError = StateError('offline');
      final h = _Harness(backend: backend);
      h.connect(async);
      expect(h.state.phase, BandPhase.connected);
      expect(h.state.registration, BandRegistration.failed);

      h.packet(async, validPacket(sequence: 1));
      expect(h.state.measurement, isNotNull);
      expect(backend.submitted, isEmpty);

      // Retried at most once per minute, on the next eligible reading.
      backend.registerError = null;
      h.elapse(async, const Duration(minutes: 1));
      h.packet(async, validPacket(sequence: 2));
      expect(backend.registerCalls, 2);
      expect(h.state.registration, BandRegistration.registered);
      h.container.dispose();
    });
  });

  test('upload failures are surfaced and not retried', () {
    fakeAsync((async) {
      final backend = FakeBandBackend()..submitError = StateError('500');
      final h = _Harness(backend: backend);
      h.connect(async);
      h.packet(async, validPacket(sequence: 1));
      expect(h.state.uploadFailed, isTrue);
      expect(h.state.savedReadings, 0);
      h.container.dispose();
    });
  });

  test('demo transport never registers or uploads', () {
    fakeAsync((async) {
      final h = _Harness(transport: FakeBandTransport(demo: true));
      h.connect(async);
      h.packet(async, validPacket(sequence: 1));
      expect(h.state.isDemo, isTrue);
      expect(h.state.registration, BandRegistration.demo);
      expect(h.backend.registerCalls, 0);
      expect(h.backend.submitted, isEmpty);
      h.container.dispose();
    });
  });

  test('disposing the controller disconnects the band', () {
    fakeAsync((async) {
      final h = _Harness();
      h.connect(async);
      final session = h.session;
      h.container.dispose();
      async.flushMicrotasks();
      expect(session.disconnectCalls, 1);
    });
  });
}
