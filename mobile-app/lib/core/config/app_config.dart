// Keeps environment-specific app settings in one place.
abstract final class AppConfig {
  static const String appName = 'RepoCare';

  // Base URL for the backend API consumed by the mobile app.
  static const String baseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'https://repocare-dev-backend.onrender.com/api/v1',
  );

  // Shared network timeout values used by Dio.
  static const Duration connectTimeout = Duration(seconds: 30);
  static const Duration receiveTimeout = Duration(seconds: 30);
}
