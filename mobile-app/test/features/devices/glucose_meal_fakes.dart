import 'package:mobile/features/devices/data/models/glucose_meal_models.dart';
import 'package:mobile/features/devices/data/repositories/glucose_meals_repository.dart';

// In-memory meal backend for widget tests. Synthetic meals and values only.
class FakeGlucoseMealsRepository implements GlucoseMealsRepository {
  FakeGlucoseMealsRepository({
    this.promptsJson,
    this.promptsError,
    this.meals = const [],
    this.logs = const [],
    this.responseJson,
    this.comparisonJson,
  });

  Map<String, dynamic>? promptsJson;
  MealException? promptsError;
  List<MealItem> meals;
  List<MealLogItem> logs;
  Map<String, dynamic>? responseJson;
  Map<String, dynamic>? comparisonJson;
  // Errors for the next createLog calls (consumed in order).
  List<MealException> createLogErrors = [];
  MealException? responseError;

  final List<String> calls = [];
  final List<Map<String, Object?>> createdLogs = [];

  @override
  Future<MealPrompts> getPrompts() async {
    calls.add('prompts');
    final error = promptsError;
    if (error != null) {
      throw error;
    }
    return MealPrompts.fromJson(
      promptsJson ?? const {'promptsEnabled': true, 'suggestions': []},
    );
  }

  @override
  Future<void> decide(String token, String decision) async {
    calls.add('decide:$token:$decision');
    final current = Map<String, dynamic>.from(promptsJson ?? const {});
    current['suggestions'] = (current['suggestions'] as List? ?? const [])
        .where((s) => (s as Map)['token'] != token)
        .toList();
    promptsJson = current;
  }

  @override
  Future<void> link(String token, String logId) async {
    calls.add('link:$token:$logId');
  }

  @override
  Future<void> skipQuestion(String logId) async {
    calls.add('skip:$logId');
    final current = Map<String, dynamic>.from(promptsJson ?? const {});
    current['question'] = null;
    promptsJson = current;
  }

  @override
  Future<bool> setPromptsEnabled(bool enabled) async {
    calls.add('prompts-enabled:$enabled');
    final current = Map<String, dynamic>.from(promptsJson ?? const {});
    current['promptsEnabled'] = enabled;
    promptsJson = current;
    return enabled;
  }

  @override
  Future<List<MealItem>> getMeals() async {
    calls.add('meals');
    return meals;
  }

  @override
  Future<MealItem> createMeal(String name) async {
    calls.add('create-meal:$name');
    final meal = MealItem(
      mealId: 'meal-${meals.length + 1}-0000',
      name: name,
      archived: false,
    );
    meals = [...meals, meal];
    return meal;
  }

  @override
  Future<MealItem> updateMeal(
    String mealId, {
    String? name,
    bool? archived,
  }) async {
    calls.add('update-meal:$mealId:$name');
    return MealItem(mealId: mealId, name: name ?? '', archived: false);
  }

  @override
  Future<List<MealLogItem>> getLogs() async {
    calls.add('logs');
    return logs;
  }

  @override
  Future<MealLogItem> createLog({
    required String requestId,
    required String mealId,
    required DateTime eatenAt,
    double? carbsGrams,
    String? note,
    String? suggestionToken,
  }) async {
    createdLogs.add({
      'requestId': requestId,
      'mealId': mealId,
      'eatenAt': eatenAt,
      'carbsGrams': carbsGrams,
      'suggestionToken': suggestionToken,
    });
    if (createLogErrors.isNotEmpty) {
      throw createLogErrors.removeAt(0);
    }
    return MealLogItem(
      logId: requestId,
      mealId: mealId,
      mealName: 'Synthetic meal',
      eatenAt: eatenAt,
      carbsGrams: carbsGrams,
    );
  }

  @override
  Future<MealLogItem> updateLog(
    String logId, {
    String? mealId,
    DateTime? eatenAt,
    double? carbsGrams,
    bool clearCarbs = false,
  }) async {
    calls.add('update-log:$logId:$carbsGrams:$clearCarbs');
    return MealLogItem(
      logId: logId,
      mealId: mealId ?? 'meal-1-0000',
      mealName: 'Synthetic meal',
      eatenAt: eatenAt ?? DateTime.utc(2026, 3, 10, 12),
      carbsGrams: carbsGrams,
    );
  }

  @override
  Future<void> deleteLog(String logId) async {
    calls.add('delete-log:$logId');
  }

  @override
  Future<MealResponse> getResponse(String logId) async {
    calls.add('response:$logId');
    final error = responseError;
    if (error != null) {
      throw error;
    }
    return MealResponse.fromJson(responseJson ?? syntheticResponseJson())!;
  }

  @override
  Future<MealComparison> getComparison(String mealId, String logId) async {
    calls.add('comparison:$mealId:$logId');
    return MealComparison.fromJson(
      comparisonJson ?? syntheticComparisonJson(),
    )!;
  }

  @override
  Future<void> setContext(
    String logId, {
    required String answer,
    DateTime? foodAt,
    String? description,
    List<String> factors = const [],
    String? note,
    bool viaQuestion = false,
  }) async {
    calls.add(
      'context:$logId:$answer:${foodAt != null}:${factors.join(',')}:$viaQuestion',
    );
  }
}

Map<String, dynamic> _point(String at, double mgDl, double offset) => {
  'at': at,
  'mgDl': mgDl,
  'offsetMinutes': offset,
};

// A synthetic response: meal at 12:00Z, 60 g recorded, next meal at 14:00Z.
Map<String, dynamic> syntheticResponseJson({
  String measurement = 'AVAILABLE',
  String context = 'KNOWN_OVERLAP',
  String provider = 'NIGHTSCOUT',
  bool noFood = false,
  bool withNextIntake = true,
  List<Map<String, dynamic>> insulin = const [],
  Map<String, dynamic>? question,
  String sourceEvidence = 'VALID',
  bool pending = false,
}) {
  return {
    'methodologyVersion': 'meal-response-2',
    'log': {
      'logId': 'log-0001-synthetic',
      'mealId': 'meal-1-0000',
      'mealName': 'Synthetic shawarma',
      'eatenAt': '2026-03-10T12:00:00Z',
      'carbsGrams': 60.0,
      'carbsOrigin': 'RECORDED',
      'origin': 'SUGGESTION',
      'sourceProvider': 'NIGHTSCOUT',
      'sourceEventAt': '2026-03-10T12:05:00Z',
      'recordedCarbsGrams': 60.0,
    },
    'provider': provider,
    'excludedSources': const [],
    'windowEnd': '2026-03-10T16:00:00Z',
    'measurement': measurement,
    'baseline': _point('2026-03-10T12:00:00Z', 120, 0),
    'milestones': [
      {
        'hour': 1,
        'status': 'AVAILABLE',
        'sample': _point('2026-03-10T13:00:00Z', 180, 60),
        'deltaMgDl': 60.0,
        'exclusion': null,
      },
      for (final hour in [2, 3, 4])
        pending
            ? {'hour': hour, 'status': 'PENDING', 'exclusion': 'PENDING'}
            : {
                'hour': hour,
                'status': 'AVAILABLE',
                'sample': _point(
                  '2026-03-10T1${hour + 2}:00:00Z',
                  200,
                  60.0 * hour,
                ),
                'deltaMgDl': 80.0,
                'exclusion': withNextIntake ? 'AFTER_NEXT_INTAKE' : null,
              },
    ],
    'full': {
      'minutes': 240.0,
      'readings': 48,
      'coveragePercent': 100.0,
      'peak': _point('2026-03-10T14:30:00Z', 265, 150),
      'peakDeltaMgDl': 145.0,
      'low': _point('2026-03-10T12:00:00Z', 120, 0),
      'sustainedHigh': true,
      'sustainedLow': false,
    },
    'usable': withNextIntake
        ? {
            'minutes': 120.0,
            'readings': 24,
            'coveragePercent': 100.0,
            'peak': _point('2026-03-10T13:30:00Z', 210, 90),
            'peakDeltaMgDl': 90.0,
            'sustainedHigh': false,
            'sustainedLow': false,
          }
        : null,
    'nextIntakeAt': withNextIntake ? '2026-03-10T14:00:00Z' : null,
    'nextIntakeKind': withNextIntake ? 'CONFIRMED_MEAL' : null,
    'priorIntake': false,
    'unknownTimeIntake': false,
    'context': context,
    'userReportedNoAdditionalFood': noFood,
    'userReportedFactors': false,
    'sourceEvidence': sourceEvidence,
    'insulin': insulin,
    'insulinComplete': false,
    'curve': [
      for (var m = -30; m <= 240; m += 5)
        _point(
          '2026-03-10T12:00:00Z',
          120.0 + (m > 0 ? m * 0.5 : 0),
          m.toDouble(),
        ),
    ],
    'question': question,
  };
}

Map<String, dynamic> syntheticComparisonJson({
  String status = 'COMPARED',
  String recurrence = 'RECURRING',
}) => {
  'methodologyVersion': 'meal-response-2',
  'status': status,
  'carbGroup': 'SIMILAR_CARBS',
  'carbsFrom': 50.0,
  'carbsTo': 70.0,
  'historyFrom': '2025-09-11T12:00:00Z',
  'groupSize': 5,
  'analyzed': 5,
  'hours': [
    for (var h = 1; h <= 4; h++)
      {
        'hour': h,
        'n': h == 1 ? 5 : 1,
        'noAdditionalFoodReported': h == 1 ? 4 : 0,
        'meanMgDl': h == 1 ? 182.0 : null,
        'meanDeltaMgDl': h == 1 ? 60.0 : null,
        'excluded': h == 1 ? <String, int>{} : {'AFTER_NEXT_INTAKE': 4},
      },
  ],
  'recurrence': [
    {
      'kind': 'HIGH',
      'status': recurrence,
      'affected': 4,
      'eligible': 5,
      'noAdditionalFoodReported': 4,
      'horizonHours': 4,
      'notEligible': {'AFTER_NEXT_INTAKE': 2},
    },
    {
      'kind': 'LOW',
      'status': 'NOT_RECURRING',
      'affected': 0,
      'eligible': 5,
      'noAdditionalFoodReported': 0,
      'horizonHours': 4,
      'notEligible': {'AFTER_NEXT_INTAKE': 2},
    },
  ],
};
