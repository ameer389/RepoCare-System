import '../datasources/notification_registration_remote_datasource.dart';

class NotificationRegistrationRepository {
  const NotificationRegistrationRepository(this._remote);

  final NotificationRegistrationRemoteDatasource _remote;

  Future<void> register({
    required String installationId,
    required String fcmToken,
  }) => _remote.register(installationId: installationId, fcmToken: fcmToken);

  Future<void> unregister(String installationId) =>
      _remote.unregister(installationId);
}
