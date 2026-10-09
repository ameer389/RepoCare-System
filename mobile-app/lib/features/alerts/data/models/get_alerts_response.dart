import 'alert_response.dart';

class GetAlertsResponse {
  const GetAlertsResponse({this.alerts = const []});

  final List<AlertResponse> alerts;

  factory GetAlertsResponse.fromJson(Map<String, dynamic> json) {
    final rawAlerts = json['alerts'];
    if (rawAlerts is! List) {
      return const GetAlertsResponse();
    }

    return GetAlertsResponse(
      alerts: rawAlerts
          .map((alert) => AlertResponse.fromJson(_asMap(alert)))
          .toList(growable: false),
    );
  }
}

Map<String, dynamic> _asMap(Object? value) {
  if (value is Map<String, dynamic>) {
    return value;
  }
  if (value is Map) {
    return Map<String, dynamic>.from(value);
  }
  throw const FormatException('Alert list item must be an object.');
}
