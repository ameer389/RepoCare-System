import 'dart:async';

import 'package:fake_async/fake_async.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/presentation/controllers/repocare_band_controller.dart';
import 'package:mobile/features/devices/presentation/providers/repocare_band_providers.dart';

import '../repocare_band_fakes.dart';

// The band and everything it produced belong to the signed-in account. A
// sign-out or account change must end the link and drop that account's state,
// whether or not the band screen is open.

class _Account extends Notifier<String?> {
  @override
  String? build() => 'uid-a';

  void set(String? uid) => state = uid;
}

final _accountProvider = NotifierProvider<_Account, String?>(_Account.new);

ProviderContainer _container(
  FakeBandTransport transport,
  FakeBandBackend backend,
) {
  return ProviderContainer(
    overrides: bandOverrides(
      transport: transport,
      backend: backend,
      account: repoCareBandAccountProvider.overrideWith(
        (ref) => ref.watch(_accountProvider),
      ),
    ),
  );
}

void main() {
  test('sign-out with the band screen open disconnects the band', () {
    fakeAsync((async) {
      final transport = FakeBandTransport();
      final container = _container(transport, FakeBandBackend());
      container.listen(repoCareBandControllerProvider, (_, _) {});
      container.read(repoCareBandControllerProvider.notifier).connect();
      async.flushMicrotasks();
      expect(
        container.read(repoCareBandControllerProvider).phase,
        BandPhase.connected,
      );

      container.read(_accountProvider.notifier).set(null);
      async.elapse(Duration.zero); // Riverpod refreshes on a timer

      expect(transport.session.disconnectCalls, 1);
      final state = container.read(repoCareBandControllerProvider);
      expect(state.phase, BandPhase.disconnected);
      expect(state.deviceId, isNull);
      container.dispose();
    });
  });

  test('sign-out after leaving the band screen still disconnects', () {
    fakeAsync((async) {
      final transport = FakeBandTransport();
      final container = _container(transport, FakeBandBackend());
      final page = container.listen(repoCareBandControllerProvider, (_, _) {});
      container.read(repoCareBandControllerProvider.notifier).connect();
      async.flushMicrotasks();
      page.close(); // the user navigates away, the link stays up

      container.read(_accountProvider.notifier).set(null);
      async.elapse(Duration.zero); // Riverpod refreshes on a timer

      // Nothing reads the band provider again: the link must end anyway.
      expect(transport.session.disconnectCalls, 1);
      container.dispose();
    });
  });

  test('a registration in flight for the previous account is discarded', () {
    fakeAsync((async) {
      final transport = FakeBandTransport();
      final backend = FakeBandBackend()..registerGate = Completer<void>();
      final container = _container(transport, backend);
      container.listen(repoCareBandControllerProvider, (_, _) {});
      container.read(repoCareBandControllerProvider.notifier).connect();
      async.flushMicrotasks();
      expect(
        container.read(repoCareBandControllerProvider).registration,
        BandRegistration.registering,
      );

      container.read(_accountProvider.notifier).set('uid-b');
      async.elapse(Duration.zero);
      backend.registerGate!.complete(); // account A's answer arrives late
      async.flushMicrotasks();

      final state = container.read(repoCareBandControllerProvider);
      expect(state.deviceId, isNull);
      expect(state.registration, BandRegistration.idle);
      container.dispose();
    });
  });
}
