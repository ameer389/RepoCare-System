import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../medtronic_exception.dart';
import '../models/google_health_models.dart' show asJsonMap;
import '../models/medtronic_models.dart';

// Calls the Medtronic endpoints of the authenticated RepoCare backend. The
// shared DioClient attaches the Firebase ID token. The app never talks to
// CareLink and never receives CareLink tokens, sessions or passwords.
class MedtronicRemoteDatasource {
  const MedtronicRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  static const _base = '/devices/medtronic';

  // A backend sync calls CareLink through the bridge and may legitimately take
  // up to ~100 s; the shared 30 s timeout would report a failure for a sync
  // that is still completing on the server.
  static const syncReceiveTimeout = Duration(seconds: 130);

  Future<MedtronicStatus> getStatus() async {
    return MedtronicStatus.fromJson(await _get('$_base/status'));
  }

  // Starts a sign-in for the CareLink username (never a password). The
  // backend owns the OAuth state and PKCE verifier.
  Future<MedtronicAuthorization> connect(String careLinkUsername) async {
    final data = await _send(
      () => _dioClient.dio.post<Map<String, dynamic>>(
        '$_base/connect',
        data: {'careLinkUsername': careLinkUsername},
      ),
    );
    final authorization = MedtronicAuthorization.fromJson(data);
    if (authorization == null) {
      throw const MedtronicException(MedtronicErrorKind.unexpected);
    }
    return authorization;
  }

  // Stops access; stored glucose history is kept.
  Future<MedtronicStatus> disconnect() async {
    return MedtronicStatus.fromJson(
      await _send(
        () => _dioClient.dio.delete<Map<String, dynamic>>('$_base/connection'),
      ),
    );
  }

  Future<MedtronicSyncResult> sync() async {
    return MedtronicSyncResult.fromJson(
      await _send(
        () => _dioClient.dio.post<Map<String, dynamic>>(
          '$_base/sync',
          options: Options(receiveTimeout: syncReceiveTimeout),
        ),
      ),
    );
  }

  Future<LatestGlucose> getLatestGlucose() async {
    return LatestGlucose.fromJson(await _get('$_base/glucose/latest'));
  }

  Future<GlucoseHistory> getGlucoseHistory(GlucosePeriod period) async {
    final data = await _get(
      '$_base/glucose',
      query: {'period': period.apiValue},
    );
    final history = GlucoseHistory.fromJson(data, period);
    if (history == null) {
      throw const MedtronicException(MedtronicErrorKind.unexpected);
    }
    return history;
  }

  Future<Map<String, dynamic>> _get(String path, {Map<String, String>? query}) {
    return _send(
      () => _dioClient.dio.get<Map<String, dynamic>>(
        path,
        queryParameters: query,
      ),
    );
  }

  Future<Map<String, dynamic>> _send(
    Future<Response<Map<String, dynamic>>> Function() request,
  ) async {
    try {
      final response = await request();
      return _data(response.data);
    } on DioException catch (error) {
      throw MedtronicException.fromDio(error);
    }
  }
}

Map<String, dynamic> _data(Map<String, dynamic>? body) {
  final envelope = body ?? const <String, dynamic>{};
  final data = envelope['data'];
  if (envelope['success'] != true || data is! Map) {
    throw const MedtronicException(MedtronicErrorKind.unexpected);
  }
  return asJsonMap(data);
}
