import 'dart:async';

import 'package:dio/dio.dart';
import 'package:firebase_auth/firebase_auth.dart';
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
  final requests =
      <({String content, String contextType, String? contextId})>[];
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
    requests.add((
      content: content,
      contextType: contextType,
      contextId: contextId,
    ));
    return pending?.future ?? Future.value(exchange(content));
  }
}

class _User extends Fake implements User {
  _User(this.uid);

  @override
  final String uid;
}

ChatLaunchIntent launchIntent(String type) => ChatLaunchIntent(
  question: 'Explain this medical report.',
  contextType: type,
  contextId: 'rep_123456',
  reportId: 'rep_123456',
  biomarkerCode: 'CRE',
  biomarkerName: 'Creatinine',
);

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

  for (final type in ['MEDICAL_REPORT', 'REPORT_INSIGHT']) {
    test('$type launch and follow-up retain the actual report ID', () async {
      final controller = container.read(chatControllerProvider.notifier);
      controller.startFromIntent(launchIntent(type));

      expect(await controller.send('Explain this medical report.'), isTrue);
      expect(await controller.send('What does high creatinine mean?'), isTrue);
      expect(repo.creates, 1);
      expect(repo.requests, [
        (
          content: 'Explain this medical report.',
          contextType: type,
          contextId: 'rep_123456',
        ),
        (
          content: 'What does high creatinine mean?',
          contextType: type,
          contextId: 'rep_123456',
        ),
      ]);
    });
  }

  test('New Chat and normal chats use GENERAL with no context ID', () async {
    final controller = container.read(chatControllerProvider.notifier);
    controller.startFromIntent(launchIntent('MEDICAL_REPORT'));
    expect(await controller.send('Report question'), isTrue);

    controller.newChat();
    final state = container.read(chatControllerProvider);
    expect(state.session, isNull);
    expect(state.contextType, 'GENERAL');
    expect(state.contextId, isNull);
    expect(await controller.send('Normal question'), isTrue);
    expect(repo.requests.last.contextType, 'GENERAL');
    expect(repo.requests.last.contextId, isNull);
  });

  test(
    'opening another session clears report context and failed draft',
    () async {
      final controller = container.read(chatControllerProvider.notifier);
      controller.startFromIntent(launchIntent('REPORT_INSIGHT'));
      expect(await controller.send('Report question'), isTrue);

      repo.stored = const ChatSession(
        sessionId: 'historical',
        title: 'Past chat',
        messages: [],
        contextReferences: [],
      );
      await controller.open('historical');
      expect(container.read(chatControllerProvider).contextType, 'GENERAL');
      expect(container.read(chatControllerProvider).contextId, isNull);
      expect(await controller.send('Historical follow-up'), isTrue);
      expect(repo.requests.last.contextType, 'GENERAL');
      expect(repo.requests.last.contextId, isNull);
    },
  );

  test('auth changes clear context and the previous account session', () async {
    final auth = StreamController<User?>.broadcast();
    final scoped = ProviderContainer(
      overrides: [
        chatRepositoryProvider.overrideWithValue(repo),
        authStateChangesProvider.overrideWith((ref) => auth.stream),
      ],
    );
    final subscription = scoped.listen(chatControllerProvider, (_, _) {});
    addTearDown(() async {
      subscription.close();
      scoped.dispose();
      await auth.close();
    });
    final controller = scoped.read(chatControllerProvider.notifier);
    auth.add(_User('first'));
    await Future<void>.delayed(Duration.zero);
    controller.startFromIntent(launchIntent('MEDICAL_REPORT'));
    expect(await controller.send('Private question'), isTrue);

    auth.add(null);
    await Future<void>.delayed(Duration.zero);
    expect(scoped.read(chatControllerProvider).session, isNull);
    expect(scoped.read(chatControllerProvider).contextType, 'GENERAL');
    expect(scoped.read(chatControllerProvider).contextId, isNull);

    auth.add(_User('second'));
    await Future<void>.delayed(Duration.zero);
    expect(scoped.read(chatControllerProvider).session, isNull);
    expect(scoped.read(chatControllerProvider).contextId, isNull);
    expect(
      await scoped.read(chatControllerProvider.notifier).send('New user'),
      isTrue,
    );
    expect(repo.requests.last.contextType, 'GENERAL');
    expect(repo.requests.last.contextId, isNull);
  });

  test('confirmed failure retries with the original message context', () async {
    final controller = container.read(chatControllerProvider.notifier);
    controller.startFromIntent(launchIntent('REPORT_INSIGHT'));
    repo.pending = Completer<SendChatResult>();
    final sending = controller.send('Failed question');
    await Future<void>.delayed(Duration.zero);
    repo.pending!.completeError(
      DioException(
        requestOptions: RequestOptions(),
        response: Response(requestOptions: RequestOptions(), statusCode: 422),
        type: DioExceptionType.badResponse,
      ),
    );
    expect(await sending, isFalse);
    repo.pending = null;

    expect(await controller.retryFailed(), isTrue);
    expect(repo.requests, [
      (
        content: 'Failed question',
        contextType: 'REPORT_INSIGHT',
        contextId: 'rep_123456',
      ),
      (
        content: 'Failed question',
        contextType: 'REPORT_INSIGHT',
        contextId: 'rep_123456',
      ),
    ]);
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
