// API response model returned after completing registration.
class CompleteRegistrationResponseModel {
  const CompleteRegistrationResponseModel({required this.profileCompleted});

  final bool profileCompleted;

  factory CompleteRegistrationResponseModel.fromJson(
    Map<String, dynamic> json,
  ) {
    return CompleteRegistrationResponseModel(
      profileCompleted: json['profileCompleted'] as bool? ?? false,
    );
  }
}
