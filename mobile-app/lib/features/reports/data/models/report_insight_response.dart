class ReportInsightResponse {
  const ReportInsightResponse({
    required this.insightId,
    required this.reportId,
    required this.summary,
    required this.abnormalFindings,
    required this.riskLevel,
    required this.generatedAt,
    required this.updatedAt,
    this.recommendedFollowUp,
  });

  final String insightId;
  final String reportId;
  final String summary;
  final List<AbnormalFindingResponse> abnormalFindings;
  final String? recommendedFollowUp;
  final String riskLevel;
  final String generatedAt;
  final String updatedAt;

  factory ReportInsightResponse.fromJson(Map<String, dynamic> json) {
    final findings = json['abnormalFindings'];

    return ReportInsightResponse(
      insightId: json['insightId'] as String? ?? '',
      reportId: json['reportId'] as String? ?? '',
      summary: json['summary'] as String? ?? '',
      abnormalFindings: findings is List
          ? findings
                .whereType<Map<String, dynamic>>()
                .map(AbnormalFindingResponse.fromJson)
                .toList(growable: false)
          : const [],
      recommendedFollowUp: json['recommendedFollowUp'] as String?,
      riskLevel: json['riskLevel'] as String? ?? 'UNKNOWN',
      generatedAt: json['generatedAt'] as String? ?? '',
      updatedAt: json['updatedAt'] as String? ?? '',
    );
  }
}

class AbnormalFindingResponse {
  const AbnormalFindingResponse({
    required this.biomarkerCode,
    required this.displayName,
    required this.flag,
    required this.message,
  });

  final String biomarkerCode;
  final String displayName;
  final String flag;
  final String message;

  factory AbnormalFindingResponse.fromJson(Map<String, dynamic> json) {
    return AbnormalFindingResponse(
      biomarkerCode: json['biomarkerCode'] as String? ?? '',
      displayName: json['displayName'] as String? ?? '',
      flag: json['flag'] as String? ?? '',
      message: json['message'] as String? ?? '',
    );
  }
}
