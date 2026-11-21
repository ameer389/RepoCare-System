import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../models/chat_models.dart';

class ChatRepository {
  const ChatRepository(this.client);
  final DioClient client;

  Map<String, dynamic> _data(Response<Map<String, dynamic>> response) {
    final envelope = response.data;
    if (envelope?['success'] != true ||
        envelope?['data'] is! Map<String, dynamic>) {
      throw const FormatException('Invalid chat response');
    }
    return envelope!['data'] as Map<String, dynamic>;
  }

  Future<List<ChatSessionSummary>> list() async {
    final data = _data(
      await client.dio.get<Map<String, dynamic>>('/ai-chat/sessions'),
    );
    final sessions = data['sessions'];
    if (sessions is! List) throw const FormatException('Invalid chat sessions');
    return sessions
        .whereType<Map<String, dynamic>>()
        .map(ChatSessionSummary.fromJson)
        .toList(growable: false);
  }

  Future<ChatSession> create() async {
    final session = ChatSession.fromJson(
      _data(
        await client.dio.post<Map<String, dynamic>>(
          '/ai-chat/sessions',
          data: <String, dynamic>{},
        ),
      ),
    );
    if (session.sessionId.isEmpty) {
      throw const FormatException('Missing session ID');
    }
    return session;
  }

  Future<ChatSession> get(String id) async {
    final session = ChatSession.fromJson(
      _data(
        await client.dio.get<Map<String, dynamic>>(
          '/ai-chat/sessions/${Uri.encodeComponent(id)}',
        ),
      ),
    );
    if (session.sessionId.isEmpty) {
      throw const FormatException('Missing session ID');
    }
    return session;
  }

  Future<SendChatResult> send(
    String id,
    String content, {
    String contextType = 'GENERAL',
    String? contextId,
  }) async {
    final data = _data(
      await client.dio.post<Map<String, dynamic>>(
        '/ai-chat/sessions/${Uri.encodeComponent(id)}/messages',
        data: {
          'content': content,
          'contextType': contextType,
          'contextId': contextId,
        },
        options: Options(
          receiveTimeout: const Duration(seconds: 120),
          sendTimeout: const Duration(seconds: 30),
        ),
      ),
    );
    final result = SendChatResult.fromJson(data);
    if (result.userMessage.messageId.isEmpty ||
        result.assistantMessage.messageId.isEmpty ||
        result.userMessage.role != 'USER' ||
        result.assistantMessage.role != 'ASSISTANT') {
      throw const FormatException('Missing message IDs');
    }
    return result;
  }

  Future<void> delete(String id) async {
    final response = await client.dio.delete<Map<String, dynamic>>(
      '/ai-chat/sessions/${Uri.encodeComponent(id)}',
    );
    if (response.data?['success'] != true) {
      throw const FormatException('Delete failed');
    }
  }
}
