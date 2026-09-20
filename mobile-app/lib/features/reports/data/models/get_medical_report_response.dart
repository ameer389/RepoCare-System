import 'biomarker_response.dart';

class GetMedicalReportResponse {
  const GetMedicalReportResponse({
    required this.reportId,
    required this.reportName,
    required this.reportType,
    required this.detectedReportTypes,
    required this.status,
    required this.reportDate,
    required this.uploadedAt,
    required this.biomarkers,
    this.processedAt,
  });

  final String reportId;
  final String reportName;
  final String reportType;
  final List<String> detectedReportTypes;
  final String status;
  final String reportDate;
  final String uploadedAt;
  final String? processedAt;
  final List<BiomarkerResponse> biomarkers;

  factory GetMedicalReportResponse.fromJson(Map<String, dynamic> json) {
    final biomarkers = json['biomarkers'];

    return GetMedicalReportResponse(
      reportId: json['reportId'] as String? ?? '',
      reportName: json['reportName'] as String? ?? '',
      reportType: json['reportType'] as String? ?? '',
      detectedReportTypes: _stringList(json['detectedReportTypes']),
      status: json['status'] as String? ?? '',
      reportDate: json['reportDate'] as String? ?? '',
      uploadedAt: json['uploadedAt'] as String? ?? '',
      processedAt: json['processedAt'] as String?,
      biomarkers: biomarkers is List
          ? biomarkers
                .whereType<Map<String, dynamic>>()
                .map(BiomarkerResponse.fromJson)
                .toList(growable: false)
          : const [],
    );
  }

  GetMedicalReportResponse copyWith({
    String? reportId,
    String? reportName,
    String? reportType,
    List<String>? detectedReportTypes,
    String? status,
    String? reportDate,
    String? uploadedAt,
    String? processedAt,
    List<BiomarkerResponse>? biomarkers,
    bool clearProcessedAt = false,
  }) {
    return GetMedicalReportResponse(
      reportId: reportId ?? this.reportId,
      reportName: reportName ?? this.reportName,
      reportType: reportType ?? this.reportType,
      detectedReportTypes: detectedReportTypes ?? this.detectedReportTypes,
      status: status ?? this.status,
      reportDate: reportDate ?? this.reportDate,
      uploadedAt: uploadedAt ?? this.uploadedAt,
      processedAt: clearProcessedAt ? null : processedAt ?? this.processedAt,
      biomarkers: biomarkers ?? this.biomarkers,
    );
  }
}

List<String> _stringList(Object? value) {
  if (value is! List) {
    return const [];
  }

  return value.whereType<String>().toList(growable: false);
}
