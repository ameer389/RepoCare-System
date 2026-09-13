// API response model returned after a profile update.
class UpdateProfileResponseModel {
  const UpdateProfileResponseModel({
    required this.success,
    required this.message,
    required this.updatedAt,
  });

  final bool success;
  final String message;
  final String updatedAt;

  // Converts backend update response JSON into a Dart model.
  factory UpdateProfileResponseModel.fromJson(Map<String, dynamic> json) {
    final data = json['data'];
    final values = <String, dynamic>{
      ...json,
      if (data is Map<String, dynamic>) ...data,
      if (data is Map && data is! Map<String, dynamic>)
        ...Map<String, dynamic>.from(data),
    };

    return UpdateProfileResponseModel(
      success: values['success'] as bool? ?? false,
      message: values['message'] as String? ?? '',
      updatedAt: values['updatedAt'] as String? ?? '',
    );
  }
}
