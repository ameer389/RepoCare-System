import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/alert_response.dart';
import '../models/get_alerts_response.dart';
import '../models/update_alert_status_request.dart';

class AlertsRemoteDatasource {
  const AlertsRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<GetAlertsResponse> getAlerts() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/alerts');
    final envelope = ApiResponse<GetAlertsResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => GetAlertsResponse.fromJson(_asMap(json)),
    );

    final alerts = envelope.data;
    if (!envelope.success || alerts == null) {
      throw StateError('Alerts response did not include alert data.');
    }
    return alerts;
  }

  Future<AlertResponse> updateAlertStatus(
    String alertId,
    UpdateAlertStatusRequest request,
  ) async {
    final response = await _dioClient.dio.patch<Map<String, dynamic>>(
      '/alerts/${Uri.encodeComponent(alertId)}/status',
      data: request.toJson(),
    );
    final envelope = ApiResponse<AlertResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => AlertResponse.fromJson(_asMap(json)),
    );

    final alert = envelope.data;
    if (!envelope.success || alert == null) {
      throw StateError('Alert status response did not include alert data.');
    }
    return alert;
  }

  static Map<String, dynamic> _asMap(Object? value) {
    if (value is Map<String, dynamic>) {
      return value;
    }
    if (value is Map) {
      return Map<String, dynamic>.from(value);
    }
    return const <String, dynamic>{};
  }
}
