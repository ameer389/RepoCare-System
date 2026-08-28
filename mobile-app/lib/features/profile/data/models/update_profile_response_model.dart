class UpdateProfileResponseModel {
  const UpdateProfileResponseModel({
    required this.success,
    required this.message,
    required this.updatedAt,
  });

  final bool success;
  final String message;
  final String updatedAt;

  factory UpdateProfileResponseModel.fromJson(Map<String, dynamic> json) {
    return UpdateProfileResponseModel(
      success: json['success'] as bool? ?? false,
      message: json['message'] as String? ?? '',
      updatedAt: json['updatedAt'] as String? ?? '',
    );
  }
}
