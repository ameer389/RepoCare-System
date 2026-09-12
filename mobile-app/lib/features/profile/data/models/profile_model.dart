// API response model for the user's health profile data.
class ProfileModel {
  const ProfileModel({
    required this.uid,
    required this.email,
    required this.fullName,
    required this.age,
    required this.gender,
    required this.heightCm,
    required this.weightKg,
    required this.chronicConditions,
    required this.healthGoals,
    required this.allergies,
    required this.medications,
  });

  final String uid;
  final String email;
  final String fullName;
  final int? age;
  final String gender;
  final double? heightCm;
  final double? weightKg;
  final List<String> chronicConditions;
  final List<String> healthGoals;
  final List<String> allergies;
  final List<String> medications;

  bool get hasMissingOptionalHealthDetails =>
      allergies.isEmpty || medications.isEmpty;

  // Converts backend profile JSON into a Dart model.
  factory ProfileModel.fromJson(Map<String, dynamic> json) {
    return ProfileModel(
      uid: json['uid'] as String? ?? '',
      email: json['email'] as String? ?? '',
      fullName: json['fullName'] as String? ?? '',
      age: (json['age'] as num?)?.toInt(),
      gender: json['gender'] as String? ?? '',
      heightCm: (json['heightCm'] as num?)?.toDouble(),
      weightKg: (json['weightKg'] as num?)?.toDouble(),
      chronicConditions: _stringList(json['chronicConditions']),
      healthGoals: _stringList(json['healthGoals']),
      allergies: _stringList(json['allergies']),
      medications: _stringList(json['medications']),
    );
  }

  static List<String> _stringList(Object? value) {
    if (value is! List) {
      return const [];
    }

    return value
        .whereType<Object>()
        .map((item) => item.toString().trim())
        .where((item) => item.isNotEmpty)
        .toList(growable: false);
  }
}
