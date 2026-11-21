import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/ai_chat/data/models/chat_models.dart';

void main() {
  test('session parses messages and real context references', () {
    final session = ChatSession.fromJson({
      'sessionId': 's1',
      'title': 'Reports',
      'messages': [
        {
          'messageId': 'm1',
          'role': 'USER',
          'content': 'Question',
          'contextReferences': null,
        },
        {
          'messageId': 'm2',
          'role': 'ASSISTANT',
          'content': '**Answer**',
          'contextReferences': [
            {
              'contextType': 'MEDICAL_REPORT',
              'contextId': 'r1',
              'label': 'CBC',
            },
          ],
        },
      ],
      'contextReferences': null,
    });
    expect(session.messages, hasLength(2));
    expect(session.messages.last.content, '**Answer**');
    expect(session.messages.last.contextReferences.single.contextId, 'r1');
    expect(session.contextReferences, isEmpty);
  });

  test('send response preserves server IDs and title', () {
    final result = SendChatResult.fromJson({
      'userMessage': {'messageId': 'u42', 'role': 'USER', 'content': 'Hi'},
      'assistantMessage': {
        'messageId': 'a43',
        'role': 'ASSISTANT',
        'content': '# Hello',
      },
      'session': {'title': 'Greeting', 'updatedAt': '2026-11-08T12:00:00Z'},
    });
    expect(result.userMessage.messageId, 'u42');
    expect(result.assistantMessage.messageId, 'a43');
    expect(result.title, 'Greeting');
  });

  test('unknown role and nullable fields remain safe', () {
    final message = ChatMessage.fromJson({
      'role': 'FUTURE_ROLE',
      'content': 'Text',
    });
    expect(message.role, 'FUTURE_ROLE');
    expect(message.contextReferences, isEmpty);
    expect(message.createdAt, isNull);
  });
}
