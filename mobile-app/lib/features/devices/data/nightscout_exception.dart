import 'package:dio/dio.dart';

import 'models/google_health_models.dart' show asJsonMap;

// Failure kinds of the Nightscout ("Glucose Insights") endpoints. Contract
// codes arrive in errors[0].message.
enum NightscoutErrorKind {
  // 404: the Nightscout routes are not enabled on this backend.
  notAvailable,
  // 401: the app session (Firebase ID token) was rejected.
  sessionExpired,
  // 400 or 422 without a contract code (missing or over-long field; the
  // backend's standard validation response is 422).
  validation,
  invalidSiteUrl,
  siteNotAllowed,
  invalidAccessKey,
  accessKeyRejected,
  accessKeyNotReadOnly,
  permissionMissing,
  unsupportedServer,
  // Nightscout asked RepoCare to slow down (connect).
  rateLimited,
  upstreamUnavailable,
  temporarilyUnavailable,
  notConnected,
  authFailed,
  syncInProgress,
  // The sync lost its lease (expired or taken over) and stopped; stored data is
  // kept and the next sync continues.
  syncInterrupted,
  // Manual sync requested too soon; see retryAfter.
  throttled,
  invalidRange,
  network,
  unexpected,
}

// App-level Nightscout failure. Carries no response bodies, URLs or keys.
class NightscoutException implements Exception {
  const NightscoutException(this.kind, {this.retryAfter});

  factory NightscoutException.fromDio(DioException error) {
    final response = error.response;
    if (response == null) {
      return const NightscoutException(NightscoutErrorKind.network);
    }
    final status = response.statusCode;
    if (status == 401) {
      return const NightscoutException(NightscoutErrorKind.sessionExpired);
    }
    if (status == 404) {
      return const NightscoutException(NightscoutErrorKind.notAvailable);
    }
    final retryAfter = status == 429
        ? _retryAfter(response.headers.value('retry-after'))
        : null;
    // A contract code is present: use it; an unrecognized code is unexpected,
    // never mistaken for a field validation problem.
    final code = _code(response.data);
    if (code != null) {
      return NightscoutException(
        _kindForCode(code) ?? NightscoutErrorKind.unexpected,
        retryAfter: retryAfter,
      );
    }
    return switch (status) {
      400 || 422 => const NightscoutException(NightscoutErrorKind.validation),
      429 => NightscoutException(
        NightscoutErrorKind.throttled,
        retryAfter: retryAfter,
      ),
      502 => const NightscoutException(NightscoutErrorKind.upstreamUnavailable),
      503 => const NightscoutException(
        NightscoutErrorKind.temporarilyUnavailable,
      ),
      _ => const NightscoutException(NightscoutErrorKind.unexpected),
    };
  }

  final NightscoutErrorKind kind;
  final Duration? retryAfter;

  @override
  String toString() => 'NightscoutException(${kind.name})';
}

// The contract code, only from an error whose field is "nightscout". Field
// validation errors (e.g. field "siteUrl", message "must not be blank") are
// not codes.
String? _code(Object? body) {
  final errors = asJsonMap(body)['errors'];
  if (errors is! List) {
    return null;
  }
  for (final error in errors) {
    final entry = asJsonMap(error);
    final message = entry['message'];
    if (entry['field'] == 'nightscout' && message is String) {
      return message.trim();
    }
  }
  return null;
}

NightscoutErrorKind? _kindForCode(String? code) {
  return switch (code) {
    'INVALID_SITE_URL' => NightscoutErrorKind.invalidSiteUrl,
    'SITE_NOT_ALLOWED' => NightscoutErrorKind.siteNotAllowed,
    'INVALID_ACCESS_KEY' => NightscoutErrorKind.invalidAccessKey,
    'ACCESS_KEY_REJECTED' => NightscoutErrorKind.accessKeyRejected,
    'ACCESS_KEY_NOT_READ_ONLY' => NightscoutErrorKind.accessKeyNotReadOnly,
    'PERMISSION_MISSING' => NightscoutErrorKind.permissionMissing,
    'UNSUPPORTED_SERVER' => NightscoutErrorKind.unsupportedServer,
    'RATE_LIMITED' => NightscoutErrorKind.rateLimited,
    'UPSTREAM_UNAVAILABLE' => NightscoutErrorKind.upstreamUnavailable,
    'TEMPORARILY_UNAVAILABLE' => NightscoutErrorKind.temporarilyUnavailable,
    'NOT_CONNECTED' => NightscoutErrorKind.notConnected,
    'AUTH_FAILED' => NightscoutErrorKind.authFailed,
    'SYNC_IN_PROGRESS' => NightscoutErrorKind.syncInProgress,
    'SYNC_INTERRUPTED' => NightscoutErrorKind.syncInterrupted,
    'THROTTLED' => NightscoutErrorKind.throttled,
    'INVALID_RANGE' => NightscoutErrorKind.invalidRange,
    _ => null,
  };
}

Duration? _retryAfter(String? header) {
  final seconds = int.tryParse(header?.trim() ?? '');
  return seconds == null || seconds < 0 ? null : Duration(seconds: seconds);
}
