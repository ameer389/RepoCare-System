class ReportInsightResponse {
  const ReportInsightResponse({
    required this.insightId,
    required this.reportId,
    required this.language,
    required this.summary,
    required this.biomarkerExplanations,
    required this.abnormalFindings,
    required this.sourceAttribution,
    required this.knowledgeVersion,
    required this.generatedAt,
    required this.updatedAt,
    this.recommendedFollowUp,
  });

  final String insightId;
  final String reportId;
  final String language;
  final String summary;
  final List<BiomarkerExplanationResponse> biomarkerExplanations;
  final List<AbnormalFindingResponse> abnormalFindings;
  final String? recommendedFollowUp;
  final String sourceAttribution;
  final String knowledgeVersion;
  final String generatedAt;
  final String updatedAt;

  factory ReportInsightResponse.fromJson(Map<String, dynamic> json) {
    final findings = json['abnormalFindings'];
    final explanations = json['biomarkerExplanations'];

    return ReportInsightResponse(
      insightId: json['insightId'] as String? ?? '',
      reportId: json['reportId'] as String? ?? '',
      language: json['language'] as String? ?? 'en',
      summary: json['summary'] as String? ?? '',
      biomarkerExplanations: explanations is List
          ? explanations
                .whereType<Map<String, dynamic>>()
                .map(BiomarkerExplanationResponse.fromJson)
                .toList(growable: false)
          : const [],
      abnormalFindings: findings is List
          ? findings
                .whereType<Map<String, dynamic>>()
                .map(AbnormalFindingResponse.fromJson)
                .toList(growable: false)
          : const [],
      recommendedFollowUp: json['recommendedFollowUp'] as String?,
      sourceAttribution: json['sourceAttribution'] as String? ?? '',
      knowledgeVersion: json['knowledgeVersion'] as String? ?? '',
      generatedAt: json['generatedAt'] as String? ?? '',
      updatedAt: json['updatedAt'] as String? ?? '',
    );
  }
}

class BiomarkerExplanationResponse {
  const BiomarkerExplanationResponse({
    required this.code,
    required this.displayName,
    required this.flag,
    required this.about,
    required this.meaning,
  });

  final String code;
  final String displayName;
  final String? flag;
  final String about;
  final String meaning;

  factory BiomarkerExplanationResponse.fromJson(Map<String, dynamic> json) {
    final rawFlag = json['flag'];
    return BiomarkerExplanationResponse(
      code: json['code'] as String? ?? '',
      displayName: json['displayName'] as String? ?? '',
      flag: rawFlag == 'LOW' || rawFlag == 'NORMAL' || rawFlag == 'HIGH'
          ? rawFlag as String
          : null,
      about: json['about'] as String? ?? '',
      meaning: json['meaning'] as String? ?? '',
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
