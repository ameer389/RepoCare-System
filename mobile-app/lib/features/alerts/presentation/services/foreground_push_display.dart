import 'package:flutter_local_notifications/flutter_local_notifications.dart';

abstract class ForegroundPushDisplay {
  Future<LocalNotificationLaunch?> initialize(void Function(String?) onTap);
  Future<void> showGeneric({String? alertId});
  Future<void> clear();
}

class LocalNotificationLaunch {
  const LocalNotificationLaunch(this.alertId);

  final String? alertId;
}

class AndroidForegroundPushDisplay implements ForegroundPushDisplay {
  AndroidForegroundPushDisplay(this._plugin);

  static const channelId = 'repocare_health_alerts';
  static const title = 'RepoCare Health Alert';
  static const body = 'New health information needs your attention.';

  final FlutterLocalNotificationsPlugin _plugin;
  int _nextNotificationId = 1;

  @override
  Future<LocalNotificationLaunch?> initialize(
    void Function(String?) onTap,
  ) async {
    final launch = await _plugin.getNotificationAppLaunchDetails();
    await _plugin.initialize(
      settings: const InitializationSettings(
        android: AndroidInitializationSettings('ic_stat_repocare'),
      ),
      onDidReceiveNotificationResponse: (response) => onTap(response.payload),
    );
    await _plugin
        .resolvePlatformSpecificImplementation<
          AndroidFlutterLocalNotificationsPlugin
        >()
        ?.createNotificationChannel(
          const AndroidNotificationChannel(
            channelId,
            'Health alerts',
            description: 'Generic RepoCare health alert notifications',
            importance: Importance.high,
          ),
        );
    return launch?.didNotificationLaunchApp == true
        ? LocalNotificationLaunch(launch?.notificationResponse?.payload)
        : null;
  }

  @override
  Future<void> showGeneric({String? alertId}) => _plugin.show(
    id: _nextNotificationId++,
    title: title,
    body: body,
    notificationDetails: const NotificationDetails(
      android: AndroidNotificationDetails(
        channelId,
        'Health alerts',
        channelDescription: 'Generic RepoCare health alert notifications',
        importance: Importance.high,
        priority: Priority.high,
        visibility: NotificationVisibility.private,
      ),
    ),
    payload: alertId,
  );

  @override
  Future<void> clear() => _plugin.cancelAll();
}
