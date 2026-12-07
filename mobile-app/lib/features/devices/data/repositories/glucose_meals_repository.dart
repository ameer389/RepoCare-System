import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../models/glucose_meal_models.dart';
import '../models/google_health_models.dart' show asJsonMap;

// Meal intelligence endpoints (/glucose/meals/**). Every call uses the signed-in
// user's token; nothing here is cached on the device.
class GlucoseMealsRepository {
  const GlucoseMealsRepository(this._dioClient);

  final DioClient _dioClient;

  static const _base = '/glucose/meals';

  Future<List<MealItem>> getMeals() async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(_base),
    );
    final raw = data['meals'];
    return List.unmodifiable(
      (raw is List ? raw : const [])
          .map(MealItem.fromJson)
          .whereType<MealItem>(),
    );
  }

  Future<MealItem> createMeal(String name) async {
    final data = await _send(
      () => _dioClient.dio.post<Map<String, dynamic>>(
        _base,
        data: {'name': name},
      ),
    );
    return MealItem.fromJson(data) ??
        (throw const MealException(MealErrorKind.unexpected));
  }

  Future<MealItem> updateMeal(
    String mealId, {
    String? name,
    bool? archived,
  }) async {
    final data = await _send(
      () => _dioClient.dio.patch<Map<String, dynamic>>(
        '$_base/$mealId',
        data: {'name': ?name, 'archived': ?archived},
      ),
    );
    return MealItem.fromJson(data) ??
        (throw const MealException(MealErrorKind.unexpected));
  }

  Future<List<MealLogItem>> getLogs() async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>('$_base/logs'),
    );
    final raw = data['logs'];
    return List.unmodifiable(
      (raw is List ? raw : const [])
          .map(MealLogItem.fromJson)
          .whereType<MealLogItem>(),
    );
  }

  // [requestId] makes a retry safe: the same id never creates a second log.
  Future<MealLogItem> createLog({
    required String requestId,
    required String mealId,
    required DateTime eatenAt,
    double? carbsGrams,
    String? note,
    String? suggestionToken,
  }) async {
    final data = await _send(
      () => _dioClient.dio.post<Map<String, dynamic>>(
        '$_base/logs',
        data: {
          'requestId': requestId,
          'mealId': mealId,
          'eatenAt': eatenAt.toUtc().toIso8601String(),
          'carbsGrams': ?carbsGrams,
          'note': ?note,
          'suggestionToken': ?suggestionToken,
        },
      ),
    );
    return MealLogItem.fromJson(data['log']) ??
        (throw const MealException(MealErrorKind.unexpected));
  }

  Future<MealLogItem> updateLog(
    String logId, {
    String? mealId,
    DateTime? eatenAt,
    double? carbsGrams,
    bool clearCarbs = false,
  }) async {
    final data = await _send(
      () => _dioClient.dio.patch<Map<String, dynamic>>(
        '$_base/logs/$logId',
        data: {
          'mealId': ?mealId,
          'eatenAt': ?eatenAt?.toUtc().toIso8601String(),
          'carbsGrams': ?carbsGrams,
          if (clearCarbs) 'clearCarbs': true,
        },
      ),
    );
    return MealLogItem.fromJson(data) ??
        (throw const MealException(MealErrorKind.unexpected));
  }

  Future<void> deleteLog(String logId) => _send(
    () => _dioClient.dio.delete<Map<String, dynamic>>('$_base/logs/$logId'),
    allowEmpty: true,
  );

  Future<MealResponse> getResponse(String logId) async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        '$_base/logs/$logId/response',
      ),
    );
    return MealResponse.fromJson(data) ??
        (throw const MealException(MealErrorKind.unexpected));
  }

  Future<MealComparison> getComparison(String mealId, String logId) async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        '$_base/$mealId/comparison',
        queryParameters: {'referenceLogId': logId},
      ),
    );
    return MealComparison.fromJson(data) ??
        (throw const MealException(MealErrorKind.unexpected));
  }

  Future<void> setContext(
    String logId, {
    required String answer,
    DateTime? foodAt,
    String? description,
    List<String> factors = const [],
    String? note,
    bool viaQuestion = false,
  }) => _send(
    () => _dioClient.dio.put<Map<String, dynamic>>(
      '$_base/logs/$logId/context',
      data: {
        'answer': answer,
        'foodAt': ?foodAt?.toUtc().toIso8601String(),
        'description': ?description,
        if (factors.isNotEmpty) 'factors': factors,
        'note': ?note,
        'viaQuestion': viaQuestion,
      },
    ),
  );

  Future<void> skipQuestion(String logId) => _send(
    () => _dioClient.dio.post<Map<String, dynamic>>(
      '$_base/logs/$logId/question/skip',
    ),
  );

  Future<MealPrompts> getPrompts() async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>('$_base/prompts'),
    );
    return MealPrompts.fromJson(data);
  }

  // NOT_A_MEAL or SKIPPED.
  Future<void> decide(String token, String decision) => _send(
    () => _dioClient.dio.post<Map<String, dynamic>>(
      '$_base/suggestions/$token/decision',
      data: {'decision': decision},
    ),
    allowEmpty: true,
  );

  Future<void> link(String token, String logId) => _send(
    () => _dioClient.dio.post<Map<String, dynamic>>(
      '$_base/suggestions/$token/link',
      data: {'logId': logId},
    ),
  );

  Future<bool> setPromptsEnabled(bool enabled) async {
    final data = await _send(
      () => _dioClient.dio.put<Map<String, dynamic>>(
        '$_base/preferences',
        data: {'promptsEnabled': enabled},
      ),
    );
    return data['promptsEnabled'] != false;
  }

  Future<Map<String, dynamic>> _send(
    Future<Response<Map<String, dynamic>>> Function() request, {
    bool allowEmpty = false,
  }) async {
    try {
      final response = await request();
      final envelope = response.data ?? const <String, dynamic>{};
      if (envelope['success'] != true) {
        throw const MealException(MealErrorKind.unexpected);
      }
      final data = envelope['data'];
      if (data is Map) {
        return asJsonMap(data);
      }
      if (allowEmpty || data == null) {
        return const <String, dynamic>{};
      }
      throw const MealException(MealErrorKind.unexpected);
    } on DioException catch (error) {
      throw MealException.fromDio(error);
    }
  }
}
