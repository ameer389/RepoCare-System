import 'package:dio/dio.dart';

import 'medtronic_account_binding.dart';
import 'models/google_health_models.dart' show asJsonMap;

enum MedtronicErrorKind {
  // The Medtronic routes are not enabled on this backend (404).
  notAvailable,
  notConnected,
  // CareLink no longer accepts the stored sign-in: the user must reconnect.
  needsReauth,
  // The app session (Firebase ID token) was rejected; sign in again.
  sessionExpired,
  // Another sync for this user is running, possibly the backend's own.
  syncInProgress,
  // The connection changed during the sync (disconnect / reconnect).
  syncSuperseded,
  // Sync requested too soon; see retryAfter.
  throttled,
  // The sign-in could not be started or was refused (invalid state, code).
  connectRejected,
  // Medtronic / the bridge is temporarily unavailable (502/503).
  providerUnavailable,
  // The request was started for one account but the token attached belongs to
  // another (account switched in flight). Refused locally or by the backend
  // (409 ACCOUNT_MISMATCH) before anything was done.
  accountMismatch,
  // The request did not complete in time.
  timeout,
  network,
  unexpected,
}

// App-level Medtronic failure. Carries no response bodies, tokens or usernames.
class MedtronicException implements Exception {
  const MedtronicException(this.kind, {this.retryAfter});

  factory MedtronicException.fromDio(DioException error) {
    if (error.error is MedtronicAccountMismatchError) {
      return const MedtronicException(MedtronicErrorKind.accountMismatch);
    }
    if (error.type == DioExceptionType.connectionTimeout ||
        error.type == DioExceptionType.receiveTimeout ||
        error.type == DioExceptionType.sendTimeout) {
      return const MedtronicException(MedtronicErrorKind.timeout);
    }
    final response = error.response;
    if (response == null) {
      return const MedtronicException(MedtronicErrorKind.network);
    }
    return switch (response.statusCode) {
      400 => const MedtronicException(MedtronicErrorKind.connectRejected),
      401 => const MedtronicException(MedtronicErrorKind.sessionExpired),
      404 => const MedtronicException(MedtronicErrorKind.notAvailable),
      409 => MedtronicException(_conflictKind(response.data)),
      429 => MedtronicException(
        MedtronicErrorKind.throttled,
        retryAfter: _retryAfter(response.headers.value('retry-after')),
      ),
      502 || 503 => const MedtronicException(
        MedtronicErrorKind.providerUnavailable,
      ),
      _ => const MedtronicException(MedtronicErrorKind.unexpected),
    };
  }

  final MedtronicErrorKind kind;
  final Duration? retryAfter;

  @override
  String toString() => 'MedtronicException(${kind.name})';
}

// 409 reasons are sent in errors[0].message (shared/api-contracts/medtronic.md).
MedtronicErrorKind _conflictKind(Object? body) {
  final errors = asJsonMap(body)['errors'];
  final reason = errors is List && errors.isNotEmpty
      ? asJsonMap(errors.first)['message']
      : null;
  return switch (reason) {
    'NOT_CONNECTED' => MedtronicErrorKind.notConnected,
    'NEEDS_REAUTH' || 'SESSION_UNREADABLE' => MedtronicErrorKind.needsReauth,
    'SYNC_IN_PROGRESS' => MedtronicErrorKind.syncInProgress,
    'SYNC_SUPERSEDED' => MedtronicErrorKind.syncSuperseded,
    'ACCOUNT_MISMATCH' => MedtronicErrorKind.accountMismatch,
    _ => MedtronicErrorKind.unexpected,
  };
}

Duration? _retryAfter(String? header) {
  final seconds = int.tryParse(header?.trim() ?? '');
  return seconds == null || seconds < 0 ? null : Duration(seconds: seconds);
}
