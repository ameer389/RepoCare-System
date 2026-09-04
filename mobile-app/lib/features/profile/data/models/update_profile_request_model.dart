// API request model for sending profile updates to the backend.
class UpdateProfileRequestModel {
  const UpdateProfileRequestModel({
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

  final String fullName;
  final int age;
  final String gender;
  final double heightCm;
  final double weightKg;
  final List<String> chronicConditions;
  final List<String> healthGoals;
  final List<String> allergies;
  final List<String> medications;

  // Converts edited profile data into backend API JSON.
  Map<String, dynamic> toJson() {
    return {
      'fullName': fullName,
      'age': age,
      'gender': gender,
      'heightCm': heightCm,
      'weightKg': weightKg,
      'chronicConditions': chronicConditions,
      'healthGoals': healthGoals,
      'allergies': allergies,
      'medications': medications,
    };
  }
}
