import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/devices/data/medtronic_exception.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';
import 'package:mobile/features/devices/presentation/controllers/medtronic_controller.dart';
import 'package:mobile/features/devices/presentation/providers/medtronic_providers.dart';

import '../medtronic_fakes.dart';

// First sync after connecting: the backend scheduler does it; the screen polls
// the status (status only) until it has happened, failed, or taken too long.
void main() {
  final a = medtronicControllerProvider('user-a');
  late FakeMedtronicRepository repository;

  // Fast polling for tests: every 10 ms, at most 5 checks.
  const polling = MedtronicFirstSyncPolling(
    interval: Duration(milliseconds: 10),
    maxAttempts: 5,
  );

  Future<ProviderContainer> container({
    Stream<User?>? auth,
    MedtronicFirstSyncPolling pollingSettings = polling,
  }) async {
    final c = ProviderContainer(
      overrides: [
        ...medtronicOverrides(repository, auth: auth),
        medtronicFirstSyncPollingProvider.overrideWithValue(pollingSettings),
      ],
    );
    addTearDown(c.dispose);
    c.listen(authStateChangesProvider, (_, _) {});
    await c.read(authStateChangesProvider.future);
    c.listen(a, (_, _) {});
    await c.read(a.future);
    return c;
  }

  MedtronicState stateOf(ProviderContainer c) => c.read(a).requireValue;
  int statusCalls() =>
      repository.calls.where((call) => call == 'status').length;
  Future<void> wait([int ms = 150]) =>
      Future<void>.delayed(Duration(milliseconds: ms));

  setUp(() {
    repository = FakeMedtronicRepository(status: awaitingFirstSyncStatus());
  });

  test(
    'a new connection with automatic sync shows the first sync as pending',
    () async {
      final c = await container();

      expect(stateOf(c).firstSyncPending, isTrue);
      expect(stateOf(c).latest?.reading, isNull);
    },
  );

  test(
    'the first automatic sync is picked up and latest + history reload once',
    () async {
      final c = await container();
      await wait(30);

      // The backend scheduler stores the first readings.
      repository
        ..status = medtronicConnectedStatus()
        ..latest = latestReading()
        ..history = {
          GlucosePeriod.hours24: historyWith(GlucosePeriod.hours24, [
            (10, 120),
            (5, 125),
          ]),
        };
      await wait();

      final state = stateOf(c);
      expect(state.firstSyncPending, isFalse);
      expect(state.latest!.reading, isNotNull);
      expect(state.history!.readings, hasLength(2));
      expect(
        repository.calls.where((call) => call == 'latest'),
        hasLength(2),
      ); // initial load + one reload

      // Polling has stopped: no more status checks.
      final after = statusCalls();
      await wait();
      expect(statusCalls(), after);
    },
  );

  test(
    'a sync start time alone does not end the wait; only the finished outcome does',
    () async {
      // A window long enough not to time out during the test.
      final c = await container(
        pollingSettings: const MedtronicFirstSyncPolling(
          interval: Duration(milliseconds: 10),
          maxAttempts: 100,
        ),
      );
      final latestCallsBefore = repository.calls
          .where((call) => call == 'latest')
          .length;

      // The first CareLink sync is still running: a start time is visible, no outcome yet,
      // and its readings are not stored yet.
      repository.status = MedtronicStatus(
        status: MedtronicConnectionStatus.connected,
        lastSyncAt: medtronicTestNow,
        automaticSync: true,
      );
      final checksBefore = statusCalls();
      await wait();

      expect(stateOf(c).firstSyncPending, isTrue);
      expect(statusCalls(), greaterThan(checksBefore)); // still checking
      expect(
        repository.calls.where((call) => call == 'latest').length,
        latestCallsBefore,
      ); // nothing reloaded yet

      // Finished: outcome recorded after the readings were stored.
      repository
        ..status = medtronicConnectedStatus()
        ..latest = latestReading()
        ..history = {
          GlucosePeriod.hours24: historyWith(GlucosePeriod.hours24, [(5, 125)]),
        };
      await wait();

      expect(stateOf(c).firstSyncPending, isFalse);
      expect(stateOf(c).history!.readings, hasLength(1));
      expect(
        repository.calls.where((call) => call == 'latest').length,
        latestCallsBefore + 1,
      ); // reloaded once
    },
  );

  test('a failed first sync stops polling and shows the failure', () async {
    final c = await container();
    repository.status = const MedtronicStatus(
      status: MedtronicConnectionStatus.connected,
      lastSyncResult: 'FAILED_CARELINK_UNAVAILABLE',
      automaticSync: true,
    );
    await wait();

    expect(stateOf(c).firstSyncPending, isFalse);
    expect(stateOf(c).status.lastSyncFailed, isTrue);
    final after = statusCalls();
    await wait();
    expect(statusCalls(), after);
  });

  test(
    'no first sync within the window times out after the maximum checks',
    () async {
      final c = await container();
      final before = statusCalls();
      await wait(300);

      expect(stateOf(c).firstSyncTimedOut, isTrue);
      expect(stateOf(c).firstSyncPending, isFalse);
      expect(statusCalls() - before, polling.maxAttempts);
      await wait();
      expect(statusCalls() - before, polling.maxAttempts);
    },
  );

  test(
    'without automatic sync nothing is polled and nothing is shown as syncing',
    () async {
      repository.status = awaitingFirstSyncStatus(automatic: false);
      final c = await container();
      final before = statusCalls();
      await wait();

      expect(stateOf(c).firstSyncPending, isFalse);
      expect(stateOf(c).status.awaitingFirstSync, isTrue);
      expect(statusCalls(), before);
    },
  );

  test('an account that already synced is never polled', () async {
    repository.status = medtronicConnectedStatus();
    await container();
    final before = statusCalls();
    await wait();
    expect(statusCalls(), before);
  });

  test(
    'a disconnect during the first sync stops polling and shows the new state',
    () async {
      final c = await container();
      repository.status = disconnectedStatus;
      await wait();

      expect(stateOf(c).status.status, MedtronicConnectionStatus.disconnected);
      final after = statusCalls();
      await wait();
      expect(statusCalls(), after);
    },
  );

  test('network errors count as attempts and still end in a timeout', () async {
    final c = await container();
    repository.statusError = const MedtronicException(
      MedtronicErrorKind.network,
    );
    await wait(300);

    expect(stateOf(c).firstSyncTimedOut, isTrue);
    expect(stateOf(c).status.status, MedtronicConnectionStatus.connected);
  });

  test(
    'checks never overlap: a slow status request blocks the next one',
    () async {
      final c = await container();
      final gate = repository.statusGate = Completer<void>();
      final before = statusCalls();
      await wait(100); // ten intervals pass while the first check is held

      expect(statusCalls() - before, 1);
      gate.complete();
      repository.statusGate = null;
      await wait();
      expect(
        stateOf(c).firstSyncTimedOut || !stateOf(c).firstSyncPending,
        isTrue,
      );
    },
  );

  test(
    'an account switch while polling stops checks for the previous account',
    () async {
      final auth = FakeAuth('user-a');
      addTearDown(auth.dispose);
      final c = await container(auth: auth.stream);
      await wait(30);

      auth.signIn('user-b');
      await pumpEventQueue();
      final before = repository.callUids.where((uid) => uid == 'user-a').length;
      await wait();

      expect(
        repository.callUids.where((uid) => uid == 'user-a').length,
        before,
      );
      expect(c.read(medtronicAccountProvider), 'user-b');
    },
  );

  test('disposing the controller cancels polling', () async {
    final c = ProviderContainer(
      overrides: [
        ...medtronicOverrides(repository),
        medtronicFirstSyncPollingProvider.overrideWithValue(polling),
      ],
    );
    c.listen(authStateChangesProvider, (_, _) {});
    await c.read(authStateChangesProvider.future);
    final screen = c.listen(a, (_, _) {});
    await c.read(a.future);
    expect(c.read(a).requireValue.firstSyncPending, isTrue);

    screen.close();
    await pumpEventQueue();
    final before = statusCalls();
    await wait();
    expect(statusCalls(), before);
    c.dispose();
  });

  test('a manual sync during the wait still works and ends the wait', () async {
    final c = await container();
    repository.syncResult = const MedtronicSyncResult(
      result: 'SUCCESS',
      added: 288,
    );
    repository.status = medtronicConnectedStatus();
    await c.read(a.notifier).sync();

    expect(stateOf(c).firstSyncPending, isFalse);
    expect(stateOf(c).feedback!.result!.added, 288);
  });
}
