import 'dart:convert';

import 'package:dio/dio.dart';

// Medtronic API path prefix (relative to the backend base URL).
const medtronicBasePath = '/devices/medtronic';

// The uid the user's action started for. The backend compares it with the
// verified token before doing anything (shared/api-contracts/medtronic.md).
const medtronicExpectedUidHeader = 'X-RepoCare-Expected-Uid';

// Raised (inside a DioException) when a Medtronic request is refused locally
// because the attached Firebase token belongs to another account.
class MedtronicAccountMismatchError implements Exception {
  const MedtronicAccountMismatchError();

  @override
  String toString() => 'MedtronicAccountMismatchError';
}

// Runs after the shared AuthInterceptor has attached the CURRENT Firebase
// user's ID token. The account can change between the controller's check and
// that token being fetched; this compares the uid inside the token actually
// attached with the uid the action started for, and refuses to send the
// request on any difference. It inspects the real credential, so no timing can
// get a request for account A sent with account B's token.
//
// The token is only decoded, never verified: this is a client-side tripwire.
// The backend verifies the token and enforces the same rule.
class MedtronicAccountBindingInterceptor extends Interceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    if (!_isMedtronic(options)) {
      handler.next(options);
      return;
    }
    final expected = options.headers[medtronicExpectedUidHeader];
    final actual = _tokenUid(options.headers['Authorization']);
    if (expected is! String ||
        expected.isEmpty ||
        actual == null ||
        actual != expected) {
      handler.reject(
        DioException(
          requestOptions: options,
          type: DioExceptionType.cancel,
          error: const MedtronicAccountMismatchError(),
        ),
      );
      return;
    }
    handler.next(options);
  }

  static bool _isMedtronic(RequestOptions options) {
    final path = options.uri.path;
    return path.contains('$medtronicBasePath/') ||
        path.endsWith(medtronicBasePath);
  }

  // The Firebase uid inside a "Bearer <JWT>" header, or null. Firebase ID
  // tokens carry it as both `sub` and `user_id`; both must agree.
  static String? _tokenUid(Object? header) {
    if (header is! String || !header.startsWith('Bearer ')) {
      return null;
    }
    final parts = header.substring(7).split('.');
    if (parts.length != 3) {
      return null;
    }
    try {
      final payload = jsonDecode(
        utf8.decode(base64Url.decode(base64Url.normalize(parts[1]))),
      );
      if (payload is! Map) {
        return null;
      }
      final sub = payload['sub'];
      final userId = payload['user_id'];
      if (sub is! String || sub.isEmpty || (userId != null && userId != sub)) {
        return null;
      }
      return sub;
    } on Object {
      return null;
    }
  }
}
