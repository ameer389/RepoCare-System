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
  final int age;
  final String gender;
  final double heightCm;
  final double weightKg;
  final List<String> chronicConditions;
  final List<String> healthGoals;
  final List<String> allergies;
  final List<String> medications;

  // Converts backend profile JSON into a Dart model.
  factory ProfileModel.fromJson(Map<String, dynamic> json) {
    return ProfileModel(
      uid: json['uid'] as String? ?? '',
      email: json['email'] as String? ?? '',
      fullName: json['fullName'] as String? ?? '',
      age: (json['age'] as num? ?? 0).toInt(),
      gender: json['gender'] as String? ?? '',
      heightCm: (json['heightCm'] as num? ?? 0).toDouble(),
      weightKg: (json['weightKg'] as num? ?? 0).toDouble(),
      chronicConditions: List<String>.from(
        json['chronicConditions'] as List? ?? const [],
      ),
      healthGoals: List<String>.from(json['healthGoals'] as List? ?? const []),
      allergies: List<String>.from(json['allergies'] as List? ?? const []),
      medications: List<String>.from(json['medications'] as List? ?? const []),
    );
  }
}
