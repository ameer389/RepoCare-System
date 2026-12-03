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

// user-a's controller; every test signs in as user-a first.
final _a = medtronicControllerProvider('user-a');

void main() {
  late FakeMedtronicRepository repository;
  late List<Uri> opened;
  late bool launcherResult;

  // A container signed in (by default as user-a) that keeps user-a's
  // auto-disposed controller alive.
  Future<ProviderContainer> container({Stream<User?>? auth}) async {
    final c = ProviderContainer(
      overrides: medtronicOverrides(
        repository,
        auth: auth,
        launcher: (uri) async {
          opened.add(uri);
          return launcherResult;
        },
      ),
    );
    addTearDown(c.dispose);
    c.listen(authStateChangesProvider, (_, _) {});
    await c.read(authStateChangesProvider.future);
    c.listen(_a, (_, _) {});
    return c;
  }

  MedtronicController controllerOf(ProviderContainer c) => c.read(_a.notifier);
  MedtronicState stateOf(ProviderContainer c) => c.read(_a).requireValue;

  setUp(() {
    repository = FakeMedtronicRepository();
    opened = [];
    launcherResult = true;
  });

  test('a never-connected account loads only the status', () async {
    final c = await container();
    final state = await c.read(_a.future);

    expect(state.status.status, MedtronicConnectionStatus.notConnected);
    expect(state.history, isNull);
    expect(repository.calls, ['status']);
  });

  test(
    'a connected account loads latest and the default 24h history',
    () async {
      repository
        ..status = medtronicConnectedStatus()
        ..latest = latestReading()
        ..history = {
          GlucosePeriod.hours24: historyWith(GlucosePeriod.hours24, [
            (10, 120),
            (5, 125),
          ]),
        };
      final state = await (await container()).read(_a.future);

      expect(state.period, GlucosePeriod.hours24);
      expect(state.latest!.reading!.value, 128);
      expect(state.history!.readings, hasLength(2));
      expect(
        repository.calls,
        containsAll(['status', 'latest', 'history:24h']),
      );
      // Every request is bound to the account the controller belongs to.
      expect(repository.callUids, everyElement('user-a'));
    },
  );

  test(
    'failed latest or history loads are flagged, never shown as empty',
    () async {
      repository
        ..status = medtronicConnectedStatus()
        ..latestError = const MedtronicException(MedtronicErrorKind.network)
        ..failingHistory = {GlucosePeriod.hours24};
      final state = await (await container()).read(_a.future);

      expect(state.latestFailed, isTrue);
      expect(state.latest, isNull);
      expect(state.historyFailed, isTrue);
      expect(state.history, isNull);
    },
  );

  test(
    'needs-reauth and disconnected accounts still load stored history',
    () async {
      for (final status in [needsReauthStatus, disconnectedStatus]) {
        repository = FakeMedtronicRepository(status: status);
        final state = await (await container()).read(_a.future);
        expect(state.history, isNotNull, reason: status.status.name);
        expect(repository.calls, contains('history:24h'));
      }
    },
  );

  group('periods', () {
    setUp(() {
      repository
        ..status = medtronicConnectedStatus()
        ..history = {
          for (final p in GlucosePeriod.values)
            p: historyWith(p, [(p.duration.inMinutes ~/ 2, 100)]),
        };
    });

    test('selecting a period loads that period', () async {
      final c = await container();
      await c.read(_a.future);

      await controllerOf(c).selectPeriod(GlucosePeriod.hours6);

      expect(stateOf(c).period, GlucosePeriod.hours6);
      expect(stateOf(c).history!.period, GlucosePeriod.hours6);
      expect(repository.calls.last, 'history:6h');
    });

    test('a slow answer for a period the user left is dropped', () async {
      final c = await container();
      await c.read(_a.future);
      final gate = repository.historyGates[GlucosePeriod.hours3] =
          Completer<void>();

      final slow = controllerOf(c).selectPeriod(GlucosePeriod.hours3);
      expect(stateOf(c).historyLoading, isTrue);
      await controllerOf(c).selectPeriod(GlucosePeriod.hours12);
      gate.complete();
      await slow;

      expect(stateOf(c).period, GlucosePeriod.hours12);
      expect(stateOf(c).history!.period, GlucosePeriod.hours12);
      expect(stateOf(c).historyLoading, isFalse);
    });

    test('a failed load clears the previous readings; retry reloads', () async {
      final c = await container();
      await c.read(_a.future);
      repository.failingHistory = {GlucosePeriod.hours3};

      await controllerOf(c).selectPeriod(GlucosePeriod.hours3);
      expect(stateOf(c).history, isNull);
      expect(stateOf(c).historyFailed, isTrue);

      repository.failingHistory = {};
      await controllerOf(c).selectPeriod(GlucosePeriod.hours3);
      expect(stateOf(c).historyFailed, isFalse);
      expect(stateOf(c).history!.period, GlucosePeriod.hours3);
    });

    test('re-selecting a loaded period does not refetch', () async {
      final c = await container();
      await c.read(_a.future);
      final before = repository.calls.length;

      await controllerOf(c).selectPeriod(GlucosePeriod.hours24);

      expect(repository.calls.length, before);
    });
  });

  group('connect', () {
    test(
      'opens the Medtronic sign-in page without claiming a connection',
      () async {
        final c = await container();
        await c.read(_a.future);

        await controllerOf(c).connect('  patient@example.com  ');

        expect(repository.usernames, ['patient@example.com']);
        expect(opened, [repository.authorization.url]);
        final state = stateOf(c);
        expect(state.notice, MedtronicNotice.signInStarted);
        expect(state.connecting, isTrue);
        expect(state.status.status, MedtronicConnectionStatus.notConnected);
      },
    );

    test('lookalike and userinfo URLs are never opened', () async {
      for (final url in [
        'https://carelink-login.minimed.eu@evil.com/authorize',
        'https://user@carelink-login.minimed.eu/authorize',
        'https://carelink-login.minimed.eu.evil.com/authorize',
        'https://.minimed.eu/authorize',
        'https://carelink-login.minimed.eu:8443/authorize',
      ]) {
        repository = FakeMedtronicRepository()
          ..authorization = MedtronicAuthorization(url: Uri.parse(url));
        final c = await container();
        await c.read(_a.future);

        await controllerOf(c).connect('patient@example.com');

        expect(opened, isEmpty, reason: url);
        expect(stateOf(c).notice, MedtronicNotice.connectFailed, reason: url);
      }
    });

    test('an invalid username never reaches the backend', () async {
      final c = await container();
      await c.read(_a.future);

      await controllerOf(c).connect('   ');
      await controllerOf(c).connect('bad\nname');

      expect(repository.usernames, isEmpty);
      expect(opened, isEmpty);
    });

    test('a non-Medtronic URL is never opened', () async {
      repository.authorization = MedtronicAuthorization(
        url: Uri.parse('https://minimed.eu.attacker.example/authorize'),
      );
      final c = await container();
      await c.read(_a.future);

      await controllerOf(c).connect('patient@example.com');

      expect(opened, isEmpty);
      expect(stateOf(c).notice, MedtronicNotice.connectFailed);
      expect(stateOf(c).connecting, isFalse);
    });

    test('a browser that cannot open is reported', () async {
      launcherResult = false;
      final c = await container();
      await c.read(_a.future);

      await controllerOf(c).connect('patient@example.com');

      expect(stateOf(c).notice, MedtronicNotice.browserUnavailable);
      expect(stateOf(c).connecting, isFalse);
    });

    test('backend errors map to notices', () async {
      const cases = {
        MedtronicErrorKind.sessionExpired: MedtronicNotice.sessionExpired,
        MedtronicErrorKind.timeout: MedtronicNotice.network,
        MedtronicErrorKind.network: MedtronicNotice.network,
        MedtronicErrorKind.connectRejected: MedtronicNotice.connectFailed,
        MedtronicErrorKind.notAvailable: MedtronicNotice.connectFailed,
      };
      for (final MapEntry(:key, :value) in cases.entries) {
        repository = FakeMedtronicRepository()
          ..connectError = MedtronicException(key);
        final c = await container();
        await c.read(_a.future);
        await controllerOf(c).connect('patient@example.com');
        expect(stateOf(c).notice, value, reason: key.name);
        expect(opened, isEmpty);
      }
    });

    test(
      'returning from the browser shows connected only when the backend says so',
      () async {
        final c = await container();
        await c.read(_a.future);
        await controllerOf(c).connect('patient@example.com');

        await controllerOf(c).refresh();
        expect(
          stateOf(c).status.status,
          MedtronicConnectionStatus.notConnected,
        );
        expect(stateOf(c).notice, MedtronicNotice.signInStarted);

        await controllerOf(c).connect('patient@example.com');
        repository.status = medtronicConnectedStatus();
        await controllerOf(c).refresh();
        expect(stateOf(c).status.status, MedtronicConnectionStatus.connected);
        expect(stateOf(c).notice, MedtronicNotice.connected);
        expect(stateOf(c).connecting, isFalse);
      },
    );
  });

  group('sync', () {
    setUp(() => repository.status = medtronicConnectedStatus());

    test('a successful sync reloads and reports the result', () async {
      repository.syncResult = const MedtronicSyncResult(
        result: 'SUCCESS',
        added: 3,
      );
      final c = await container();
      await c.read(_a.future);
      final gate = repository.syncGate = Completer<void>();

      final sync = controllerOf(c).sync();
      expect(stateOf(c).syncing, isTrue);
      expect(stateOf(c).busy, isTrue);
      gate.complete();
      await sync;

      expect(stateOf(c).syncing, isFalse);
      expect(stateOf(c).feedback!.result!.added, 3);
      expect(repository.calls.where((call) => call == 'status'), hasLength(2));
    });

    test('429 keeps the retry delay; 409 reasons are reported', () async {
      final c = await container();
      await c.read(_a.future);

      repository.syncError = const MedtronicException(
        MedtronicErrorKind.throttled,
        retryAfter: Duration(seconds: 30),
      );
      await controllerOf(c).sync();
      expect(stateOf(c).feedback!.error, MedtronicErrorKind.throttled);
      expect(stateOf(c).feedback!.retryAfter, const Duration(seconds: 30));

      repository.syncError = const MedtronicException(
        MedtronicErrorKind.syncInProgress,
      );
      await controllerOf(c).sync();
      expect(stateOf(c).feedback!.error, MedtronicErrorKind.syncInProgress);
      expect(stateOf(c).feedback!.retryAfter, isNull);
    });

    test('a sync that started requires reauth shows the new status', () async {
      final c = await container();
      await c.read(_a.future);
      repository
        ..syncError = const MedtronicException(MedtronicErrorKind.needsReauth)
        ..status = needsReauthStatus;

      await controllerOf(c).sync();

      expect(stateOf(c).status.status, MedtronicConnectionStatus.needsReauth);
      expect(stateOf(c).feedback!.error, MedtronicErrorKind.needsReauth);
    });
  });

  test('disconnect keeps stored history and confirms', () async {
    repository
      ..status = medtronicConnectedStatus()
      ..history = {
        GlucosePeriod.hours24: historyWith(GlucosePeriod.hours24, [(30, 140)]),
      };
    final c = await container();
    await c.read(_a.future);

    await controllerOf(c).disconnect();

    expect(repository.calls, contains('disconnect'));
    expect(stateOf(c).status.status, MedtronicConnectionStatus.disconnected);
    expect(stateOf(c).history!.readings, hasLength(1));
    expect(stateOf(c).notice, MedtronicNotice.disconnected);
    expect(stateOf(c).disconnecting, isFalse);
  });

  test('a failed disconnect keeps the connection and says so', () async {
    repository
      ..status = medtronicConnectedStatus()
      ..disconnectError = const MedtronicException(
        MedtronicErrorKind.providerUnavailable,
      );
    final c = await container();
    await c.read(_a.future);

    await controllerOf(c).disconnect();

    expect(stateOf(c).status.status, MedtronicConnectionStatus.connected);
    expect(stateOf(c).notice, MedtronicNotice.disconnectFailed);
  });

  test('a 404 means the feature is disabled', () async {
    repository.statusError = const MedtronicException(
      MedtronicErrorKind.notAvailable,
    );
    final c = await container();

    await expectLater(
      c.read(_a.future),
      throwsA(
        isA<MedtronicException>().having(
          (e) => e.kind,
          'kind',
          MedtronicErrorKind.notAvailable,
        ),
      ),
    );
  });

  group('accounts', () {
    final b = medtronicControllerProvider('user-b');

    void userAData() {
      repository
        ..status = medtronicConnectedStatus()
        ..latest = latestReading(value: 211)
        ..history = {
          GlucosePeriod.hours24: historyWith(GlucosePeriod.hours24, [
            (10, 211),
          ]),
        };
    }

    void userBNotConnected() {
      repository
        ..status = FakeMedtronicRepository.notConnected
        ..latest = null
        ..history = {};
    }

    test(
      'another account gets its own empty state, never a retained value',
      () async {
        final auth = FakeAuth('user-a');
        addTearDown(auth.dispose);
        userAData();
        final c = await container(auth: auth.stream);
        expect((await c.read(_a.future)).latest, isNotNull);

        userBNotConnected();
        auth.signIn('user-b');
        await pumpEventQueue();
        c.listen(b, (_, _) {});
        final state = await c.read(b.future);

        expect(c.read(medtronicAccountProvider), 'user-b');
        expect(state.status.status, MedtronicConnectionStatus.notConnected);
        expect(state.latest, isNull);
        expect(state.history, isNull);
        // Not even inside a loading or error state: user-b's instance has
        // never held user-a's value.
        expect(c.read(b).value?.latest, isNull);
      },
    );

    test(
      'a signed-out state has no value at all, not even a retained one',
      () async {
        final auth = FakeAuth('user-a');
        addTearDown(auth.dispose);
        userAData();
        final c = await container(auth: auth.stream);
        c.listen(medtronicStatusProvider('user-a'), (_, _) {});
        await c.read(_a.future);

        auth.signOut();
        await pumpEventQueue();
        final signedOut = medtronicControllerProvider(null);
        c.listen(signedOut, (_, _) {});
        c.listen(medtronicStatusProvider(null), (_, _) {});
        await pumpEventQueue();

        expect(c.read(medtronicAccountProvider), isNull);
        final state = c.read(signedOut);
        expect(state.hasValue, isFalse);
        expect(state.error, isA<MedtronicException>());
        expect(c.read(medtronicStatusProvider(null)).hasValue, isFalse);
      },
    );

    test(
      'the previous account state is disposed once nothing watches it',
      () async {
        final auth = FakeAuth('user-a');
        addTearDown(auth.dispose);
        userAData();
        final c = ProviderContainer(
          overrides: medtronicOverrides(repository, auth: auth.stream),
        );
        addTearDown(c.dispose);
        c.listen(authStateChangesProvider, (_, _) {});
        await c.read(authStateChangesProvider.future);
        final screen = c.listen(_a, (_, _) {});
        await c.read(_a.future);
        expect(c.exists(_a), isTrue);

        auth.signIn('user-b');
        await pumpEventQueue();
        screen.close(); // the screen now watches user-b's instance instead
        await pumpEventQueue();

        expect(c.exists(_a), isFalse);
      },
    );

    test('an in-flight answer for user-a never reaches user-b state', () async {
      final auth = FakeAuth('user-a');
      addTearDown(auth.dispose);
      repository
        ..status = medtronicConnectedStatus()
        ..syncResult = const MedtronicSyncResult(result: 'SUCCESS', added: 9);
      final c = await container(auth: auth.stream);
      await c.read(_a.future);
      final gate = repository.syncGate = Completer<void>();

      final sync = controllerOf(c).sync();
      userBNotConnected();
      auth.signIn('user-b');
      await pumpEventQueue();
      c.listen(b, (_, _) {});
      final before = await c.read(b.future);
      gate.complete();
      await sync;
      await pumpEventQueue();

      final after = c.read(b).requireValue;
      expect(after.status.status, MedtronicConnectionStatus.notConnected);
      expect(after.feedback, isNull);
      expect(identical(after, before), isTrue);
      // user-a's instance dropped the answer too, instead of applying it.
      expect(stateOf(c).feedback, isNull);
    });

    test(
      'a load for user-a sends no glucose request after the switch',
      () async {
        final auth = FakeAuth('user-a');
        addTearDown(auth.dispose);
        userAData();
        final gate = repository.statusGate = Completer<void>();
        final c = ProviderContainer(
          overrides: medtronicOverrides(repository, auth: auth.stream),
        );
        addTearDown(c.dispose);
        c.listen(authStateChangesProvider, (_, _) {});
        await c.read(authStateChangesProvider.future);
        c.listen(_a, (_, _) {});
        await pumpEventQueue();
        expect(repository.calls, ['status']);

        auth.signIn('user-b');
        await pumpEventQueue();
        gate.complete();
        await pumpEventQueue();

        expect(repository.calls, ['status']);
        expect(c.read(_a).hasValue, isFalse);
      },
    );

    test(
      'actions on the previous account are ignored after the switch',
      () async {
        final auth = FakeAuth('user-a');
        addTearDown(auth.dispose);
        repository.status = medtronicConnectedStatus();
        final c = await container(auth: auth.stream);
        await c.read(_a.future);

        auth.signIn('user-b');
        await pumpEventQueue();
        final before = repository.calls.length;
        await controllerOf(c).sync();
        await controllerOf(c).disconnect();
        await controllerOf(c).connect('patient@example.com');
        await controllerOf(c).selectPeriod(GlucosePeriod.hours3);
        await controllerOf(c).refresh();

        expect(repository.calls.length, before);
        expect(opened, isEmpty);
      },
    );

    test('the hub status is per account too', () async {
      final auth = FakeAuth('user-a');
      addTearDown(auth.dispose);
      repository.status = medtronicConnectedStatus();
      final c = await container(auth: auth.stream);
      c.listen(medtronicStatusProvider('user-a'), (_, _) {});
      expect(
        (await c.read(medtronicStatusProvider('user-a').future)).status,
        MedtronicConnectionStatus.connected,
      );

      userBNotConnected();
      auth.signIn('user-b');
      await pumpEventQueue();
      c.listen(medtronicStatusProvider('user-b'), (_, _) {});
      final statusB = await c.read(medtronicStatusProvider('user-b').future);

      expect(statusB.status, MedtronicConnectionStatus.notConnected);
      // A stale instance refuses to load for an account that is not signed in.
      c.invalidate(medtronicStatusProvider('user-a'));
      await pumpEventQueue();
      expect(c.read(medtronicStatusProvider('user-a')).asData, isNull);
    });
  });
}
