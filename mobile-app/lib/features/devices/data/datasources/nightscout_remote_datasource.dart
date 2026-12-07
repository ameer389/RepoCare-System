import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../models/glucose_models.dart';
import '../models/google_health_models.dart' show asJsonMap;
import '../models/nightscout_models.dart';
import '../nightscout_exception.dart';

const _base = '/devices/nightscout';

// Calls the Nightscout endpoints of the authenticated backend API. Only the
// backend talks to Nightscout; the access key is sent once, on connect, and is
// never stored or logged by the app.
class NightscoutRemoteDatasource {
  const NightscoutRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<NightscoutStatus> getStatus() async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>('$_base/status'),
    );
    return NightscoutStatus.fromJson(data);
  }

  Future<NightscoutStatus> connect({
    required String siteUrl,
    required String accessKey,
  }) async {
    final data = await _send(
      () => _dioClient.dio.post<Map<String, dynamic>>(
        '$_base/connect',
        data: {'siteUrl': siteUrl, 'accessKey': accessKey},
      ),
    );
    return NightscoutStatus.fromJson(data);
  }

  Future<NightscoutSyncOutcome> sync() async {
    final data = await _send(
      () => _dioClient.dio.post<Map<String, dynamic>>('$_base/sync'),
    );
    return NightscoutSyncOutcome.fromJson(data);
  }

  // Deletes the stored credentials; stored glucose data is kept.
  Future<NightscoutStatus> disconnect() async {
    final data = await _send(
      () => _dioClient.dio.delete<Map<String, dynamic>>('$_base/connection'),
    );
    return NightscoutStatus.fromJson(data);
  }

  Future<NightscoutGlucoseData> getGlucose({
    required DateTime from,
    required DateTime to,
    required GlucosePeriod period,
  }) async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        '$_base/glucose',
        queryParameters: {
          'from': from.toUtc().toIso8601String(),
          'to': to.toUtc().toIso8601String(),
        },
      ),
    );
    final parsed = NightscoutGlucoseData.fromJson(data, period);
    if (parsed == null) {
      throw const NightscoutException(NightscoutErrorKind.unexpected);
    }
    return parsed;
  }

  Future<NightscoutCoverage> getCoverage() async {
    final data = await _send(
      () => _dioClient.dio.get<Map<String, dynamic>>('$_base/coverage'),
    );
    return NightscoutCoverage.fromJson(data);
  }

  Future<Map<String, dynamic>> _send(
    Future<Response<Map<String, dynamic>>> Function() request,
  ) async {
    try {
      final response = await request();
      return _data(response.data);
    } on DioException catch (error) {
      throw NightscoutException.fromDio(error);
    }
  }
}

Map<String, dynamic> _data(Map<String, dynamic>? body) {
  final envelope = body ?? const <String, dynamic>{};
  final data = envelope['data'];
  if (envelope['success'] != true || data is! Map) {
    throw const NightscoutException(NightscoutErrorKind.unexpected);
  }
  return asJsonMap(data);
}
