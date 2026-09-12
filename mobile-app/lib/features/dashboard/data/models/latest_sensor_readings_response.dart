// Mirrors the documented /sensor-readings/latest DTO.
class GetLatestSensorReadingsResponse {
  const GetLatestSensorReadingsResponse({this.latestReadings = const []});

  final List<SensorReadingModel> latestReadings;

  factory GetLatestSensorReadingsResponse.fromJson(Map<String, dynamic> json) {
    final readings = json['latestReadings'];

    return GetLatestSensorReadingsResponse(
      latestReadings: readings is List
          ? readings
                .whereType<Map<String, dynamic>>()
                .map(SensorReadingModel.fromJson)
                .toList(growable: false)
          : const [],
    );
  }
}

// Raw reading values are displayed, not medically interpreted, by Flutter.
class SensorReadingModel {
  const SensorReadingModel({
    required this.readingId,
    required this.deviceId,
    required this.deviceName,
    required this.readingType,
    required this.value,
    required this.unit,
    required this.quality,
    required this.source,
    required this.recordedAt,
    required this.receivedAt,
    required this.syncBatchId,
  });

  final String readingId;
  final String deviceId;
  final String deviceName;
  final String readingType;
  final Object? value;
  final String unit;
  final String quality;
  final String source;
  final String recordedAt;
  final String receivedAt;
  final String syncBatchId;

  factory SensorReadingModel.fromJson(Map<String, dynamic> json) {
    return SensorReadingModel(
      readingId: json['readingId'] as String? ?? '',
      deviceId: json['deviceId'] as String? ?? '',
      deviceName: json['deviceName'] as String? ?? '',
      readingType: json['readingType'] as String? ?? '',
      value: json['value'],
      unit: json['unit'] as String? ?? '',
      quality: json['quality'] as String? ?? '',
      source: json['source'] as String? ?? '',
      recordedAt: json['recordedAt'] as String? ?? '',
      receivedAt: json['receivedAt'] as String? ?? '',
      syncBatchId: json['syncBatchId'] as String? ?? '',
    );
  }
}
