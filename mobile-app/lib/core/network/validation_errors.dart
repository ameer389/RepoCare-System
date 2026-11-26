import 'package:dio/dio.dart';

/// Structured 422 field paths. Messages stay in the UI localization layer.
Map<String, int?> validationFields(Object error) {
  if (error is! DioException || error.response?.statusCode != 422) {
    return const {};
  }
  final body = error.response?.data;
  if (body is! Map || body['errors'] is! List) return const {};
  final fields = <String, int?>{};
  for (final entry in body['errors'] as List) {
    if (entry is! Map || entry['field'] is! String) continue;
    final path = entry['field'] as String;
    final match = RegExp(r'^([A-Za-z]+)(?:\[(\d+)\])?$').firstMatch(path);
    if (match != null) {
      fields[match.group(1)!] = int.tryParse(match.group(2) ?? '');
    }
  }
  return fields;
}
