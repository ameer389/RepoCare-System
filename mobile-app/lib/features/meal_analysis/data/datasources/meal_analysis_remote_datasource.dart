import 'dart:io';

import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../models/meal_analysis.dart';

class MealAnalysisRemoteDatasource {
  const MealAnalysisRemoteDatasource(this.client);
  final DioClient client;

  Map<String, dynamic> _envelope(Object? body) {
    if (body is! Map<String, dynamic> || body['success'] is! bool) {
      throw const FormatException('Invalid API response');
    }
    return body;
  }

  MealAnalysis _meal(Object? body) {
    final envelope = _envelope(body);
    if (envelope['success'] != true) {
      throw const FormatException('Unsuccessful meal response');
    }
    return MealAnalysis.fromJson(envelope['data']);
  }

  Future<MealAnalysis> analyze(
    File image, {
    String? mealName,
    String? notes,
  }) async {
    final fields = <String, dynamic>{
      'image': await MultipartFile.fromFile(
        image.path,
        filename: image.uri.pathSegments.last,
      ),
      if (mealName != null && mealName.trim().isNotEmpty)
        'mealName': mealName.trim(),
      if (notes != null && notes.trim().isNotEmpty) 'notes': notes.trim(),
    };
    try {
      final response = await client.dio.post<Object?>(
        '/meals/analyze',
        data: FormData.fromMap(fields),
        options: Options(
          contentType: 'multipart/form-data',
          receiveTimeout: const Duration(minutes: 2),
        ),
      );
      return _meal(response.data);
    } on DioException catch (error) {
      if (error.response?.statusCode == 422) {
        final body = error.response?.data;
        if (body is Map<String, dynamic> && body['success'] == false) {
          try {
            final meal = MealAnalysis.fromJson(body['data']);
            if (meal.failed) return meal;
          } on FormatException {
            /* A validation 422 has no persisted meal. */
          }
        }
      }
      rethrow;
    }
  }

  Future<List<MealAnalysis>> list() async {
    final response = await client.dio.get<Object?>('/meals');
    final envelope = _envelope(response.data);
    final data = envelope['data'];
    if (envelope['success'] != true ||
        data is! Map<String, dynamic> ||
        data['meals'] is! List) {
      throw const FormatException('Invalid meal history');
    }
    return (data['meals'] as List)
        .map(MealAnalysis.fromJson)
        .toList(growable: false);
  }

  Future<MealAnalysis> get(String id) async {
    final response = await client.dio.get<Object?>(
      '/meals/${Uri.encodeComponent(id)}',
    );
    return _meal(response.data);
  }

  Future<void> delete(String id) async {
    final response = await client.dio.delete<Object?>(
      '/meals/${Uri.encodeComponent(id)}',
    );
    if (_envelope(response.data)['success'] != true) {
      throw const FormatException('Delete was not confirmed');
    }
  }
}
