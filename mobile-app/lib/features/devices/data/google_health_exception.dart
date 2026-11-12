import 'package:dio/dio.dart';

import 'models/google_health_models.dart';

enum GoogleHealthErrorKind {
  // The Google Health routes are not enabled on this backend.
  notAvailable,
  notConnected,
  // The app session (Firebase ID token) was rejected; sign in again.
  sessionExpired,
  // POST /connect while already connected.
  alreadyConnected,
  // The system browser could not be opened.
  browserUnavailable,
  needsReauth,
  syncInProgress,
  // Manual sync requested too soon; see retryAfter.
  throttled,
  // Google Health itself is temporarily unavailable.
  providerUnavailable,
  network,
  unexpected,
}

// App-level Google Health failure. Carries no response bodies or tokens.
class GoogleHealthException implements Exception {
  const GoogleHealthException(this.kind, {this.retryAfter});

  factory GoogleHealthException.fromDio(DioException error) {
    final response = error.response;
    if (response == null) {
      return const GoogleHealthException(GoogleHealthErrorKind.network);
    }
    return switch (response.statusCode) {
      401 => const GoogleHealthException(GoogleHealthErrorKind.sessionExpired),
      404 => const GoogleHealthException(GoogleHealthErrorKind.notAvailable),
      409 => GoogleHealthException(_conflictKind(response.data)),
      429 => GoogleHealthException(
        GoogleHealthErrorKind.throttled,
        retryAfter: _retryAfter(response.headers.value('retry-after')),
      ),
      502 || 503 => const GoogleHealthException(
        GoogleHealthErrorKind.providerUnavailable,
      ),
      _ => const GoogleHealthException(GoogleHealthErrorKind.unexpected),
    };
  }

  final GoogleHealthErrorKind kind;
  final Duration? retryAfter;

  @override
  String toString() => 'GoogleHealthException(${kind.name})';
}

// 409 reasons are sent in errors[0].message (contract: NOT_CONNECTED,
// NEEDS_REAUTH, SYNC_IN_PROGRESS).
GoogleHealthErrorKind _conflictKind(Object? body) {
  final errors = asJsonMap(body)['errors'];
  final reason = errors is List && errors.isNotEmpty
      ? asJsonMap(errors.first)['message']
      : null;
  return switch (reason) {
    'NOT_CONNECTED' => GoogleHealthErrorKind.notConnected,
    'NEEDS_REAUTH' => GoogleHealthErrorKind.needsReauth,
    'SYNC_IN_PROGRESS' => GoogleHealthErrorKind.syncInProgress,
    _ => GoogleHealthErrorKind.unexpected,
  };
}

Duration? _retryAfter(String? header) {
  final seconds = int.tryParse(header?.trim() ?? '');
  return seconds == null || seconds < 0 ? null : Duration(seconds: seconds);
}
