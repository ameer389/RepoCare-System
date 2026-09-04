// API request model for sending registration details to the backend.
class CompleteRegistrationRequestModel {
  const CompleteRegistrationRequestModel({
    required this.fullName,
    required this.age,
    required this.gender,
    required this.heightCm,
    required this.weightKg,
    required this.chronicConditions,
    required this.healthGoals,
  });

  final String fullName;
  final int age;
  final String gender;
  final double heightCm;
  final double weightKg;
  final List<String> chronicConditions;
  final List<String> healthGoals;

  // Converts the app's registration data into backend API JSON.
  Map<String, dynamic> toJson() {
    return {
      'fullName': fullName,
      'age': age,
      'gender': gender,
      'heightCm': heightCm,
      'weightKg': weightKg,
      'chronicConditions': chronicConditions,
      'healthGoals': healthGoals,
    };
  }
}
