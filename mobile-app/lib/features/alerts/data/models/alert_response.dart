enum AlertSeverity {
  low('LOW'),
  medium('MEDIUM'),
  high('HIGH'),
  unknown('UNKNOWN');

  const AlertSeverity(this.apiValue);

  final String apiValue;

  static AlertSeverity fromApiValue(String value) {
    return switch (value.trim().toUpperCase()) {
      'LOW' => AlertSeverity.low,
      'MEDIUM' => AlertSeverity.medium,
      'HIGH' => AlertSeverity.high,
      _ => AlertSeverity.unknown,
    };
  }
}

enum AlertSourceType {
  system('SYSTEM'),
  profile('PROFILE'),
  medicalReport('MEDICAL_REPORT'),
  sensorReading('SENSOR_READING'),
  device('DEVICE'),
  mealAnalysis('MEAL_ANALYSIS'),
  unknown('UNKNOWN');

  const AlertSourceType(this.apiValue);

  final String apiValue;

  static AlertSourceType fromApiValue(String value) {
    return switch (value.trim().toUpperCase()) {
      'SYSTEM' => AlertSourceType.system,
      'PROFILE' => AlertSourceType.profile,
      'MEDICAL_REPORT' => AlertSourceType.medicalReport,
      'SENSOR_READING' => AlertSourceType.sensorReading,
      'DEVICE' => AlertSourceType.device,
      'MEAL_ANALYSIS' => AlertSourceType.mealAnalysis,
      _ => AlertSourceType.unknown,
    };
  }
}

enum AlertStatus {
  unread('UNREAD'),
  read('READ'),
  dismissed('DISMISSED'),
  unknown('UNKNOWN');

  const AlertStatus(this.apiValue);

  final String apiValue;

  static AlertStatus fromApiValue(String value) {
    return switch (value.trim().toUpperCase()) {
      'UNREAD' => AlertStatus.unread,
      'READ' => AlertStatus.read,
      'DISMISSED' => AlertStatus.dismissed,
      _ => AlertStatus.unknown,
    };
  }
}

class AlertResponse {
  const AlertResponse({
    required this.alertId,
    required this.reasonCode,
    required this.title,
    required this.message,
    required this.severity,
    required this.sourceType,
    required this.sourceId,
    required this.status,
    required this.createdAt,
    required this.readAt,
    required this.dismissedAt,
    required this.updatedAt,
  });

  final String alertId;
  final String reasonCode;
  final String title;
  final String message;
  final AlertSeverity severity;
  final AlertSourceType sourceType;
  final String? sourceId;
  final AlertStatus status;
  final DateTime createdAt;
  final DateTime? readAt;
  final DateTime? dismissedAt;
  final DateTime updatedAt;

  bool get isUnread => status == AlertStatus.unread;

  String? get navigableReportId {
    final id = sourceId?.trim();
    if (sourceType != AlertSourceType.medicalReport ||
        id == null ||
        id.isEmpty) {
      return null;
    }
    return id;
  }

  factory AlertResponse.fromJson(Map<String, dynamic> json) {
    return AlertResponse(
      alertId: _requiredString(json, 'alertId'),
      reasonCode: _requiredString(json, 'reasonCode'),
      title: _requiredString(json, 'title'),
      message: _requiredString(json, 'message'),
      severity: AlertSeverity.fromApiValue(_requiredString(json, 'severity')),
      sourceType: AlertSourceType.fromApiValue(
        _requiredString(json, 'sourceType'),
      ),
      sourceId: json['sourceId'] as String?,
      status: AlertStatus.fromApiValue(_requiredString(json, 'status')),
      createdAt: DateTime.parse(_requiredString(json, 'createdAt')),
      readAt: _nullableTimestamp(json['readAt']),
      dismissedAt: _nullableTimestamp(json['dismissedAt']),
      updatedAt: DateTime.parse(_requiredString(json, 'updatedAt')),
    );
  }
}

String _requiredString(Map<String, dynamic> json, String key) {
  final value = json[key];
  if (value is! String) {
    throw FormatException('Alert field $key must be a string.');
  }
  return value;
}

DateTime? _nullableTimestamp(Object? value) {
  if (value == null) {
    return null;
  }
  if (value is! String) {
    throw const FormatException('Alert timestamp must be a string or null.');
  }
  return DateTime.parse(value);
}
