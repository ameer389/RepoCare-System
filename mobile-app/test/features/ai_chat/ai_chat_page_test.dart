import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/features/ai_chat/data/models/chat_models.dart';
import 'package:mobile/features/ai_chat/data/repositories/chat_repository.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/ai_chat/presentation/pages/ai_chat_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

class _User extends Fake implements User {
  @override
  String get uid => 'test-user';
}

class _Repository extends ChatRepository {
  _Repository() : super(DioClient());
  int creates = 0;
  int sends = 0;
  String? sentContent;
  String? sentContextType;
  String? sentContextId;
  final sentContexts = <({String type, String? id})>[];
  final reply = Completer<SendChatResult>();

  @override
  Future<ChatSession> create() async {
    creates++;
    return const ChatSession(
      sessionId: 'session-1',
      title: 'New chat',
      messages: [],
      contextReferences: [],
    );
  }

  @override
  Future<SendChatResult> send(
    String id,
    String content, {
    String contextType = 'GENERAL',
    String? contextId,
  }) {
    sends++;
    sentContent = content;
    sentContextType = contextType;
    sentContextId = contextId;
    sentContexts.add((type: contextType, id: contextId));
    if (sends > 1) {
      return Future.value(
        SendChatResult(
          userMessage: ChatMessage(
            messageId: 'u$sends',
            role: 'USER',
            content: content,
            contextReferences: const [],
          ),
          assistantMessage: ChatMessage(
            messageId: 'a$sends',
            role: 'ASSISTANT',
            content: 'Follow-up reply.',
            contextReferences: const [],
          ),
        ),
      );
    }
    return reply.future;
  }
}

Widget _chatApp(_Repository repository, {Locale locale = const Locale('en')}) =>
    ProviderScope(
      overrides: [
        chatRepositoryProvider.overrideWithValue(repository),
        authStateChangesProvider.overrideWith(
          (ref) => Stream<User?>.value(_User()),
        ),
        profileOptionalDetailsBadgeProvider.overrideWith(
          (ref) => const AsyncData(false),
        ),
      ],
      child: MaterialApp(
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: const AiChatPage(),
      ),
    );

void main() {
  testWidgets(
    'valid send immediately clears input, dismisses focus, and keeps pending question',
    (tester) async {
      final repository = _Repository();
      await tester.pumpWidget(_chatApp(repository));
      await tester.pump(const Duration(milliseconds: 100));
      final field = find.byType(TextField);
      await tester.tap(field);
      await tester.enterText(field, 'What is hemoglobin?');
      await tester.pump();
      expect(tester.widget<TextField>(field).focusNode!.hasFocus, isTrue);
      expect(
        tester
            .widget<IconButton>(
              find.ancestor(
                of: find.byIcon(Icons.send_rounded),
                matching: find.byType(IconButton),
              ),
            )
            .onPressed,
        isNotNull,
      );
      await tester.tap(find.byTooltip('Send'));
      await tester.pump();
      expect(repository.sends, 1);
      expect(tester.widget<TextField>(field).controller!.text, isEmpty);
      expect(tester.widget<TextField>(field).focusNode!.hasFocus, isFalse);
      expect(find.text('What is hemoglobin?'), findsWidgets);
      expect(find.text('repoCare is preparing a response...'), findsOneWidget);
      expect(repository.sends, 1);
      repository.reply.complete(
        SendChatResult(
          userMessage: const ChatMessage(
            messageId: 'u1',
            role: 'USER',
            content: 'What is hemoglobin?',
            contextReferences: [],
          ),
          assistantMessage: const ChatMessage(
            messageId: 'a1',
            role: 'ASSISTANT',
            content: 'A backend response.',
            contextReferences: [],
          ),
        ),
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(tester.widget<TextField>(field).controller!.text, isEmpty);
      expect(find.text('A backend response.'), findsOneWidget);
    },
  );

  testWidgets(
    'invalid input remains editable and a confirmed failed send remains recoverable',
    (tester) async {
      final repository = _Repository();
      await tester.pumpWidget(_chatApp(repository));
      await tester.pump(const Duration(milliseconds: 100));
      final field = find.byType(TextField);
      await tester.tap(field);
      await tester.enterText(field, '   ');
      await tester.pump();
      expect(tester.widget<TextField>(field).controller!.text, '   ');
      expect(tester.widget<TextField>(field).focusNode!.hasFocus, isTrue);
      expect(repository.sends, 0);
      await tester.enterText(field, 'x' * 4001);
      await tester.pump();
      expect(tester.widget<TextField>(field).controller!.text.length, 4001);
      expect(repository.sends, 0);
      await tester.enterText(field, 'Please explain this.');
      await tester.pump();
      await tester.tap(find.byTooltip('Send'));
      await tester.pump();
      repository.reply.completeError(
        DioException(
          requestOptions: RequestOptions(),
          response: Response(
            requestOptions: RequestOptions(),
            statusCode: 500,
            data: {
              'message':
                  'Unable to generate a response. Please try again later.',
            },
          ),
          type: DioExceptionType.badResponse,
        ),
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(tester.widget<TextField>(field).controller!.text, isEmpty);
      expect(find.text('Please explain this.'), findsOneWidget);
      expect(find.text('Retry'), findsOneWidget);
      expect(repository.sends, 1);
    },
  );

  testWidgets('Arabic multiline send clears input and retains question once', (
    tester,
  ) async {
    final repository = _Repository();
    await tester.pumpWidget(_chatApp(repository, locale: const Locale('ar')));
    await tester.pump(const Duration(milliseconds: 100));
    final field = find.byType(TextField);
    await tester.tap(field);
    await tester.enterText(field, 'ما هو الهيموغلوبين؟\nاشرح أكثر.');
    await tester.pump();
    await tester.tap(find.byTooltip('إرسال'));
    await tester.pump();
    expect(tester.widget<TextField>(field).controller!.text, isEmpty);
    expect(tester.widget<TextField>(field).focusNode!.hasFocus, isFalse);
    expect(repository.sentContent, 'ما هو الهيموغلوبين؟\nاشرح أكثر.');
    expect(repository.sends, 1);
    expect(find.text('ما هو الهيموغلوبين؟\nاشرح أكثر.'), findsOneWidget);
  });

  for (final contextType in ['MEDICAL_REPORT', 'REPORT_INSIGHT']) {
    testWidgets(
      '$contextType route sends once, keeps context for follow-up, and resets on New Chat',
      (tester) async {
        final repository = _Repository();
        final intent = ChatLaunchIntent(
          question: 'Please explain Hemoglobin: Report finding.',
          contextType: contextType,
          contextId: 'rep_123456',
          reportId: 'rep_123456',
          biomarkerCode: 'HGB',
          biomarkerName: 'Hemoglobin',
          insightText: 'Report finding.',
        );
        Widget app() => ProviderScope(
          overrides: [
            chatRepositoryProvider.overrideWithValue(repository),
            authStateChangesProvider.overrideWith(
              (ref) => Stream<User?>.value(_User()),
            ),
            profileOptionalDetailsBadgeProvider.overrideWith(
              (ref) => const AsyncData(false),
            ),
          ],
          child: MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: AiChatPage(intent: intent),
          ),
        );
        await tester.pumpWidget(app());
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 300));
        expect(repository.creates, 1);
        expect(repository.sends, 1);
        expect(repository.sentContextType, contextType);
        expect(repository.sentContextId, 'rep_123456');
        expect(repository.sentContent, contains('Report finding.'));
        expect(
          tester.widget<TextField>(find.byType(TextField)).controller!.text,
          isEmpty,
        );
        await tester.pumpWidget(app());
        await tester.pump();
        expect(repository.sends, 1);
        repository.reply.complete(
          SendChatResult(
            userMessage: ChatMessage(
              messageId: 'u1',
              role: 'USER',
              content: repository.sentContent!,
              contextReferences: const [],
            ),
            assistantMessage: const ChatMessage(
              messageId: 'a1',
              role: 'ASSISTANT',
              content: '**Backend reply**',
              contextReferences: [],
            ),
          ),
        );
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.text('Backend reply'), findsOneWidget);
        await tester.enterText(
          find.byType(TextField),
          'What does high creatinine mean?',
        );
        await tester.pump();
        await tester.tap(find.byTooltip('Send'));
        await tester.pump();
        expect(repository.sentContexts, [
          (type: contextType, id: 'rep_123456'),
          (type: contextType, id: 'rep_123456'),
        ]);
        await tester.tap(find.byTooltip('New Chat'));
        await tester.pump();
        await tester.enterText(find.byType(TextField), 'General question');
        await tester.pump();
        await tester.tap(find.byTooltip('Send'));
        await tester.pump();
        expect(repository.sentContexts.last, (type: 'GENERAL', id: null));
      },
    );
  }
}
