import 'package:dio/dio.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/network/dio_client.dart';
import '../google_health_exception.dart';
import '../models/google_health_models.dart';

// Calls the Google Health and health-data read endpoints through the
// authenticated backend API. Google tokens never reach the app.
class GoogleHealthRemoteDatasource {
  const GoogleHealthRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<GoogleHealthStatus> getStatus() async {
    final data = await _get('/devices/google-health/status');
    return GoogleHealthStatus.fromJson(data);
  }

  // Starts authorization: the backend creates a single-use state and returns
  // the Google consent URL. No Google tokens ever reach the app.
  Future<GoogleHealthAuthorization> connect() async {
    try {
      final response = await _dioClient.dio.post<Map<String, dynamic>>(
        '/devices/google-health/connect',
      );
      final authorization = GoogleHealthAuthorization.fromJson(
        _data(response.data),
      );
      if (authorization == null) {
        throw const GoogleHealthException(GoogleHealthErrorKind.unexpected);
      }
      return authorization;
    } on DioException catch (error) {
      // /connect answers 409 (without a reason code) only when already connected.
      if (error.response?.statusCode == 409) {
        throw const GoogleHealthException(
          GoogleHealthErrorKind.alreadyConnected,
        );
      }
      throw GoogleHealthException.fromDio(error);
    }
  }

  // Revokes the grant and deletes the stored token; synced data is kept.
  Future<GoogleHealthStatus> disconnect() async {
    try {
      final response = await _dioClient.dio.delete<Map<String, dynamic>>(
        '/devices/google-health/connection',
      );
      return GoogleHealthStatus.fromJson(_data(response.data));
    } on DioException catch (error) {
      throw GoogleHealthException.fromDio(error);
    }
  }

  Future<GoogleHealthSyncResult> sync() async {
    try {
      final response = await _dioClient.dio.post<Map<String, dynamic>>(
        '/devices/google-health/sync',
        queryParameters: const {'trigger': 'manual'},
      );
      return GoogleHealthSyncResult.fromJson(_data(response.data));
    } on DioException catch (error) {
      throw GoogleHealthException.fromDio(error);
    }
  }

  Future<List<DailyMetricValue>> getDailyMetrics(
    String metric, {
    required DateTime from,
    required DateTime to,
  }) async {
    final data = await _get(
      '/sensor-readings/daily',
      query: {'metric': metric, 'from': _date(from), 'to': _date(to)},
    );
    return _items(data['metrics'], DailyMetricValue.fromJson);
  }

  Future<List<HealthSessionValue>> getSessions(
    String type, {
    required DateTime from,
    required DateTime to,
  }) async {
    final data = await _get(
      '/sensor-readings/sessions',
      query: {
        'type': type,
        'from': from.toUtc().toIso8601String(),
        'to': to.toUtc().toIso8601String(),
      },
    );
    return _items(data['sessions'], HealthSessionValue.fromJson);
  }

  Future<List<HealthSampleSummaryValue>> getSampleSummaries(
    String dataType, {
    required DateTime from,
    required DateTime to,
  }) async {
    final data = await _get(
      '/sensor-readings/samples',
      query: {
        'dataType': dataType,
        'resolution': 'summary',
        'from': from.toUtc().toIso8601String(),
        'to': to.toUtc().toIso8601String(),
      },
    );
    return _items(data['summaries'], HealthSampleSummaryValue.fromJson);
  }

  Future<Map<String, dynamic>> _get(
    String path, {
    Map<String, String>? query,
  }) async {
    try {
      final response = await _dioClient.dio.get<Map<String, dynamic>>(
        path,
        queryParameters: query,
      );
      return _data(response.data);
    } on DioException catch (error) {
      throw GoogleHealthException.fromDio(error);
    }
  }
}

Map<String, dynamic> _data(Map<String, dynamic>? body) {
  final envelope = body ?? const <String, dynamic>{};
  final data = envelope['data'];
  if (envelope['success'] != true || data is! Map) {
    throw const GoogleHealthException(GoogleHealthErrorKind.unexpected);
  }
  return asJsonMap(data);
}

List<T> _items<T>(Object? value, T? Function(Map<String, dynamic>) parse) {
  if (value is! List) {
    return const [];
  }
  return value
      .map((item) => parse(asJsonMap(item)))
      .whereType<T>()
      .toList(growable: false);
}

String _date(DateTime value) => intl.DateFormat('yyyy-MM-dd').format(value);
