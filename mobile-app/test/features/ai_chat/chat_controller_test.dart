import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/features/ai_chat/data/models/chat_models.dart';
import 'package:mobile/features/ai_chat/data/repositories/chat_repository.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';

class FakeChatRepository extends ChatRepository {
  FakeChatRepository() : super(DioClient());
  int creates = 0;
  int posts = 0;
  int gets = 0;
  int deletes = 0;
  Completer<SendChatResult>? pending;
  bool failDelete = false;
  ChatSession stored = const ChatSession(
    sessionId: 's1',
    title: 'New chat',
    messages: [],
    contextReferences: [],
  );

  @override
  Future<ChatSession> create() async {
    creates++;
    return stored;
  }

  @override
  Future<ChatSession> get(String id) async {
    gets++;
    return stored;
  }

  @override
  Future<List<ChatSessionSummary>> list() async => [
    const ChatSessionSummary(
      sessionId: 's1',
      title: 'New chat',
      lastMessagePreview: '',
    ),
  ];

  @override
  Future<void> delete(String id) async {
    deletes++;
    if (failDelete) throw Exception('failure');
  }

  @override
  Future<SendChatResult> send(
    String id,
    String content, {
    String contextType = 'GENERAL',
    String? contextId,
  }) {
    posts++;
    return pending!.future;
  }
}

SendChatResult exchange(String question) => SendChatResult(
  userMessage: ChatMessage(
    messageId: 'u1',
    role: 'USER',
    content: question,
    contextReferences: const [],
  ),
  assistantMessage: const ChatMessage(
    messageId: 'a1',
    role: 'ASSISTANT',
    content: '**Real backend response**',
    contextReferences: [],
  ),
  title: 'Question title',
);

void main() {
  late FakeChatRepository repo;
  late ProviderContainer container;
  setUp(() {
    repo = FakeChatRepository();
    container = ProviderContainer(
      overrides: [
        chatRepositoryProvider.overrideWithValue(repo),
        authStateChangesProvider.overrideWith((ref) => const Stream.empty()),
      ],
    );
  });
  tearDown(() => container.dispose());

  test('blank and oversized messages are rejected without a session', () async {
    final controller = container.read(chatControllerProvider.notifier);
    expect(await controller.send('   '), isFalse);
    expect(await controller.send('x' * 4001), isFalse);
    expect(repo.creates, 0);
  });

  test(
    'one session and one POST despite repeated taps; server response is shown',
    () async {
      repo.pending = Completer<SendChatResult>();
      final controller = container.read(chatControllerProvider.notifier);
      final first = controller.send('Question');
      expect(await controller.send('Question'), isFalse);
      await Future<void>.delayed(Duration.zero);
      expect(repo.creates, 1);
      expect(repo.posts, 1);
      expect(container.read(chatControllerProvider).sending, isTrue);
      repo.pending!.complete(exchange('Question'));
      expect(await first, isTrue);
      final state = container.read(chatControllerProvider);
      expect(state.session!.messages.last.content, '**Real backend response**');
      expect(state.session!.title, 'Question title');
    },
  );

  test(
    'timeout refetches and finds persisted exchange without another POST',
    () async {
      repo.pending = Completer<SendChatResult>();
      final controller = container.read(chatControllerProvider.notifier);
      final sending = controller.send('Question');
      await Future<void>.delayed(Duration.zero);
      repo.stored = ChatSession(
        sessionId: 's1',
        title: 'Answered',
        messages: [
          exchange('Question').userMessage,
          exchange('Question').assistantMessage,
        ],
        contextReferences: const [],
      );
      repo.pending!.completeError(
        DioException(
          requestOptions: RequestOptions(),
          type: DioExceptionType.receiveTimeout,
        ),
      );
      expect(await sending, isFalse);
      expect(repo.gets, 1);
      expect(repo.posts, 1);
      expect(container.read(chatControllerProvider).failedDraft, isNull);
      expect(
        container.read(chatControllerProvider).session!.messages,
        hasLength(2),
      );
    },
  );

  test(
    'uncertain outcome without persisted message does not repost on retry',
    () async {
      repo.pending = Completer<SendChatResult>();
      final controller = container.read(chatControllerProvider.notifier);
      final sending = controller.send('Question');
      await Future<void>.delayed(Duration.zero);
      repo.pending!.completeError(
        DioException(
          requestOptions: RequestOptions(),
          type: DioExceptionType.receiveTimeout,
        ),
      );
      await sending;
      expect(container.read(chatControllerProvider).uncertain, isTrue);
      expect(await controller.retryFailed(), isFalse);
      expect(repo.posts, 1);
    },
  );

  test(
    'delete keeps conversation on failure and clears it on success',
    () async {
      final controller = container.read(chatControllerProvider.notifier);
      await controller.open('s1');
      repo.failDelete = true;
      expect(await controller.delete('s1'), isFalse);
      expect(container.read(chatControllerProvider).session, isNotNull);
      repo.failDelete = false;
      expect(await controller.delete('s1'), isTrue);
      expect(container.read(chatControllerProvider).session, isNull);
    },
  );
}
