// Mirrors the documented /health-summary DTO.
class HealthSummaryModel {
  const HealthSummaryModel({
    required this.overallStatus,
    required this.latestSummary,
    this.healthScore,
    this.latestReportId,
    this.latestReportDate,
    this.latestBiomarkers = const [],
    this.activeAlerts = const [],
    this.connectedDevices = const [],
    this.lastSensorSync,
    this.lastUpdated,
  });

  final int? healthScore;
  final String overallStatus;
  final String latestSummary;
  final String? latestReportId;
  final String? latestReportDate;
  final List<BiomarkerHighlightModel> latestBiomarkers;
  final List<HealthAlertSummaryModel> activeAlerts;
  final List<ConnectedDeviceSummaryModel> connectedDevices;
  final String? lastSensorSync;
  final String? lastUpdated;

  // Nullable score and dates represent incomplete backend data, not zeroes.
  factory HealthSummaryModel.fromJson(Map<String, dynamic> json) {
    return HealthSummaryModel(
      healthScore: json['healthScore'] as int?,
      overallStatus: json['overallStatus'] as String? ?? '',
      latestSummary: json['latestSummary'] as String? ?? '',
      latestReportId: json['latestReportId'] as String?,
      latestReportDate: json['latestReportDate'] as String?,
      latestBiomarkers: _modelList(
        json['latestBiomarkers'],
        BiomarkerHighlightModel.fromJson,
      ),
      activeAlerts: _modelList(
        json['activeAlerts'],
        HealthAlertSummaryModel.fromJson,
      ),
      connectedDevices: _modelList(
        json['connectedDevices'],
        ConnectedDeviceSummaryModel.fromJson,
      ),
      lastSensorSync: json['lastSensorSync'] as String?,
      lastUpdated: json['lastUpdated'] as String?,
    );
  }

  bool get isIncomplete {
    return healthScore == null || overallStatus.toUpperCase() == 'INCOMPLETE';
  }
}

// Preserve backend comparator semantics for bounded biomarker values.
class BiomarkerHighlightModel {
  const BiomarkerHighlightModel({
    required this.code,
    required this.displayName,
    required this.value,
    required this.valueComparator,
    required this.unit,
    required this.flag,
    required this.sourceReportId,
    required this.reportDate,
  });

  final String code;
  final String displayName;
  final String value;
  final String valueComparator;
  final String unit;
  final String flag;
  final String sourceReportId;
  final String reportDate;

  factory BiomarkerHighlightModel.fromJson(Map<String, dynamic> json) {
    return BiomarkerHighlightModel(
      code: json['code'] as String? ?? '',
      displayName: json['displayName'] as String? ?? '',
      value: _stringValue(json['value']),
      valueComparator: json['valueComparator'] as String? ?? '',
      unit: json['unit'] as String? ?? '',
      flag: json['flag'] as String? ?? '',
      sourceReportId: json['sourceReportId'] as String? ?? '',
      reportDate: json['reportDate'] as String? ?? '',
    );
  }
}

class HealthAlertSummaryModel {
  const HealthAlertSummaryModel({
    required this.alertId,
    required this.title,
    required this.message,
    required this.severity,
    required this.sourceType,
    required this.sourceId,
  });

  final String alertId;
  final String title;
  final String message;
  final String severity;
  final String sourceType;
  final String sourceId;

  factory HealthAlertSummaryModel.fromJson(Map<String, dynamic> json) {
    return HealthAlertSummaryModel(
      alertId: json['alertId'] as String? ?? '',
      title: json['title'] as String? ?? '',
      message: json['message'] as String? ?? '',
      severity: json['severity'] as String? ?? '',
      sourceType: json['sourceType'] as String? ?? '',
      sourceId: json['sourceId'] as String? ?? '',
    );
  }
}

class ConnectedDeviceSummaryModel {
  const ConnectedDeviceSummaryModel({
    required this.deviceId,
    required this.deviceName,
    required this.lastSyncAt,
    required this.status,
  });

  final String deviceId;
  final String deviceName;
  final String lastSyncAt;
  final String status;

  factory ConnectedDeviceSummaryModel.fromJson(Map<String, dynamic> json) {
    return ConnectedDeviceSummaryModel(
      deviceId: json['deviceId'] as String? ?? '',
      deviceName: json['deviceName'] as String? ?? '',
      lastSyncAt: json['lastSyncAt'] as String? ?? '',
      status: json['status'] as String? ?? '',
    );
  }
}

// Missing collections are valid while a dashboard is still incomplete.
List<T> _modelList<T>(
  Object? value,
  T Function(Map<String, dynamic> json) fromJson,
) {
  if (value is! List) {
    return const [];
  }

  return value
      .whereType<Map<String, dynamic>>()
      .map(fromJson)
      .toList(growable: false);
}

String _stringValue(Object? value) {
  if (value == null) {
    return '';
  }

  return value.toString();
}
