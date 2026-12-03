import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';
import 'package:mobile/features/devices/presentation/controllers/medtronic_controller.dart';
import 'package:mobile/features/devices/presentation/providers/medtronic_providers.dart';

import '../medtronic_fakes.dart';

// Automatic return to RepoCare after the Medtronic sign-in: only once the
// backend reports the NEW connection, exactly once, never for failed, expired,
// cancelled or another account's attempts, and never reopening the browser.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final a = medtronicControllerProvider('user-a');
  late FakeMedtronicRepository repository;
  late int returns;
  late bool returnAllowed;
  late List<Uri> opened;

  // Fast watch for tests: every 10 ms, at most 8 checks.
  const watch = MedtronicSignInWatch(
    interval: Duration(milliseconds: 10),
    maxChecks: 8,
  );

  Future<ProviderContainer> container({
    Stream<User?>? auth,
    bool browserOpens = true,
  }) async {
    final c = ProviderContainer(
      overrides: [
        ...medtronicOverrides(
          repository,
          auth: auth,
          launcher: (uri) async {
            opened.add(uri);
            return browserOpens;
          },
        ),
        medtronicSignInWatchProvider.overrideWithValue(watch),
        medtronicReturnToAppProvider.overrideWithValue(() async {
          returns++;
          return returnAllowed;
        }),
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

  // What the backend reports once the emulator capture completed the sign-in.
  MedtronicStatus newlyConnected() => MedtronicStatus(
    status: MedtronicConnectionStatus.connected,
    connectedAt: medtronicTestNow,
    automaticSync: true,
  );

  setUp(() {
    repository = FakeMedtronicRepository();
    returns = 0;
    returnAllowed = true;
    opened = [];
  });

  test(
    'a confirmed new connection shows Connected and returns to RepoCare exactly once',
    () async {
      final c = await container();
      await c.read(a.notifier).connect('patient@example.com');
      expect(stateOf(c).connecting, isTrue);
      expect(opened, hasLength(1));
      await wait(30);
      expect(returns, 0); // nothing until the backend confirms

      repository.status = newlyConnected();
      await wait();

      final state = stateOf(c);
      expect(state.status.status, MedtronicConnectionStatus.connected);
      expect(state.connecting, isFalse);
      expect(state.notice, MedtronicNotice.connected);
      expect(returns, 1);
      expect(
        repository.calls,
        contains('latest'),
      ); // the screen loaded the connected view's data

      // Later checks see the same connection again: no second return, no more watching.
      final after = statusCalls();
      await wait();
      expect(returns, 1);
      expect(opened, hasLength(1)); // the browser is never reopened
      expect(
        statusCalls() - after,
        lessThanOrEqualTo(1),
      ); // at most the first-sync check, not the sign-in watch
    },
  );

  test(
    'a reconnect counts only when connectedAt changes, never on the old connection',
    () async {
      final previous = medtronicTestNow.subtract(const Duration(days: 2));
      repository.status = MedtronicStatus(
        status: MedtronicConnectionStatus.disconnected,
        connectedAt: previous,
        lastSyncAt: previous,
        lastSyncResult: 'SUCCESS',
      );
      final c = await container();
      await c.read(a.notifier).connect('patient@example.com');

      // A CONNECTED status that still carries the OLD connectedAt is not this sign-in.
      repository.status = MedtronicStatus(
        status: MedtronicConnectionStatus.connected,
        connectedAt: previous,
        lastSyncResult: 'SUCCESS',
      );
      await wait(50);
      expect(returns, 0);
      expect(stateOf(c).connecting, isTrue);

      repository.status = newlyConnected();
      await wait();
      expect(returns, 1);
      expect(stateOf(c).notice, MedtronicNotice.connected);
    },
  );

  test(
    'a sign-in that never completes stops watching and says so, without returning',
    () async {
      final c = await container();
      await c.read(a.notifier).connect('patient@example.com');
      await wait(300);

      expect(stateOf(c).connecting, isFalse);
      expect(stateOf(c).notice, MedtronicNotice.signInNotCompleted);
      expect(stateOf(c).status.status, MedtronicConnectionStatus.notConnected);
      expect(returns, 0);
      final after = statusCalls();
      await wait();
      expect(statusCalls(), after);
    },
  );

  test('an expired sign-in stops at once', () async {
    repository.authorization = MedtronicAuthorization(
      url: Uri.parse('https://carelink-login.minimed.eu/authorize?state=s'),
      expiresAt: medtronicTestNow.subtract(const Duration(seconds: 1)),
    );
    final c = await container();
    await c.read(a.notifier).connect('patient@example.com');
    await wait(50);

    expect(stateOf(c).notice, MedtronicNotice.signInNotCompleted);
    expect(stateOf(c).connecting, isFalse);
    expect(returns, 0);
  });

  test(
    'when the user comes back by themselves the watch stops and nothing jumps',
    () async {
      final c = await container();
      await c.read(a.notifier).connect('patient@example.com');
      await wait(30);

      // App resumed (user closed the tab / cancelled): the normal refresh runs.
      await c.read(a.notifier).refresh();
      expect(stateOf(c).connecting, isFalse);
      final after = statusCalls();
      await wait();

      expect(statusCalls(), after);
      // Even if the connection completes later, RepoCare does not jump to the front.
      repository.status = newlyConnected();
      await wait();
      expect(returns, 0);
    },
  );

  test(
    'if the user came back first, the refresh shows Connected and no return is needed',
    () async {
      final c = await container();
      await c.read(a.notifier).connect('patient@example.com');
      repository.status = newlyConnected();
      await c.read(a.notifier).refresh(); // resumed before the next check
      await wait();

      expect(stateOf(c).notice, MedtronicNotice.connected);
      expect(returns, 0);
    },
  );

  test(
    'a refused return keeps the connected state and is not retried',
    () async {
      returnAllowed = false;
      final c = await container();
      await c.read(a.notifier).connect('patient@example.com');
      repository.status = newlyConnected();
      await wait();
      await wait();

      expect(returns, 1);
      expect(stateOf(c).notice, MedtronicNotice.connected);
      expect(stateOf(c).connecting, isFalse);
    },
  );

  test('no watch when the browser did not open', () async {
    final c = await container(browserOpens: false);
    final before = statusCalls();
    await c.read(a.notifier).connect('patient@example.com');
    await wait();

    expect(stateOf(c).notice, MedtronicNotice.browserUnavailable);
    expect(statusCalls(), before);
    expect(returns, 0);
  });

  test(
    'an account switch during the sign-in stops the watch; no return for another account',
    () async {
      final auth = FakeAuth('user-a');
      addTearDown(auth.dispose);
      final c = await container(auth: auth.stream);
      await c.read(a.notifier).connect('patient@example.com');
      await wait(30);

      auth.signIn('user-b');
      await pumpEventQueue();
      repository.status = newlyConnected();
      final checksForA = repository.callUids
          .where((uid) => uid == 'user-a')
          .length;
      await wait();

      expect(
        repository.callUids.where((uid) => uid == 'user-a').length,
        checksForA,
      );
      expect(returns, 0);
      expect(c.read(medtronicAccountProvider), 'user-b');
    },
  );

  test('checks never overlap while a status request is slow', () async {
    final c = await container();
    await c.read(a.notifier).connect('patient@example.com');
    final gate = repository.statusGate = Completer<void>();
    final before = statusCalls();
    await wait(100);

    expect(statusCalls() - before, 1);
    gate.complete();
    repository.statusGate = null;
    expect(stateOf(c).connecting, isTrue);
  });

  test('closing the screen cancels the watch', () async {
    final c = ProviderContainer(
      overrides: [
        ...medtronicOverrides(repository),
        medtronicSignInWatchProvider.overrideWithValue(watch),
        medtronicReturnToAppProvider.overrideWithValue(() async {
          returns++;
          return true;
        }),
      ],
    );
    c.listen(authStateChangesProvider, (_, _) {});
    await c.read(authStateChangesProvider.future);
    final screen = c.listen(a, (_, _) {});
    await c.read(a.future);
    await c.read(a.notifier).connect('patient@example.com');

    screen.close();
    await pumpEventQueue();
    final before = statusCalls();
    repository.status = newlyConnected();
    await wait();

    expect(statusCalls(), before);
    expect(returns, 0);
    c.dispose();
  });

  group('native return channel', () {
    const channel = MethodChannel('com.repocare.mobile/app_foreground');
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    tearDown(() => messenger.setMockMethodCallHandler(channel, null));

    test('asks only to come to the front and sends no data', () async {
      final calls = <MethodCall>[];
      messenger.setMockMethodCallHandler(channel, (call) async {
        calls.add(call);
        return true;
      });
      final c = ProviderContainer();
      addTearDown(c.dispose);

      expect(await c.read(medtronicReturnToAppProvider)(), isTrue);
      expect(calls.single.method, 'returnToApp');
      expect(calls.single.arguments, isNull);
    });

    test(
      'a refusal or a missing implementation is reported as false, not thrown',
      () async {
        final c = ProviderContainer();
        addTearDown(c.dispose);
        messenger.setMockMethodCallHandler(channel, (call) async {
          throw PlatformException(code: 'BLOCKED');
        });
        expect(await c.read(medtronicReturnToAppProvider)(), isFalse);

        messenger.setMockMethodCallHandler(
          channel,
          null,
        ); // e.g. iOS: not implemented
        expect(await c.read(medtronicReturnToAppProvider)(), isFalse);
      },
    );
  });
}
