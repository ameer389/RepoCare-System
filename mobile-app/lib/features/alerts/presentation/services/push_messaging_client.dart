import 'package:firebase_messaging/firebase_messaging.dart';

class PushEnvelope {
  const PushEnvelope({required this.data, this.messageId});

  final Map<String, String> data;
  final String? messageId;

  String? get alertId {
    final id = data['alertId']?.trim();
    return id == null || id.isEmpty || id.length > 256 ? null : id;
  }
}

abstract class PushMessagingClient {
  Stream<PushEnvelope> get foregroundMessages;
  Stream<PushEnvelope> get openedMessages;
  Stream<String> get tokenRefreshes;

  Future<PushEnvelope?> getInitialMessage();
  Future<bool> hasPermission();
  Future<bool> requestPermission();
  Future<String?> getToken();
  Future<void> deleteToken();
}

class FirebasePushMessagingClient implements PushMessagingClient {
  FirebasePushMessagingClient(this._messaging);

  final FirebaseMessaging _messaging;

  @override
  Stream<PushEnvelope> get foregroundMessages =>
      FirebaseMessaging.onMessage.map(_fromRemoteMessage);

  @override
  Stream<PushEnvelope> get openedMessages =>
      FirebaseMessaging.onMessageOpenedApp.map(_fromRemoteMessage);

  @override
  Stream<String> get tokenRefreshes => _messaging.onTokenRefresh;

  @override
  Future<PushEnvelope?> getInitialMessage() async {
    final message = await _messaging.getInitialMessage();
    return message == null ? null : _fromRemoteMessage(message);
  }

  @override
  Future<bool> hasPermission() async {
    final settings = await _messaging.getNotificationSettings();
    return _isAllowed(settings.authorizationStatus);
  }

  @override
  Future<bool> requestPermission() async {
    final settings = await _messaging.requestPermission(
      alert: true,
      badge: false,
      sound: true,
      criticalAlert: false,
      provisional: false,
    );
    return _isAllowed(settings.authorizationStatus);
  }

  @override
  Future<String?> getToken() => _messaging.getToken();

  @override
  Future<void> deleteToken() => _messaging.deleteToken();

  bool _isAllowed(AuthorizationStatus status) =>
      status == AuthorizationStatus.authorized ||
      status == AuthorizationStatus.provisional;

  PushEnvelope _fromRemoteMessage(RemoteMessage message) => PushEnvelope(
    data: {
      for (final entry in message.data.entries)
        if (entry.value is String) entry.key: entry.value as String,
    },
    messageId: message.messageId,
  );
}

@pragma('vm:entry-point')
Future<void> healthPushBackgroundHandler(RemoteMessage message) async {
  // Android displays the backend's generic notification payload itself.
  // No navigation, local notification, or backend access runs in this isolate.
}
