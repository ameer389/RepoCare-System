import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';

import '../nightscout_fakes.dart';

// Synthetic accounts and data only.
void main() {
  test('switching accounts reloads the status, and a result started for the '
      'previous account never reaches the new one', () async {
    final uid = NotifierProvider<_Uid, String>(_Uid.new);
    final accountA = FakeNightscoutRepository(statusJson: nightscoutStatus());
    final accountB = FakeNightscoutRepository();
    final container = ProviderContainer(
      overrides: [
        nightscoutUserIdProvider.overrideWith((ref) => ref.watch(uid)),
        nightscoutRepositoryProvider.overrideWith(
          (ref) => ref.watch(uid) == 'account-a' ? accountA : accountB,
        ),
        nightscoutClockProvider.overrideWith(
          (ref) =>
              () => DateTime.utc(2026, 12, 1, 9, 56),
        ),
      ],
    );
    addTearDown(container.dispose);

    final first = await container.read(nightscoutControllerProvider.future);
    expect(first.status.state, NightscoutConnectionState.synced);
    expect(
      (await container.read(nightscoutStatusProvider.future)).state,
      NightscoutConnectionState.synced,
    );

    // A slow sync for account A is still running when the account changes.
    final completer = Completer<void>();
    accountA.syncCompleter = completer;
    final pendingSync = container
        .read(nightscoutControllerProvider.notifier)
        .sync();

    container.read(uid.notifier).set('account-b');
    final second = await container.read(nightscoutControllerProvider.future);
    expect(second.status.state, NightscoutConnectionState.notConnected);
    expect(
      (await container.read(nightscoutStatusProvider.future)).state,
      NightscoutConnectionState.notConnected,
    );

    completer.complete();
    await pendingSync;
    final after = container.read(nightscoutControllerProvider).requireValue;
    expect(after.status.state, NightscoutConnectionState.notConnected);
    expect(after.feedback, isNull);
    expect(accountB.calls, isNot(contains('sync')));
  });

  test('a failed connect keeps the form state and reports the code', () async {
    final repository = FakeNightscoutRepository(
      connectError: const NightscoutException(
        NightscoutErrorKind.siteNotAllowed,
      ),
    );
    final container = ProviderContainer(
      overrides: [
        nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
        nightscoutRepositoryProvider.overrideWith((ref) => repository),
      ],
    );
    addTearDown(container.dispose);
    await container.read(nightscoutControllerProvider.future);

    final accepted = await container
        .read(nightscoutControllerProvider.notifier)
        .connect(
          siteUrl: 'https://demo.example.com',
          accessKey: 'synthetic-key-0001',
        );
    expect(accepted, isFalse);
    final state = container.read(nightscoutControllerProvider).requireValue;
    expect(state.connectError, NightscoutErrorKind.siteNotAllowed);
    expect(state.connecting, isFalse);
    expect(state.status.state, NightscoutConnectionState.notConnected);
  });
}

class _Uid extends Notifier<String> {
  @override
  String build() => 'account-a';

  void set(String value) => state = value;
}
