class DetectedFood {
  const DetectedFood({required this.name, this.category, this.confidence});

  final String name;
  final String? category;
  final double? confidence;

  factory DetectedFood.fromJson(Object? value) {
    if (value is! Map<String, dynamic> ||
        value['name'] is! String ||
        (value['name'] as String).trim().isEmpty) {
      throw const FormatException('Invalid detected food');
    }
    final confidence = value['confidence'];
    final category = value['category'];
    if (category != null && category is! String) {
      throw const FormatException('Invalid food category');
    }
    if (confidence != null && confidence is! num) {
      throw const FormatException('Invalid confidence');
    }
    return DetectedFood(
      name: value['name'] as String,
      category: category as String?,
      confidence: (confidence as num?)?.toDouble(),
    );
  }
}

class MealNote {
  const MealNote({
    required this.key,
    required this.kind,
    required this.text,
    required this.biomarker,
    required this.reportDate,
    required this.source,
  });

  final String key;
  final String kind;
  final String text;
  final String biomarker;
  final String reportDate;
  final String source;

  factory MealNote.fromJson(Object? value) {
    if (value is! Map<String, dynamic> ||
        value['key'] is! String ||
        value['kind'] is! String ||
        value['text'] is! String ||
        value['biomarker'] is! String ||
        value['reportDate'] is! String ||
        value['source'] is! String) {
      throw const FormatException('Invalid meal note');
    }
    return MealNote(
      key: value['key'] as String,
      kind: value['kind'] as String,
      text: value['text'] as String,
      biomarker: value['biomarker'] as String,
      reportDate: value['reportDate'] as String,
      source: value['source'] as String,
    );
  }
}

class MealAnalysis {
  const MealAnalysis({
    required this.mealId,
    required this.status,
    required this.detectedFoods,
    this.mealNotes = const [],
    required this.createdAt,
    required this.updatedAt,
    this.mealName,
    this.estimatedCalories,
    this.nutritionSummary,
    required this.riskLevel,
  });

  final String mealId;
  final String? mealName;
  final String status;
  final List<DetectedFood> detectedFoods;
  final List<MealNote> mealNotes;
  final int? estimatedCalories;
  final String? nutritionSummary;
  final String riskLevel;
  final DateTime createdAt;
  final DateTime updatedAt;

  bool get failed => status == 'FAILED';

  factory MealAnalysis.fromJson(Object? value) {
    if (value is! Map<String, dynamic>) {
      throw const FormatException('Invalid meal');
    }
    final id = value['mealId'];
    final status = value['status'];
    final foods = value['detectedFoods'];
    final notes = value['mealNotes'];
    final calories = value['estimatedCalories'];
    final summary = value['nutritionSummary'];
    final name = value['mealName'];
    final risk = value['riskLevel'];
    if (id is! String ||
        id.isEmpty ||
        (status != 'COMPLETED' && status != 'FAILED') ||
        foods is! List ||
        (notes != null && notes is! List) ||
        (calories != null && (calories is! num || calories < 0)) ||
        (summary != null && summary is! String) ||
        (name != null && name is! String) ||
        risk is! String) {
      throw const FormatException('Invalid meal fields');
    }
    final created = DateTime.tryParse(
      value['createdAt'] is String ? value['createdAt'] as String : '',
    );
    final updated = DateTime.tryParse(
      value['updatedAt'] is String ? value['updatedAt'] as String : '',
    );
    if (created == null || updated == null) {
      throw const FormatException('Invalid meal date');
    }
    return MealAnalysis(
      mealId: id,
      mealName: name as String?,
      status: status as String,
      detectedFoods: foods.map(DetectedFood.fromJson).toList(growable: false),
      mealNotes: notes == null
          ? const []
          : (notes as List).map(MealNote.fromJson).toList(growable: false),
      estimatedCalories: (calories as num?)?.toInt(),
      nutritionSummary: summary as String?,
      riskLevel: risk,
      createdAt: created,
      updatedAt: updated,
    );
  }
}
