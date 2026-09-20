class BiomarkerResponse {
  const BiomarkerResponse({
    required this.code,
    required this.displayName,
    required this.panelType,
    required this.referenceRule,
    required this.order,
    this.value,
    this.valueComparator,
    this.unit,
    this.referenceMin,
    this.referenceMax,
    this.flag,
  });

  final String code;
  final String displayName;
  final String panelType;
  final double? value;
  final String? valueComparator;
  final String? unit;
  final double? referenceMin;
  final double? referenceMax;
  final String referenceRule;
  final String? flag;
  final int order;

  factory BiomarkerResponse.fromJson(Map<String, dynamic> json) {
    return BiomarkerResponse(
      code: json['code'] as String? ?? '',
      displayName: json['displayName'] as String? ?? '',
      panelType: json['panelType'] as String? ?? '',
      value: _doubleOrNull(json['value']),
      valueComparator: json['valueComparator'] as String?,
      unit: json['unit'] as String?,
      referenceMin: _doubleOrNull(json['referenceMin']),
      referenceMax: _doubleOrNull(json['referenceMax']),
      referenceRule: json['referenceRule'] as String? ?? 'NONE',
      flag: json['flag'] as String?,
      order: (json['order'] as num?)?.toInt() ?? 0,
    );
  }
}

double? _doubleOrNull(Object? value) {
  if (value is num) {
    return value.toDouble();
  }
  if (value is String) {
    return double.tryParse(value);
  }

  return null;
}
