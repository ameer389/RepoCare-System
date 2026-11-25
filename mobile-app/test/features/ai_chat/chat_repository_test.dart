import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/ai_chat/data/repositories/chat_repository.dart';

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _RecordingAdapter implements HttpClientAdapter {
  String? method;
  String? path;
  Map<String, dynamic>? requestJson;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;
    final bytes = await requestStream!.expand((chunk) => chunk).toList();
    requestJson = jsonDecode(utf8.decode(bytes)) as Map<String, dynamic>;
    return ResponseBody.fromString(
      jsonEncode({
        'success': true,
        'data': {
          'userMessage': {
            'messageId': 'u1',
            'role': 'USER',
            'content': 'Question',
          },
          'assistantMessage': {
            'messageId': 'a1',
            'role': 'ASSISTANT',
            'content': 'Answer',
          },
        },
      }),
      200,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  for (final type in ['MEDICAL_REPORT', 'REPORT_INSIGHT']) {
    test('Dio POST sends $type and the actual report ID as JSON', () async {
      final adapter = _RecordingAdapter();
      final client = DioClient(authInterceptor: _NoopAuthInterceptor())
        ..dio.httpClientAdapter = adapter;

      await ChatRepository(client).send(
        'session-1',
        'What does high creatinine mean?',
        contextType: type,
        contextId: 'rep_123456',
      );

      expect(adapter.method, 'POST');
      expect(adapter.path, '/ai-chat/sessions/session-1/messages');
      expect(adapter.requestJson, {
        'content': 'What does high creatinine mean?',
        'contextType': type,
        'contextId': 'rep_123456',
      });
    });
  }
}
