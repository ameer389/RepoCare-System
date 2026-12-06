import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_list_group.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/data/models/chat_models.dart';
import 'package:mobile/features/ai_chat/data/repositories/chat_repository.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/ai_chat/presentation/pages/chat_history_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

/// Fixed clock of the page: Friday 4 December 2026, 15:00 (local).
final _now = DateTime(2026, 12, 4, 15);

class _HistoryRepository extends ChatRepository {
  _HistoryRepository() : super(DioClient());
  List<ChatSessionSummary> sessions = [];
  Completer<void>? deletion;
  Completer<void>? listGate;
  bool failList = false;
  int deleteCalls = 0;
  int listCalls = 0;

  @override
  Future<List<ChatSessionSummary>> list() async {
    listCalls++;
    if (listGate != null) await listGate!.future;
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

ChatSessionSummary _s(
  String id, {
  String title = 'Chat',
  String preview = '',
  DateTime? updatedAt,
  DateTime? createdAt,
}) => ChatSessionSummary(
  sessionId: id,
  title: title,
  lastMessagePreview: preview,
  updatedAt: updatedAt,
  createdAt: createdAt,
);

GoRouter _router({void Function(String)? onOpen}) => GoRouter(
  initialLocation: '/start',
  routes: [
    GoRoute(
      path: '/start',
      // Like the app: the chat controller and the signed-in account are
      // settled before the history opens.
      builder: (context, _) => Consumer(
        builder: (context, ref, _) {
          ref.watch(chatControllerProvider);
          return Scaffold(
            body: TextButton(
              onPressed: () => context.push(AppRoutes.aiChatHistory),
              child: const Text('open history'),
            ),
          );
        },
      ),
    ),
    GoRoute(
      path: AppRoutes.aiChatHistory,
      builder: (_, _) => ChatHistoryPage(now: _now),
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
      ).copyWith(textScaler: TextScaler.linear(scale), disableAnimations: true),
      child: child!,
    ),
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    routerConfig: router,
  ),
);

/// Pumps the history (pushed over a start page, so it can go back).
Future<GoRouter> _open(
  WidgetTester tester,
  _HistoryRepository repository, {
  Locale locale = const Locale('en'),
  double scale = 1,
  void Function(String)? onOpen,
  bool settle = true,
}) async {
  tester.view.physicalSize = const Size(400, 900);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  final router = _router(onOpen: onOpen);
  addTearDown(router.dispose);
  await tester.pumpWidget(
    _app(repository, router, locale: locale, scale: scale),
  );
  await tester.pumpAndSettle();
  await tester.tap(find.text('open history'));
  if (settle) {
    await tester.pumpAndSettle();
  } else {
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
  }
  return router;
}

Finder _row(String id) => find.byKey(ValueKey('chat-history-session-$id'));

void main() {
  setUpAll(() async {
    await initializeDateFormatting('en');
    await initializeDateFormatting('ar');
  });

  group('conversation count plural', () {
    final ar = AppLocalizationsAr();
    final en = AppLocalizationsEn();

    test('Arabic follows the CLDR plural forms', () {
      expect(ar.chatConversationCount(1), 'محادثة واحدة');
      expect(ar.chatConversationCount(2), 'محادثتان');
      expect(ar.chatConversationCount(3), '3 محادثات');
      expect(ar.chatConversationCount(10), '10 محادثات');
      expect(ar.chatConversationCount(11), '11 محادثة');
      expect(ar.chatConversationCount(99), '99 محادثة');
      expect(ar.chatConversationCount(100), '100 محادثة');
      // 410 ends in 10 ("أربعمئة وعشر محادثات"): the "few" form.
      expect(ar.chatConversationCount(410), '410 محادثات');
      expect(ar.chatConversationCount(411), '411 محادثة');
      expect(ar.chatConversationCount(0), 'لا توجد محادثات');
    });

    test('English singular and plural', () {
      expect(en.chatConversationCount(1), '1 conversation');
      expect(en.chatConversationCount(2), '2 conversations');
      expect(en.chatConversationCount(1200), '1,200 conversations');
    });

    for (final n in [1, 2, 3, 11, 410]) {
      testWidgets('the count line reads ${ar.chatConversationCount(n)}', (
        tester,
      ) async {
        final repository = _HistoryRepository()
          ..sessions = [
            for (var i = 0; i < n; i++)
              _s('s$i', updatedAt: _now.subtract(Duration(minutes: i))),
          ];
        await _open(tester, repository, locale: const Locale('ar'));
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('chat-history-count')))
              .data,
          ar.chatConversationCount(n),
        );
      });
    }
  });

  testWidgets('header: back, small centred title and New chat', (tester) async {
    final repository = _HistoryRepository()..sessions = [_s('s1')];
    await _open(tester, repository);
    expect(find.text('Chat history'), findsOneWidget);
    expect(find.byKey(const ValueKey('app-page-header-back')), findsOneWidget);
    final newChat = find.byKey(const ValueKey('chat-history-new-chat'));
    expect(
      find.descendant(of: newChat, matching: find.text('New chat')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: newChat, matching: find.byIcon(Icons.add_rounded)),
      findsOneWidget,
    );
    await tester.tap(newChat);
    await tester.pumpAndSettle();
    expect(find.text('Fresh chat'), findsOneWidget);

    // Back from history returns to where it was opened.
    final router = _router();
    addTearDown(router.dispose);
    await tester.pumpWidget(_app(repository, router));
    await tester.pumpAndSettle();
    await tester.tap(find.text('open history'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
    await tester.pumpAndSettle();
    expect(find.text('open history'), findsOneWidget);
  });

  testWidgets('sessions are grouped by recency, newest first', (tester) async {
    final repository = _HistoryRepository()
      ..sessions = [
        _s('oct', title: 'October', updatedAt: DateTime(2026, 10, 12)),
        _s('today', title: 'Today chat', updatedAt: DateTime(2026, 12, 4, 9)),
        _s('none', title: 'Undated'),
        _s('yday', title: 'Yesterday chat', updatedAt: DateTime(2026, 12, 3)),
        _s('week', title: 'Week chat', updatedAt: DateTime(2026, 11, 29)),
        // No updatedAt: listed by createdAt.
        _s('created', title: 'Created', createdAt: DateTime(2026, 12, 4, 7)),
        _s('nov', title: 'November', updatedAt: DateTime(2026, 11, 20)),
      ];
    await _open(tester, repository);

    final sections = [
      ('today', 'Today'),
      ('yesterday', 'Yesterday'),
      ('previous7Days', 'Previous 7 days'),
      ('month-2026-11', bidiIsolate('November 2026')),
      ('month-2026-10', bidiIsolate('October 2026')),
      ('undated', 'No date'),
    ];
    var lastY = -1.0;
    for (final (id, title) in sections) {
      final section = find.byKey(ValueKey('chat-history-section-$id'));
      await tester.scrollUntilVisible(
        section,
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(tester.widget<Text>(section).data, title);
      final y =
          tester.getTopLeft(section).dy +
          tester
              .state<ScrollableState>(find.byType(Scrollable).first)
              .position
              .pixels;
      expect(y, greaterThan(lastY));
      lastY = y;
    }
    // Rows sit inside one list group per section.
    expect(find.byType(AppListGroup), findsWidgets);
    expect(
      find.ancestor(of: _row('created'), matching: find.byType(AppListGroup)),
      findsOneWidget,
    );
  });

  testWidgets('rows: title, Markdown-free preview in its own direction, time', (
    tester,
  ) async {
    final repository = _HistoryRepository()
      ..sessions = [
        _s(
          's1',
          title: 'Reading my lipid panel',
          preview: '**Summary:** your `LDL` is [high](https://x.org)\n- diet',
          updatedAt: DateTime(2026, 12, 4, 9, 5),
        ),
        _s(
          's2',
          title: 'قراءة تحليل الدم',
          preview: '## الخلاصة\n**نتيجتك** طبيعية',
          updatedAt: DateTime(2026, 11, 20),
        ),
      ];
    await _open(tester, repository);
    final preview1 = tester.widget<Text>(
      find.byKey(const ValueKey('chat-history-preview-s1')),
    );
    expect(preview1.data, 'Summary: your LDL is high diet');
    expect(preview1.textDirection, TextDirection.ltr);
    expect(preview1.maxLines, 2);
    final preview2 = tester.widget<Text>(
      find.byKey(const ValueKey('chat-history-preview-s2')),
    );
    expect(preview2.data, 'الخلاصة نتيجتك طبيعية');
    expect(preview2.textDirection, TextDirection.rtl);

    expect(find.text('Reading my lipid panel'), findsOneWidget);
    expect(find.text('قراءة تحليل الدم'), findsOneWidget);
    final today = tester.widget<Text>(
      find.byKey(const ValueKey('chat-history-time-s1')),
    );
    expect(today.data, contains('9:05'));
    final older = tester.widget<Text>(
      find.byKey(const ValueKey('chat-history-time-s2')),
    );
    expect(older.data, bidiIsolate('Nov 20'));
  });

  testWidgets('a real title keeps the title + preview layout', (tester) async {
    final repository = _HistoryRepository()
      ..sessions = [
        _s(
          's1',
          title: '  Reading my lipid panel ',
          preview: 'Your LDL is high.',
        ),
      ];
    await _open(tester, repository);
    final title = tester.widget<Text>(
      find.descendant(
        of: find.byKey(const ValueKey('chat-history-title-s1')),
        matching: find.byType(Text),
      ),
    );
    expect(title.data, 'Reading my lipid panel');
    expect(title.maxLines, 1);
    expect(title.style?.fontSize, 15);
    final preview = tester.widget<Text>(
      find.byKey(const ValueKey('chat-history-preview-s1')),
    );
    expect(preview.data, 'Your LDL is high.');
  });

  for (final (label, defaultTitle, locale) in [
    ('empty', '  ', const Locale('en')),
    ('New chat', ' new CHAT ', const Locale('en')),
    ('محادثة جديدة', 'محادثة جديدة', const Locale('ar')),
  ]) {
    testWidgets('a default title ($label) gives way to the last message', (
      tester,
    ) async {
      const preview =
          '**الخلاصة:** الهيموغلوبين 37.5 g/dL أعلى من المرجع 13-17 g/dL، '
          'ويستحسن أن تعيد التحليل بعد أسبوعين مع طبيبك للتأكد من النتيجة '
          'ومناقشة الأسباب المحتملة.';
      final repository = _HistoryRepository()
        ..sessions = [
          _s('s1', title: defaultTitle, preview: preview, updatedAt: _now),
        ];
      await _open(tester, repository, locale: locale);

      for (final placeholder in ['New chat', 'محادثة جديدة']) {
        expect(
          find.descendant(of: _row('s1'), matching: find.text(placeholder)),
          findsNothing,
        );
      }
      final primaryFinder = find.byKey(const ValueKey('chat-history-title-s1'));
      final secondaryFinder = find.byKey(
        const ValueKey('chat-history-preview-s1'),
      );
      final primary = tester.widget<Text>(primaryFinder);
      final secondary = tester.widget<Text>(secondaryFinder);
      expect(primary.style?.fontSize, 14);
      expect(primary.style?.fontWeight, FontWeight.w600);
      expect(primary.maxLines, 1);
      expect(primary.textDirection, TextDirection.rtl);
      expect(secondary.style?.fontSize, 13);
      expect(secondary.maxLines, 2);
      expect(secondary.textDirection, TextDirection.rtl);

      // One continuous text: the first line, then the rest, Markdown-free,
      // with the measurements kept whole.
      expect(
        '${primary.data} ${secondary.data}',
        bidiIsolateMeasurements(
          'الخلاصة: الهيموغلوبين 37.5 g/dL أعلى من المرجع 13-17 g/dL، '
          'ويستحسن أن تعيد التحليل بعد أسبوعين مع طبيبك للتأكد من النتيجة '
          'ومناقشة الأسباب المحتملة.',
        ),
      );
      // The title part fills its line without being cut.
      final paragraph = tester.renderObject<RenderParagraph>(primaryFinder);
      expect(paragraph.didExceedMaxLines, isFalse);
      expect(secondary.data, isNotEmpty);
    });
  }

  testWidgets('a default title with a short preview has no second line', (
    tester,
  ) async {
    final repository = _HistoryRepository()
      ..sessions = [
        _s('s1', title: 'New chat', preview: 'What is **LDL**?'),
        _s('s2', title: '', preview: ''),
      ];
    await _open(tester, repository);
    expect(
      tester
          .widget<Text>(find.byKey(const ValueKey('chat-history-title-s1')))
          .data,
      'What is LDL?',
    );
    expect(find.byKey(const ValueKey('chat-history-preview-s1')), findsNothing);
    // Nothing to stand in: the localized placeholder stays.
    expect(
      tester
          .widget<Text>(find.byKey(const ValueKey('chat-history-title-s2')))
          .data,
      AppLocalizationsEn().chatUntitled,
    );
  });

  testWidgets('tapping a row opens that session', (tester) async {
    String? opened;
    final repository = _HistoryRepository()
      ..sessions = [
        _s('s1', updatedAt: _now),
        _s('s2', updatedAt: _now.subtract(const Duration(days: 1))),
      ];
    await _open(tester, repository, onOpen: (id) => opened = id);
    await tester.tap(_row('s2'));
    await tester.pumpAndSettle();
    expect(opened, 's2');
    expect(find.text('Opened session'), findsOneWidget);
  });

  for (final rtl in [false, true]) {
    testWidgets('swipe to delete asks first (${rtl ? 'rtl' : 'ltr'})', (
      tester,
    ) async {
      final repository = _HistoryRepository()
        ..sessions = [_s('s1', title: 'Lipids', updatedAt: _now)];
      repository.deletion = Completer<void>();
      await _open(tester, repository, locale: Locale(rtl ? 'ar' : 'en'));
      // Toward the start edge: left in English, right in Arabic.
      final swipe = Offset(rtl ? 300 : -300, 0);

      await tester.drag(_row('s1'), swipe);
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('chat-history-delete-dialog')),
        findsOneWidget,
      );
      await tester.tap(
        find.byKey(const ValueKey('chat-history-cancel-delete')),
      );
      await tester.pumpAndSettle();
      expect(repository.deleteCalls, 0);
      expect(_row('s1'), findsOneWidget);

      await tester.drag(_row('s1'), swipe);
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('chat-history-confirm-delete')),
      );
      await tester.pump();
      expect(repository.deleteCalls, 1);
      // Kept, with a spinner, until the server confirms.
      expect(_row('s1'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('chat-history-deleting')),
        findsOneWidget,
      );
      repository.deletion!.complete();
      await tester.pumpAndSettle();
      expect(_row('s1'), findsNothing);
      expect(find.byKey(const ValueKey('chat-history-empty')), findsOneWidget);
    });
  }

  testWidgets('long-press menu deletes after confirmation', (tester) async {
    final repository = _HistoryRepository()
      ..sessions = [
        _s('s1', title: 'Keep', updatedAt: _now),
        _s('s2', title: 'Remove', updatedAt: _now),
      ];
    await _open(tester, repository, locale: const Locale('ar'));
    await tester.longPress(_row('s2'));
    await tester.pumpAndSettle();
    final item = find.byKey(const ValueKey('chat-history-menu-delete'));
    expect(item, findsOneWidget);
    expect(
      find.descendant(of: item, matching: find.text('حذف')),
      findsOneWidget,
    );
    await tester.tap(item);
    await tester.pumpAndSettle();
    expect(find.text('هل تريد حذف هذه المحادثة نهائياً؟'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('chat-history-confirm-delete')));
    await tester.pumpAndSettle();
    expect(repository.deleteCalls, 1);
    expect(_row('s2'), findsNothing);
    expect(_row('s1'), findsOneWidget);
    expect(
      tester
          .widget<Text>(find.byKey(const ValueKey('chat-history-count')))
          .data,
      'محادثة واحدة',
    );
  });

  testWidgets('a failed deletion keeps the session and says so', (
    tester,
  ) async {
    final repository = _HistoryRepository()
      ..sessions = [_s('s1', title: 'Reports', updatedAt: _now)];
    repository.deletion = Completer<void>();
    await _open(tester, repository);
    await tester.longPress(_row('s1'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('chat-history-menu-delete')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('chat-history-confirm-delete')));
    await tester.pump();
    repository.deletion!.completeError(Exception('failure'));
    await tester.pumpAndSettle();
    expect(_row('s1'), findsOneWidget);
    expect(find.text('Could not delete the conversation.'), findsOneWidget);
  });

  testWidgets('empty: sparkle state with Start a chat', (tester) async {
    await _open(tester, _HistoryRepository());
    final empty = find.byKey(const ValueKey('chat-history-empty'));
    expect(empty, findsOneWidget);
    expect(find.text('No previous conversations yet.'), findsOneWidget);
    expect(
      find.descendant(of: empty, matching: find.byIcon(Icons.auto_awesome)),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('chat-history-count')), findsNothing);
    await tester.tap(find.byKey(const ValueKey('chat-history-start')));
    await tester.pumpAndSettle();
    expect(find.text('Fresh chat'), findsOneWidget);
  });

  testWidgets('error: retry recovers', (tester) async {
    final repository = _HistoryRepository()..failList = true;
    await _open(tester, repository);
    expect(find.byKey(const ValueKey('chat-history-error')), findsOneWidget);
    expect(find.text('Could not load conversations.'), findsOneWidget);
    repository
      ..failList = false
      ..sessions = [_s('s1', updatedAt: _now)];
    await tester.tap(find.byKey(const ValueKey('chat-history-retry')));
    await tester.pumpAndSettle();
    expect(_row('s1'), findsOneWidget);
  });

  testWidgets('loading: skeleton rows', (tester) async {
    final repository = _HistoryRepository()..listGate = Completer<void>();
    await _open(tester, repository, settle: false);
    expect(find.byKey(const ValueKey('chat-history-loading')), findsOneWidget);
    repository
      ..sessions = [_s('s1', updatedAt: _now)]
      ..listGate!.complete();
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('chat-history-loading')), findsNothing);
    expect(_row('s1'), findsOneWidget);
  });

  testWidgets('narrow large-text Arabic history has no overflow', (
    tester,
  ) async {
    final repository = _HistoryRepository()
      ..sessions = [
        _s(
          's1',
          title: 'قراءة تحليل الدهون مع عنوان طويل جداً للاختبار',
          preview:
              'Very long English backend text about a report, with mixed LDL '
              'and Arabic معلومات طبية that should wrap safely.',
          updatedAt: _now,
        ),
        _s(
          's2',
          title: 'محادثة جديدة',
          preview:
              'الهيموغلوبين 37.5 g/dL ضمن المرجع 13-17 g/dL مع نص طويل جداً '
              'يلتف على أكثر من سطر في الشاشة الضيقة.',
          updatedAt: _now,
        ),
      ];
    await _open(tester, repository, locale: const Locale('ar'), scale: 1.5);
    tester.view.physicalSize = const Size(320, 700);
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(_row('s1'), findsOneWidget);
    expect(find.byKey(const ValueKey('chat-history-title-s2')), findsOneWidget);
  });
}
