import 'dart:async';

import '../../data/repositories/installation_store.dart';
import '../../data/repositories/notification_registration_repository.dart';
import 'foreground_push_display.dart';
import 'push_messaging_client.dart';

enum PushLogoutCleanup { unregistered, tokenRevokedAfterUnregisterFailure }

class PushLogoutBlocked implements Exception {
  const PushLogoutBlocked();
}

class HealthPushCoordinator {
  HealthPushCoordinator({
    required this.messaging,
    required this.display,
    required this.installationStore,
    required this.registrationRepository,
    required this.authChanges,
    required this.currentUid,
    required this.canOpenAlerts,
    required this.openAlerts,
    required this.refreshAlerts,
    required this.clearAlerts,
  });

  final PushMessagingClient messaging;
  final ForegroundPushDisplay display;
  final InstallationStore installationStore;
  final NotificationRegistrationRepository registrationRepository;
  final Stream<String?> authChanges;
  final String? Function() currentUid;
  final bool Function() canOpenAlerts;
  final void Function(String? alertId) openAlerts;
  final Future<void> Function() refreshAlerts;
  final void Function() clearAlerts;

  StreamSubscription<String?>? _authSubscription;
  StreamSubscription<String>? _tokenSubscription;
  StreamSubscription<PushEnvelope>? _foregroundSubscription;
  StreamSubscription<PushEnvelope>? _openedSubscription;
  Future<void>? _startFuture;
  Future<void>? _reconcileFuture;
  Future<void>? _openingFuture;
  Future<void>? _pendingRevocation;
  bool _reconcileAgain = false;
  bool _signingOut = false;
  bool _logoutPrepared = false;
  bool _disposed = false;
  bool _hasPendingTap = false;
  String? _pendingAlertId;
  String? _observedUid;
  String? _registeredUid;
  String? _registeredToken;
  String? _latestToken;
  final Set<String> _shownMessageIds = <String>{};

  Future<void> start() => _startFuture ??= _start();

  Future<void> _start() async {
    LocalNotificationLaunch? localLaunch;
    try {
      localLaunch = await display.initialize(handleTap);
    } on Object {
      // Messaging and registration still work if the local display fails.
    }
    _foregroundSubscription = messaging.foregroundMessages.listen((message) {
      if (currentUid() == null || _signingOut) return;
      final messageId = message.messageId;
      if (messageId != null && !_shownMessageIds.add(messageId)) return;
      if (_shownMessageIds.length > 100) {
        _shownMessageIds.remove(_shownMessageIds.first);
      }
      unawaited(refreshAlerts().catchError((Object _) {}));
      unawaited(
        display.showGeneric(alertId: message.alertId).catchError((Object _) {}),
      );
    });
    _openedSubscription = messaging.openedMessages.listen((message) {
      handleTap(message.alertId);
    });
    _tokenSubscription = messaging.tokenRefreshes.listen((token) {
      _latestToken = token;
      unawaited(reconcile());
    });
    _authSubscription = authChanges.listen(_onAuthChanged);

    _onAuthChanged(currentUid());
    if (localLaunch != null) handleTap(localLaunch.alertId);
    try {
      final remoteLaunch = await messaging.getInitialMessage();
      if (remoteLaunch != null && localLaunch == null) {
        handleTap(remoteLaunch.alertId);
      }
    } on Object {
      // A failed launch lookup must not prevent ordinary app startup.
    }
  }

  void _onAuthChanged(String? uid) {
    if (_disposed || uid == _observedUid) return;
    final previous = _observedUid;
    _observedUid = uid;
    _registeredUid = null;
    _registeredToken = null;
    if (previous != null) {
      clearAlerts();
      if (uid == null) {
        _hasPendingTap = false;
        _pendingAlertId = null;
        _signingOut = false;
        if (!_logoutPrepared) {
          _pendingRevocation = messaging.deleteToken().catchError(
            (Object _) {},
          );
          unawaited(display.clear().catchError((Object _) {}));
        }
        _logoutPrepared = false;
      }
    }
    if (uid != null) {
      unawaited(reconcile());
      unawaited(_openPending());
    }
  }

  void onRouteChanged() {
    if (currentUid() != null) unawaited(reconcile());
    unawaited(_openPending());
  }

  void handleTap(String? alertId) {
    _pendingAlertId = _validatedAlertId(alertId);
    _hasPendingTap = true;
    unawaited(_openPending());
  }

  String? _validatedAlertId(String? value) {
    final id = value?.trim();
    return id == null || id.isEmpty || id.length > 256 ? null : id;
  }

  Future<void> _openPending() {
    if (_disposed ||
        !_hasPendingTap ||
        currentUid() == null ||
        !canOpenAlerts() ||
        _signingOut) {
      return Future.value();
    }
    return _openingFuture ??= _openPendingNow().whenComplete(() {
      _openingFuture = null;
    });
  }

  Future<void> _openPendingNow() async {
    try {
      await refreshAlerts();
    } on Object {
      // AlertsPage can still show its normal error/retry state.
    }
    if (_disposed ||
        !_hasPendingTap ||
        currentUid() == null ||
        !canOpenAlerts() ||
        _signingOut) {
      return;
    }

    final alertId = _pendingAlertId;
    _hasPendingTap = false;
    _pendingAlertId = null;
    openAlerts(alertId);
  }

  Future<void> reconcile() {
    if (_disposed ||
        _startFuture == null ||
        _signingOut ||
        currentUid() == null ||
        !canOpenAlerts()) {
      return Future.value();
    }
    if (_reconcileFuture != null) {
      _reconcileAgain = true;
      return _reconcileFuture!;
    }
    return _reconcileFuture = _runReconcile().whenComplete(() {
      _reconcileFuture = null;
    });
  }

  Future<void> _runReconcile() async {
    do {
      _reconcileAgain = false;
      try {
        await _reconcileOnce();
      } on Object {
        // Retry on token change, route return, or app resume.
      }
    } while (_reconcileAgain && !_disposed && !_signingOut);
  }

  Future<void> _reconcileOnce() async {
    final uid = currentUid();
    if (uid == null || !canOpenAlerts() || _signingOut) return;

    await _pendingRevocation;
    _pendingRevocation = null;
    if (uid != currentUid() || _signingOut) return;

    final previousOwner = await installationStore.getRegisteredOwnerUid();
    if (previousOwner != null && previousOwner != uid) {
      // The old user's backend record may be unreachable. Revoking its token
      // prevents that record from delivering to the next user of this phone.
      await messaging.deleteToken();
      try {
        await display.clear();
      } on Object {
        // Token revocation already prevents old-account delivery.
      }
      await installationStore.setRegisteredOwnerUid(null);
      _latestToken = null;
    }

    var allowed = await messaging.hasPermission();
    if (!allowed && !await installationStore.wasPermissionRequested()) {
      await installationStore.markPermissionRequested();
      allowed = await messaging.requestPermission();
    }
    if (!allowed || uid != currentUid() || _signingOut) return;

    final token = _latestToken ?? await messaging.getToken();
    if (token == null || token.isEmpty || uid != currentUid() || _signingOut) {
      return;
    }
    if (_registeredUid == uid && _registeredToken == token) return;

    final installationId = await installationStore.getOrCreateInstallationId();
    // Record potential ownership before PUT: the server may commit even when
    // its response is lost, and logout must still attempt DELETE.
    await installationStore.setRegisteredOwnerUid(uid);
    await registrationRepository.register(
      installationId: installationId,
      fcmToken: token,
    );
    if (uid != currentUid() || _signingOut) {
      await messaging.deleteToken();
      return;
    }
    _registeredUid = uid;
    _registeredToken = token;
  }

  Future<PushLogoutCleanup> prepareForSignOut() async {
    _signingOut = true;
    await _reconcileFuture;

    final uid = currentUid();
    var unregistered = true;
    try {
      final owner = await installationStore.getRegisteredOwnerUid();
      final id = await installationStore.getInstallationId();
      if (uid != null && owner == uid && id != null) {
        await registrationRepository.unregister(id);
        await installationStore.setRegisteredOwnerUid(null);
      }
    } on Object {
      unregistered = false;
    }

    var tokenRevoked = false;
    try {
      await messaging.deleteToken();
      tokenRevoked = true;
    } on Object {
      // A successful backend DELETE already removed delivery to this account.
    }
    if (!unregistered && !tokenRevoked) {
      _signingOut = false;
      throw const PushLogoutBlocked();
    }

    try {
      await display.clear();
    } on Object {
      // FCM server registration/token revocation remains the safety boundary.
    }
    _registeredUid = null;
    _registeredToken = null;
    _latestToken = null;
    _hasPendingTap = false;
    _pendingAlertId = null;
    _logoutPrepared = true;
    return unregistered
        ? PushLogoutCleanup.unregistered
        : PushLogoutCleanup.tokenRevokedAfterUnregisterFailure;
  }

  void resumeAfterFailedSignOut() {
    _signingOut = false;
    _logoutPrepared = false;
    unawaited(reconcile());
  }

  Future<void> dispose() async {
    _disposed = true;
    await Future.wait([
      if (_authSubscription != null) _authSubscription!.cancel(),
      if (_tokenSubscription != null) _tokenSubscription!.cancel(),
      if (_foregroundSubscription != null) _foregroundSubscription!.cancel(),
      if (_openedSubscription != null) _openedSubscription!.cancel(),
    ]);
  }
}
