import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';

class NotificationRegistrationRemoteDatasource {
  const NotificationRegistrationRemoteDatasource(this._client);

  final DioClient _client;

  Future<void> register({
    required String installationId,
    required String fcmToken,
  }) async {
    final response = await _client.dio.put<Map<String, dynamic>>(
      '/notifications/registration',
      data: {
        'installationId': installationId,
        'fcmToken': fcmToken,
        'platform': 'ANDROID',
      },
    );
    _requireSuccess(response.data);
  }

  Future<void> unregister(String installationId) async {
    final response = await _client.dio.delete<Map<String, dynamic>>(
      '/notifications/registration/${Uri.encodeComponent(installationId)}',
    );
    _requireSuccess(response.data);
  }

  void _requireSuccess(Map<String, dynamic>? json) {
    final envelope = ApiResponse<Object?>.fromJson(
      json ?? const <String, dynamic>{},
      (data) => data,
    );
    if (!envelope.success) {
      throw StateError('Notification registration request failed.');
    }
  }
}
