import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/ai_chat/data/models/chat_models.dart';
import 'package:mobile/features/ai_chat/data/repositories/chat_repository.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/ai_chat/presentation/pages/chat_history_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

class _HistoryRepository extends ChatRepository {
  _HistoryRepository() : super(DioClient());
  List<ChatSessionSummary> sessions = [];
  Completer<void>? deletion;
  bool failList = false;
  int deleteCalls = 0;
  int listCalls = 0;

  @override
  Future<List<ChatSessionSummary>> list() async {
    listCalls++;
    if (failList) throw Exception('offline');
    return sessions;
  }

  @override
  Future<void> delete(String id) async {
    deleteCalls++;
    if (deletion != null) await deletion!.future;
    sessions = sessions.where((s) => s.sessionId != id).toList();
  }
}

class _User extends Fake implements User {
  @override
  String get uid => 'history-user';
}

GoRouter _router({void Function(String)? onOpen}) => GoRouter(
  initialLocation: AppRoutes.aiChatHistory,
  routes: [
    GoRoute(
      path: AppRoutes.aiChatHistory,
      builder: (_, _) => const ChatHistoryPage(),
    ),
    GoRoute(
      path: AppRoutes.aiChat,
      builder: (_, _) => const Scaffold(body: Text('Fresh chat')),
    ),
    GoRoute(
      path: AppRoutes.aiChatSessionPath,
      builder: (_, state) {
        onOpen?.call(state.pathParameters['sessionId'] ?? '');
        return const Scaffold(body: Text('Opened session'));
      },
    ),
  ],
);

Widget _app(
  _HistoryRepository repository,
  GoRouter router, {
  Locale locale = const Locale('en'),
  double scale = 1,
}) => ProviderScope(
  overrides: [
    chatRepositoryProvider.overrideWithValue(repository),
    authStateChangesProvider.overrideWith(
      (ref) => Stream<User?>.value(_User()),
    ),
  ],
  child: MaterialApp.router(
    locale: locale,
    builder: (context, child) => MediaQuery(
      data: MediaQuery.of(
        context,
      ).copyWith(textScaler: TextScaler.linear(scale)),
      child: child!,
    ),
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    routerConfig: router,
  ),
);

void main() {
  setUpAll(() async {
    await initializeDateFormatting('en');
    await initializeDateFormatting('ar');
  });

  test('timestamps use local today, yesterday, and concise older dates', () {
    final now = DateTime(2026, 11, 21, 20);
    final en = AppLocalizationsEn();
    final ar = AppLocalizationsAr();
    expect(
      chatHistoryTimestamp(DateTime(2026, 11, 21, 18, 50), now, en, 'en'),
      contains('Today'),
    );
    expect(
      chatHistoryTimestamp(DateTime(2026, 11, 20, 15, 58), now, en, 'en'),
      contains('Yesterday'),
    );
    expect(
      chatHistoryTimestamp(DateTime(2026, 11, 21, 18, 50), now, ar, 'ar'),
      contains('اليوم'),
    );
    expect(
      chatHistoryTimestamp(DateTime(2026, 11, 2), now, ar, 'ar'),
      isNot(contains('اليوم')),
    );
    expect(chatHistoryTimestamp(null, now, en, 'en'), isEmpty);
  });

  test('content direction follows first strong script', () {
    expect(
      chatContentDirection('New chat', TextDirection.rtl),
      TextDirection.ltr,
    );
    expect(
      chatContentDirection('ما معنى LDL؟', TextDirection.ltr),
      TextDirection.rtl,
    );
  });

  testWidgets(
    'approved header and compact cards show actual count, titles, previews, and open the tapped session',
    (tester) async {
      final repository = _HistoryRepository()
        ..sessions = [
          ChatSessionSummary(
            sessionId: 's1',
            title: 'New chat',
            lastMessagePreview: 'ما معنى انخفاض الهيموغلوبين؟',
            updatedAt: DateTime.now(),
          ),
          ChatSessionSummary(
            sessionId: 's2',
            title: 'Reading my lipid panel',
            lastMessagePreview:
                'A long backend preview about results that wraps across multiple lines and remains within its compact card.',
            updatedAt: DateTime.now().subtract(const Duration(days: 1)),
          ),
        ];
      String? opened;
      final router = _router(onOpen: (id) => opened = id);
      await tester.pumpWidget(_app(repository, router));
      await tester.pumpAndSettle();
      expect(find.text('Chat History'), findsOneWidget);
      expect(
        find.text('Your previous conversations with repoCare'),
        findsOneWidget,
      );
      expect(find.text('2 conversations'), findsOneWidget);
      expect(find.text('New chat'), findsOneWidget);
      expect(find.text('ما معنى انخفاض الهيموغلوبين؟'), findsOneWidget);
      expect(find.byType(FloatingActionButton), findsNothing);
      expect(
        tester
            .getSize(find.byKey(const ValueKey('chat-history-session-s1')))
            .height,
        lessThan(110),
      );
      await tester.tap(find.byKey(const ValueKey('chat-history-session-s2')));
      await tester.pumpAndSettle();
      expect(opened, 's2');
      expect(find.text('Opened session'), findsOneWidget);
      router.dispose();
    },
  );

  testWidgets(
    'Arabic layout mirrors icon and delete; delete confirms and keeps item while pending',
    (tester) async {
      final repository = _HistoryRepository()
        ..sessions = [
          ChatSessionSummary(
            sessionId: 's1',
            title: 'New chat',
            lastMessagePreview: 'ما معنى انخفاض الهيموغلوبين؟',
            updatedAt: DateTime.now(),
          ),
        ];
      repository.deletion = Completer<void>();
      final router = _router();
      await tester.pumpWidget(
        _app(repository, router, locale: const Locale('ar')),
      );
      await tester.pumpAndSettle();
      expect(find.text('سجل المحادثات'), findsOneWidget);
      expect(find.text('محادثاتك السابقة مع repoCare'), findsOneWidget);
      expect(find.textContaining('محادثات'), findsWidgets);
      final chatIcon = tester.getCenter(
        find.byIcon(Icons.chat_bubble_outline_rounded).first,
      );
      final deleteButton = tester.getCenter(
        find.byKey(const ValueKey('chat-history-delete-s1')),
      );
      expect(chatIcon.dx, greaterThan(deleteButton.dx));
      await tester.tap(find.byKey(const ValueKey('chat-history-delete-s1')));
      await tester.pumpAndSettle();
      expect(find.text('هل تريد حذف هذه المحادثة نهائياً؟'), findsOneWidget);
      await tester.tap(find.text('إلغاء').last);
      await tester.pumpAndSettle();
      expect(repository.deleteCalls, 0);
      await tester.tap(find.byKey(const ValueKey('chat-history-delete-s1')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('حذف').last);
      await tester.pump();
      expect(repository.deleteCalls, 1);
      expect(
        find.byKey(const ValueKey('chat-history-session-s1')),
        findsOneWidget,
      );
      expect(find.byType(CircularProgressIndicator), findsOneWidget);
      repository.deletion!.complete();
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('chat-history-session-s1')),
        findsNothing,
      );
      expect(find.text('لا توجد محادثات سابقة.'), findsOneWidget);
      router.dispose();
    },
  );

  testWidgets(
    'failed deletion retains the session and shows a localized error',
    (tester) async {
      final repository = _HistoryRepository()
        ..sessions = [
          const ChatSessionSummary(
            sessionId: 's1',
            title: 'Reports',
            lastMessagePreview: 'Preview',
          ),
        ];
      repository.deletion = Completer<void>();
      final router = _router();
      await tester.pumpWidget(_app(repository, router));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('chat-history-delete-s1')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Delete').last);
      await tester.pump();
      repository.deletion!.completeError(Exception('failure'));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('chat-history-session-s1')),
        findsOneWidget,
      );
      expect(find.text('Could not delete the conversation.'), findsOneWidget);
      router.dispose();
    },
  );

  testWidgets(
    'header New Chat opens a fresh flow without creating a server session',
    (tester) async {
      final repository = _HistoryRepository();
      final router = _router();
      await tester.pumpWidget(_app(repository, router));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('chat-history-new-chat')));
      await tester.pumpAndSettle();
      expect(find.text('Fresh chat'), findsOneWidget);
      router.dispose();
    },
  );

  testWidgets('history error can retry and recover', (tester) async {
    final repository = _HistoryRepository()..failList = true;
    final router = _router();
    await tester.pumpWidget(_app(repository, router));
    await tester.pumpAndSettle();
    expect(find.text('Could not load conversations.'), findsOneWidget);
    repository.failList = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('No previous conversations yet.'), findsOneWidget);
    router.dispose();
  });

  testWidgets('narrow large-text Arabic history has no render overflow', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 700);
    tester.view.devicePixelRatio = 1;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    final repository = _HistoryRepository()
      ..sessions = [
        ChatSessionSummary(
          sessionId: 's1',
          title: 'قراءة تحليل الدهون مع عنوان طويل جداً للاختبار',
          lastMessagePreview:
              'Very long English backend text about a report, with mixed LDL and Arabic معلومات طبية that should wrap safely.',
          updatedAt: DateTime.now(),
        ),
      ];
    final router = _router();
    await tester.pumpWidget(
      _app(repository, router, locale: const Locale('ar'), scale: 1.5),
    );
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(
      find.byKey(const ValueKey('chat-history-session-s1')),
      findsOneWidget,
    );
    router.dispose();
  });
}
