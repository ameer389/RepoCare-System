// Represents the common response envelope returned by backend APIs.
class ApiResponse<T> {
  const ApiResponse({
    required this.success,
    required this.message,
    required this.data,
    this.errors,
    this.timestamp,
  });

  final bool success;
  final String message;
  final T? data;
  final dynamic errors;
  final String? timestamp;

  // Converts backend JSON into a typed API response model.
  factory ApiResponse.fromJson(
    Map<String, dynamic> json,
    T Function(Object? json)? fromJsonT,
  ) {
    return ApiResponse<T>(
      success: json['success'] as bool? ?? false,
      message: json['message'] as String? ?? '',
      data: fromJsonT == null ? json['data'] as T? : fromJsonT(json['data']),
      errors: json['errors'],
      timestamp: json['timestamp'] as String?,
    );
  }
}
