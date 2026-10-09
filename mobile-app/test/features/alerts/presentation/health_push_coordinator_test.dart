import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/alerts/data/repositories/installation_store.dart';
import 'package:mobile/features/alerts/data/repositories/notification_registration_repository.dart';
import 'package:mobile/features/alerts/presentation/services/foreground_push_display.dart';
import 'package:mobile/features/alerts/presentation/services/health_push_coordinator.dart';
import 'package:mobile/features/alerts/presentation/services/push_messaging_client.dart';

void main() {
  test('permission denial does not register or repeatedly prompt', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    fixture.messaging.permissionGranted = false;
    fixture.messaging.permissionRequestGranted = false;

    await fixture.coordinator.start();
    await fixture.coordinator.reconcile();
    await fixture.coordinator.reconcile();

    expect(fixture.messaging.permissionRequests, 1);
    expect(fixture.registration.registerCalls, isEmpty);
  });

  test('missing FCM token does not create a registration', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    fixture.messaging.token = null;

    await fixture.coordinator.start();
    await fixture.coordinator.reconcile();

    expect(fixture.registration.registerCalls, isEmpty);
    expect(fixture.store.installationId, isNull);
  });

  test(
    'account switch revokes old token even when permission is denied',
    () async {
      final fixture = _Fixture();
      addTearDown(fixture.dispose);
      fixture.store.ownerUid = 'previous-user';
      fixture.store.permissionRequested = true;
      fixture.messaging.permissionGranted = false;

      await fixture.coordinator.start();
      await fixture.coordinator.reconcile();

      expect(fixture.messaging.deleteCalls, 1);
      expect(fixture.store.ownerUid, isNull);
      expect(fixture.registration.registerCalls, isEmpty);
    },
  );

  test('registers once and refreshes token on the same installation', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);

    await fixture.coordinator.start();
    await fixture.coordinator.start();
    await fixture.coordinator.reconcile();
    expect(fixture.registration.registerCalls, hasLength(1));

    fixture.messaging.tokenUpdates.add('new-token');
    await _settle();
    await fixture.coordinator.reconcile();

    expect(fixture.registration.registerCalls, hasLength(2));
    expect(
      fixture.registration.registerCalls.map((call) => call.installationId),
      everyElement('installation-fixed'),
    );
    expect(fixture.registration.registerCalls.last.token, 'new-token');
    expect(fixture.store.ownerUid, 'user-a');
  });

  test('registration failure retries without blocking the app', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    fixture.registration.failNextRegister = true;

    await fixture.coordinator.start();
    await _settle();
    expect(fixture.registration.registerCalls, hasLength(1));

    await fixture.coordinator.reconcile();
    expect(fixture.registration.registerCalls, hasLength(2));
    expect(fixture.store.ownerUid, 'user-a');
  });

  test('logout DELETE runs before token revocation', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    await fixture.coordinator.start();
    await fixture.coordinator.reconcile();

    final result = await fixture.coordinator.prepareForSignOut();

    expect(result, PushLogoutCleanup.unregistered);
    expect(fixture.registration.unregisterCalls, ['installation-fixed']);
    expect(
      fixture.events,
      containsAllInOrder(['backend-delete', 'token-delete']),
    );
    expect(fixture.store.ownerUid, isNull);
    expect(fixture.messaging.deleteCalls, 1);
    expect(fixture.display.clearCalls, 1);
  });

  test(
    'offline DELETE revokes token and rotates it for next account',
    () async {
      final fixture = _Fixture();
      addTearDown(fixture.dispose);
      await fixture.coordinator.start();
      await fixture.coordinator.reconcile();
      fixture.registration.unregisterFails = true;

      final result = await fixture.coordinator.prepareForSignOut();
      expect(result, PushLogoutCleanup.tokenRevokedAfterUnregisterFailure);
      expect(fixture.store.ownerUid, 'user-a');
      expect(fixture.messaging.deleteCalls, 1);

      fixture.uid = null;
      fixture.authUpdates.add(null);
      await _settle();
      fixture.uid = 'user-b';
      fixture.authUpdates.add('user-b');
      await _settle();
      await fixture.coordinator.reconcile();

      expect(fixture.messaging.deleteCalls, 2);
      expect(fixture.registration.registerCalls.last.token, 'rotated-2');
      expect(fixture.store.ownerUid, 'user-b');
    },
  );

  test(
    'logout is blocked when DELETE and token revocation both fail',
    () async {
      final fixture = _Fixture();
      addTearDown(fixture.dispose);
      await fixture.coordinator.start();
      await fixture.coordinator.reconcile();
      fixture.registration.unregisterFails = true;
      fixture.messaging.deleteFails = true;

      expect(
        fixture.coordinator.prepareForSignOut(),
        throwsA(isA<PushLogoutBlocked>()),
      );
      await _settle();
      expect(fixture.store.ownerUid, 'user-a');
    },
  );

  test(
    'foreground push refreshes Alerts and shows only generic content',
    () async {
      final fixture = _Fixture();
      addTearDown(fixture.dispose);
      await fixture.coordinator.start();
      await fixture.coordinator.start();
      await fixture.coordinator.reconcile();

      fixture.messaging.foreground.add(
        const PushEnvelope(
          messageId: 'message-1',
          data: {
            'alertId': 'alert-1',
            'title': 'Private biomarker value',
            'sourceId': 'private-report',
          },
        ),
      );
      fixture.messaging.foreground.add(
        const PushEnvelope(
          messageId: 'message-1',
          data: {'alertId': 'alert-1'},
        ),
      );
      await _settle();

      expect(fixture.refreshCalls, 1);
      expect(fixture.display.shownAlertIds, ['alert-1']);
      expect(AndroidForegroundPushDisplay.title, 'RepoCare Health Alert');
      expect(
        AndroidForegroundPushDisplay.body,
        'New health information needs your attention.',
      );
    },
  );

  test('background tap refreshes and opens Alerts with identifier', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    await fixture.coordinator.start();
    fixture.messaging.opened.add(
      const PushEnvelope(data: {'alertId': 'alert-1'}),
    );
    await _settle();

    expect(fixture.refreshCalls, 1);
    expect(fixture.openedAlertIds, ['alert-1']);
  });

  test('terminated tap waits for authenticated route readiness', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    fixture.routeReady = false;
    fixture.messaging.initialMessage = const PushEnvelope(
      data: {'alertId': 'alert-cold'},
    );

    await fixture.coordinator.start();
    expect(fixture.openedAlertIds, isEmpty);
    expect(fixture.refreshCalls, 0);

    fixture.routeReady = true;
    fixture.coordinator.onRouteChanged();
    await _settle();
    expect(fixture.openedAlertIds, ['alert-cold']);
    expect(fixture.refreshCalls, 1);
  });

  test('cold tap remains pending until sign-in and route readiness', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    fixture.uid = null;
    fixture.routeReady = false;
    fixture.messaging.initialMessage = const PushEnvelope(
      data: {'alertId': 'alert-after-login'},
    );

    await fixture.coordinator.start();
    expect(fixture.openedAlertIds, isEmpty);

    fixture.uid = 'user-a';
    fixture.authUpdates.add('user-a');
    await _settle();
    expect(fixture.openedAlertIds, isEmpty);

    fixture.routeReady = true;
    fixture.coordinator.onRouteChanged();
    await _settle();
    expect(fixture.openedAlertIds, ['alert-after-login']);
  });

  test('missing or invalid IDs open only the Alerts list', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    await fixture.coordinator.start();

    fixture.coordinator.handleTap('   ');
    await _settle();
    fixture.coordinator.handleTap('x' * 257);
    await _settle();

    expect(fixture.openedAlertIds, [null, null]);
  });

  test('local notification cold launch follows the same auth gate', () async {
    final fixture = _Fixture();
    addTearDown(fixture.dispose);
    fixture.routeReady = false;
    fixture.display.launch = const LocalNotificationLaunch('alert-local');

    await fixture.coordinator.start();
    expect(fixture.openedAlertIds, isEmpty);

    fixture.routeReady = true;
    fixture.coordinator.onRouteChanged();
    await _settle();
    expect(fixture.openedAlertIds, ['alert-local']);
  });
}

Future<void> _settle() async {
  await Future<void>.delayed(Duration.zero);
  await Future<void>.delayed(Duration.zero);
}

class _Fixture {
  _Fixture() {
    coordinator = HealthPushCoordinator(
      messaging: messaging,
      display: display,
      installationStore: store,
      registrationRepository: registration,
      authChanges: authUpdates.stream,
      currentUid: () => uid,
      canOpenAlerts: () => routeReady,
      openAlerts: openedAlertIds.add,
      refreshAlerts: () async => refreshCalls += 1,
      clearAlerts: () => clearCalls += 1,
    );
  }

  String? uid = 'user-a';
  bool routeReady = true;
  int refreshCalls = 0;
  int clearCalls = 0;
  final openedAlertIds = <String?>[];
  final events = <String>[];
  late final messaging = _FakeMessaging(events);
  final display = _FakeDisplay();
  final store = _FakeStore();
  late final registration = _FakeRegistrationRepository(events);
  final authUpdates = StreamController<String?>.broadcast();
  late final HealthPushCoordinator coordinator;

  Future<void> dispose() async {
    await coordinator.dispose();
    await authUpdates.close();
    await messaging.dispose();
  }
}

class _FakeMessaging implements PushMessagingClient {
  _FakeMessaging(this.events);

  final List<String> events;
  final foreground = StreamController<PushEnvelope>.broadcast();
  final opened = StreamController<PushEnvelope>.broadcast();
  final tokenUpdates = StreamController<String>.broadcast();
  PushEnvelope? initialMessage;
  bool permissionGranted = true;
  bool permissionRequestGranted = true;
  bool deleteFails = false;
  String? token = 'initial-token';
  int permissionRequests = 0;
  int deleteCalls = 0;

  @override
  Stream<PushEnvelope> get foregroundMessages => foreground.stream;
  @override
  Stream<PushEnvelope> get openedMessages => opened.stream;
  @override
  Stream<String> get tokenRefreshes => tokenUpdates.stream;
  @override
  Future<PushEnvelope?> getInitialMessage() async => initialMessage;
  @override
  Future<bool> hasPermission() async => permissionGranted;
  @override
  Future<bool> requestPermission() async {
    permissionRequests += 1;
    return permissionRequestGranted;
  }

  @override
  Future<String?> getToken() async => token;
  @override
  Future<void> deleteToken() async {
    deleteCalls += 1;
    events.add('token-delete');
    if (deleteFails) throw StateError('offline');
    token = 'rotated-$deleteCalls';
  }

  Future<void> dispose() async {
    await foreground.close();
    await opened.close();
    await tokenUpdates.close();
  }
}

class _FakeDisplay implements ForegroundPushDisplay {
  LocalNotificationLaunch? launch;
  int clearCalls = 0;
  final shownAlertIds = <String?>[];

  @override
  Future<LocalNotificationLaunch?> initialize(
    void Function(String?) onTap,
  ) async => launch;
  @override
  Future<void> showGeneric({String? alertId}) async =>
      shownAlertIds.add(alertId);
  @override
  Future<void> clear() async => clearCalls += 1;
}

class _FakeStore implements InstallationStore {
  String? installationId;
  String? ownerUid;
  bool permissionRequested = false;

  @override
  Future<String?> getInstallationId() async => installationId;
  @override
  Future<String> getOrCreateInstallationId() async =>
      installationId ??= 'installation-fixed';
  @override
  Future<String?> getRegisteredOwnerUid() async => ownerUid;
  @override
  Future<void> setRegisteredOwnerUid(String? uid) async => ownerUid = uid;
  @override
  Future<bool> wasPermissionRequested() async => permissionRequested;
  @override
  Future<void> markPermissionRequested() async => permissionRequested = true;
}

typedef _RegistrationCall = ({String installationId, String token});

class _FakeRegistrationRepository
    implements NotificationRegistrationRepository {
  _FakeRegistrationRepository(this.events);

  final List<String> events;
  final registerCalls = <_RegistrationCall>[];
  final unregisterCalls = <String>[];
  bool failNextRegister = false;
  bool unregisterFails = false;

  @override
  Future<void> register({
    required String installationId,
    required String fcmToken,
  }) async {
    registerCalls.add((installationId: installationId, token: fcmToken));
    if (failNextRegister) {
      failNextRegister = false;
      throw StateError('backend unavailable');
    }
  }

  @override
  Future<void> unregister(String installationId) async {
    unregisterCalls.add(installationId);
    events.add('backend-delete');
    if (unregisterFails) throw StateError('offline');
  }
}
