import 'dart:typed_data';

import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../glucose_data_exception.dart';
import '../models/glucose_analytics_models.dart';
import '../models/glucose_comparison_models.dart';
import '../models/glucose_data_models.dart';
import '../models/glucose_models.dart';
import '../models/google_health_models.dart' show asJsonMap;

// The file name sent with every import. The user's own file name often
// contains their name, so it is never sent; the backend only needs ".csv".
const careLinkUploadFileName = 'carelink-export.csv';

// An import of a month of data takes seconds to a minute on the server.
const careLinkImportTimeout = Duration(minutes: 5);

class GlucoseDataRemoteDatasource {
  const GlucoseDataRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<GlucoseSourcesData> getSources() async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>('/glucose/sources'),
    );
    return GlucoseSourcesData.fromJson(data);
  }

  Future<UnifiedGlucoseHistory> getHistory({
    required DateTime from,
    required DateTime to,
    required GlucosePeriod period,
  }) async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        '/glucose/history',
        queryParameters: {
          'from': from.toUtc().toIso8601String(),
          'to': to.toUtc().toIso8601String(),
        },
      ),
    );
    final parsed = UnifiedGlucoseHistory.fromJson(data, period);
    if (parsed == null) {
      throw const GlucoseDataException(GlucoseDataErrorKind.unexpected);
    }
    return parsed;
  }

  // Deterministic analytics of the newest [days] days of stored data, in
  // [timeZone] (an IANA id). The backend picks the source and the period end.
  Future<GlucoseAnalytics> getAnalytics({
    required int days,
    required String timeZone,
    String source = 'AUTO',
  }) async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        '/glucose/analytics',
        queryParameters: {'days': days, 'timeZone': timeZone, 'source': source},
      ),
    );
    final parsed = GlucoseAnalytics.fromJson(data);
    if (parsed == null) {
      throw const GlucoseDataException(GlucoseDataErrorKind.unexpected);
    }
    return parsed;
  }

  // Two equal-length periods of one logical source; changes are A minus B.
  Future<GlucoseComparison> getComparison(
    GlucoseComparisonRequest request,
  ) async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        '/glucose/analytics/compare',
        queryParameters: request.toQuery(),
      ),
    );
    final parsed = GlucoseComparison.fromJson(data);
    if (parsed == null) {
      throw const GlucoseDataException(GlucoseDataErrorKind.unexpected);
    }
    return parsed;
  }

  // Uploads the file bytes (kept in memory only). [onSendProgress] reports
  // the upload share from 0 to 1.
  Future<CareLinkImportResult> importCareLinkCsv({
    required Uint8List bytes,
    required String timeZone,
    bool confirmTimeZoneChange = false,
    void Function(double progress)? onSendProgress,
  }) async {
    final form = FormData.fromMap({
      'file': MultipartFile.fromBytes(
        bytes,
        filename: careLinkUploadFileName,
        contentType: DioMediaType('text', 'csv'),
      ),
      'timeZone': timeZone,
      if (confirmTimeZoneChange) 'confirmTimeZoneChange': 'true',
    });
    final data = await _send(
      () => _dioClient.dio.post<Map<String, dynamic>>(
        '/glucose/imports/carelink-csv',
        data: form,
        options: Options(
          sendTimeout: careLinkImportTimeout,
          receiveTimeout: careLinkImportTimeout,
        ),
        onSendProgress: onSendProgress == null
            ? null
            : (sent, total) {
                if (total > 0) {
                  onSendProgress(sent / total);
                }
              },
      ),
    );
    final parsed = CareLinkImportResult.fromJson(data);
    if (parsed == null) {
      throw const GlucoseDataException(GlucoseDataErrorKind.unexpected);
    }
    return parsed;
  }

  Future<Map<String, dynamic>> _send(
    Future<Response<Map<String, dynamic>>> Function() request,
  ) async {
    try {
      final response = await request();
      final envelope = response.data ?? const <String, dynamic>{};
      final data = envelope['data'];
      if (envelope['success'] != true || data is! Map) {
        throw const GlucoseDataException(GlucoseDataErrorKind.unexpected);
      }
      return asJsonMap(data);
    } on DioException catch (error) {
      throw GlucoseDataException.fromDio(error);
    }
  }
}
