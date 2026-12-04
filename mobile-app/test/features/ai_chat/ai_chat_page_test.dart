import 'dart:async';

import 'package:dio/dio.dart';
import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/utils/markdown_text.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/data/models/chat_models.dart';
import 'package:mobile/features/ai_chat/data/repositories/chat_repository.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/ai_chat/presentation/pages/ai_chat_page.dart';
import 'package:mobile/features/ai_chat/presentation/providers/chat_hints_provider.dart';
import 'package:mobile/features/ai_chat/presentation/widgets/ai_identity.dart';
import 'package:mobile/features/ai_chat/presentation/widgets/chat_composer.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

import '../../core/widgets/widget_test_harness.dart';

final _en = AppLocalizationsEn();
final _ar = AppLocalizationsAr();

class _User extends Fake implements User {
  @override
  String get uid => 'test-user';
}

ChatMessage _msg(
  String id,
  String role,
  String content, {
  List<ChatContextReference> refs = const [],
  DateTime? at,
}) => ChatMessage(
  messageId: id,
  role: role,
  content: content,
  contextReferences: refs,
  createdAt: at,
);

ChatSession _session(List<ChatMessage> messages, {String id = 's1'}) =>
    ChatSession(
      sessionId: id,
      title: 'Chat',
      messages: messages,
      contextReferences: const [],
    );

typedef _Sent = ({String content, String type, String? id});

class _Repository extends ChatRepository {
  _Repository() : super(DioClient());

  int creates = 0;
  int gets = 0;
  final sent = <_Sent>[];

  /// When set, the next send waits for it.
  Completer<SendChatResult>? gate;

  /// The gate the last waiting send took (complete it to answer).
  Completer<SendChatResult>? waiting;

  /// When set, the next send throws it.
  Object? failNext;

  /// Returned by [get] (an empty session when null).
  ChatSession? stored;

  /// When set, [get] waits for it.
  Completer<void>? getGate;

  int get sends => sent.length;

  @override
  Future<ChatSession> create() async {
    creates++;
    return _session(const [], id: 'session-1');
  }

  @override
  Future<ChatSession> get(String id) async {
    gets++;
    if (getGate != null) await getGate!.future;
    return stored ?? _session(const [], id: id);
  }

  @override
  Future<SendChatResult> send(
    String id,
    String content, {
    String contextType = 'GENERAL',
    String? contextId,
  }) async {
    sent.add((content: content, type: contextType, id: contextId));
    final failure = failNext;
    if (failure != null) {
      failNext = null;
      throw failure;
    }
    final taken = gate;
    if (taken != null) {
      gate = null;
      waiting = taken;
      return taken.future;
    }
    return reply(content, 'Reply ${sent.length}.', n: sent.length);
  }

  static SendChatResult reply(
    String question,
    String answer, {
    int n = 1,
    List<ChatContextReference> refs = const [],
  }) => SendChatResult(
    userMessage: _msg('u$n', 'USER', question),
    assistantMessage: _msg('a$n', 'ASSISTANT', answer, refs: refs),
  );
}

GoRouter _router({String initial = AppRoutes.aiChat}) => GoRouter(
  initialLocation: initial,
  routes: [
    GoRoute(
      path: '/start',
      builder: (context, _) => Scaffold(
        body: TextButton(
          onPressed: () => context.push(AppRoutes.aiChat),
          child: const Text('open chat'),
        ),
      ),
    ),
    GoRoute(
      path: AppRoutes.aiChat,
      builder: (_, state) => AiChatPage(
        intent: state.extra is ChatLaunchIntent
            ? state.extra as ChatLaunchIntent
            : null,
      ),
    ),
    GoRoute(
      path: AppRoutes.aiChatHistory,
      builder: (_, _) => const Scaffold(body: Text('History page')),
    ),
    GoRoute(
      path: AppRoutes.aiChatSessionPath,
      builder: (_, state) =>
          AiChatPage(sessionId: state.pathParameters['sessionId']),
    ),
    GoRoute(
      path: AppRoutes.reportDetailsPath,
      builder: (_, state) =>
          Scaffold(body: Text('Report ${state.pathParameters['reportId']}')),
    ),
  ],
);

Widget _app(
  _Repository repository, {
  Locale locale = const Locale('en'),
  Widget home = const AiChatPage(),
  GoRouter? router,
  ChatHints hints = ChatHints.empty,
  String? firstName,
}) {
  Widget reduceMotion(BuildContext context, Widget? child) => MediaQuery(
    data: MediaQuery.of(context).copyWith(disableAnimations: true),
    child: child!,
  );
  return ProviderScope(
    overrides: [
      chatRepositoryProvider.overrideWithValue(repository),
      authStateChangesProvider.overrideWith(
        (ref) => Stream<User?>.value(_User()),
      ),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncData(false),
      ),
      chatHintsProvider.overrideWithValue(hints),
      chatFirstNameProvider.overrideWithValue(firstName),
    ],
    child: router == null
        ? MaterialApp(
            locale: locale,
            builder: reduceMotion,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: home,
          )
        : MaterialApp.router(
            locale: locale,
            builder: reduceMotion,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            routerConfig: router,
          ),
  );
}

void _phone(WidgetTester tester) {
  tester.view.physicalSize = const Size(400, 900);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

/// Lets the auth stream emit, the page activate and the controller settle.
Future<void> _settle(WidgetTester tester) async {
  await tester.pump();
  await tester.pump(const Duration(milliseconds: 50));
  await tester.pump(const Duration(milliseconds: 300));
}

Future<void> _type(WidgetTester tester, String text) async {
  final field = find.byKey(const ValueKey('chat-composer-field'));
  await tester.tap(field);
  await tester.enterText(field, text);
  await tester.pump();
}

Future<void> _tapSend(WidgetTester tester) async {
  await tester.tap(find.byKey(const ValueKey('chat-send-button')));
  await tester.pump();
}

TextField _field(WidgetTester tester) =>
    tester.widget<TextField>(find.byKey(const ValueKey('chat-composer-field')));

bool _sendEnabled(WidgetTester tester) {
  final semantics = tester.widget<Semantics>(
    find
        .ancestor(
          of: find.byKey(const ValueKey('chat-send-button')),
          matching: find.byType(Semantics),
        )
        .first,
  );
  return semantics.properties.enabled ?? false;
}

/// Every text span rendered by Markdown (selectable answers).
Iterable<TextSpan> _markdownSpans(WidgetTester tester) sync* {
  Iterable<TextSpan> walk(InlineSpan span) sync* {
    if (span is TextSpan) {
      yield span;
      for (final child in span.children ?? const <InlineSpan>[]) {
        yield* walk(child);
      }
    }
  }

  for (final text in tester.widgetList<SelectableText>(
    find.byType(SelectableText),
  )) {
    if (text.textSpan != null) yield* walk(text.textSpan!);
  }
}

Future<void> _openSession(
  WidgetTester tester,
  _Repository repository,
  List<ChatMessage> messages, {
  Locale locale = const Locale('en'),
  GoRouter? router,
}) async {
  repository.stored = _session(messages);
  await tester.pumpWidget(
    _app(
      repository,
      locale: locale,
      home: const AiChatPage(sessionId: 's1'),
      router: router,
    ),
  );
  await _settle(tester);
}

/// [text] without bidi isolate marks, to check what the user reads.
String _withoutIsolates(String text) => text
    .replaceAll(kFirstStrongIsolate, '')
    .replaceAll(kLeftToRightIsolate, '')
    .replaceAll(kPopDirectionalIsolate, '');

const _hints = ChatHints(
  latestReport: ChatReportHint(reportId: 'rep_9', name: 'cbc4'),
  healthScore: 73,
  lastMeal: ChatMealHint(mealId: 'meal_7', calories: 420),
);

void main() {
  setUpAll(() async {
    await initializeDateFormatting('en');
    await initializeDateFormatting('ar');
  });

  group('header', () {
    testWidgets(
      'title, default subtitle, history and new chat (no back at root)',
      (tester) async {
        _phone(tester);
        final repository = _Repository();
        final router = _router();
        await tester.pumpWidget(_app(repository, router: router));
        await _settle(tester);

        expect(find.text('Ask RepoCare'), findsOneWidget);
        expect(
          find.text('Your health data and trusted medical knowledge'),
          findsOneWidget,
        );
        expect(find.byKey(const ValueKey('chat-header-context')), findsNothing);
        expect(find.byKey(const ValueKey('chat-header-back')), findsNothing);
        expect(find.bySemanticsLabel('Chat history'), findsOneWidget);
        expect(find.bySemanticsLabel('New chat'), findsOneWidget);
        expect(
          tester.getSize(find.byKey(const ValueKey('chat-header-history'))),
          const Size.square(42),
        );

        // New chat clears what was typed.
        await _type(tester, 'Draft question');
        await tester.tap(find.byKey(const ValueKey('chat-header-new')));
        await tester.pump();
        expect(_field(tester).controller!.text, isEmpty);

        await tester.tap(find.byKey(const ValueKey('chat-header-history')));
        await _settle(tester);
        expect(find.text('History page'), findsOneWidget);
        router.dispose();
      },
    );

    testWidgets('back button appears when the page can pop and pops', (
      tester,
    ) async {
      _phone(tester);
      final router = _router(initial: '/start');
      await tester.pumpWidget(_app(_Repository(), router: router));
      await _settle(tester);
      await tester.tap(find.text('open chat'));
      await _settle(tester);
      expect(find.byKey(const ValueKey('chat-header-back')), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('chat-header-back')));
      await _settle(tester);
      expect(find.text('open chat'), findsOneWidget);
      router.dispose();
    });

    testWidgets('subtitle names the report of the latest answer', (
      tester,
    ) async {
      _phone(tester);
      await _openSession(tester, _Repository(), [
        _msg('u1', 'USER', 'What does my low MCV mean?'),
        _msg(
          'a1',
          'ASSISTANT',
          'It is slightly below the range.',
          refs: const [
            ChatContextReference(
              contextType: 'MEDICAL_REPORT',
              contextId: 'rep_1',
              label: 'cbc4',
            ),
          ],
        ),
      ], locale: const Locale('ar'));
      final context = find.byKey(const ValueKey('chat-header-context'));
      expect(context, findsOneWidget);
      expect(
        find.descendant(
          of: context,
          matching: find.text('يستند إلى تقرير ${bidiIsolate('cbc4')}'),
        ),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('chat-header-subtitle')), findsNothing);
    });

    testWidgets('subtitle does not repeat "تقرير" in the report name', (
      tester,
    ) async {
      _phone(tester);
      await _openSession(tester, _Repository(), [
        _msg('u1', 'USER', 'اشرح لي النتيجة'),
        _msg(
          'a1',
          'ASSISTANT',
          'النتائج ضمن المعدل.',
          refs: const [
            ChatContextReference(
              contextType: 'MEDICAL_REPORT',
              contextId: 'rep_1',
              label: 'تقرير الدم الكامل',
            ),
          ],
        ),
      ], locale: const Locale('ar'));
      final subtitle = tester
          .widget<Text>(
            find.descendant(
              of: find.byKey(const ValueKey('chat-header-context')),
              matching: find.byType(Text),
            ),
          )
          .data!;
      expect(subtitle, 'يستند إلى ${bidiIsolate('تقرير الدم الكامل')}');
      expect(_withoutIsolates(subtitle), isNot(contains('تقرير تقرير')));
    });

    testWidgets('a report launch intent names the report before any reply', (
      tester,
    ) async {
      _phone(tester);
      final repository = _Repository()..gate = Completer();
      Future<void> launch(ChatHints hints) async {
        await tester.pumpWidget(
          _app(
            repository,
            hints: hints,
            home: AiChatPage(
              intent: ChatLaunchIntent(
                question: 'Explain this report.',
                contextType: 'MEDICAL_REPORT',
                contextId: 'rep_1',
                reportId: 'rep_1',
              ),
            ),
          ),
        );
        await _settle(tester);
      }

      await launch(const ChatHints(reportNames: {'rep_1': 'Lipid panel'}));
      expect(
        find.text('Based on report ${bidiIsolate('Lipid panel')}'),
        findsOneWidget,
      );

      await tester.pumpWidget(const SizedBox());
      repository.gate = Completer();
      await launch(ChatHints.empty);
      expect(find.text('Based on your report'), findsOneWidget);
    });
  });

  group('welcome', () {
    testWidgets('greets by first name in Arabic, with pills and aura', (
      tester,
    ) async {
      _phone(tester);
      await tester.pumpWidget(
        _app(_Repository(), locale: const Locale('ar'), firstName: 'عبدالله'),
      );
      await _settle(tester);
      expect(
        find.text(_ar.chatGreeting(bidiIsolate('عبدالله'))),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('chat-ai-orb')), findsOneWidget);
      for (final pill in ['تقاريرك', 'قراءاتك', 'مصادر موثوقة']) {
        expect(find.text(pill), findsOneWidget);
      }
      expect(find.text('جرّب أن تسأل'), findsOneWidget);
      expect(
        tester
            .widget<AnimatedOpacity>(find.byKey(const ValueKey('chat-aura')))
            .opacity,
        1,
      );
      expect(find.byKey(const ValueKey('chat-disclaimer')), findsOneWidget);
    });

    testWidgets('greets without a name', (tester) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository()));
      await _settle(tester);
      expect(find.text(_en.chatGreetingNoName), findsOneWidget);
    });

    testWidgets('four suggestion cards show hints from the user data', (
      tester,
    ) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository(), hints: _hints));
      await _settle(tester);
      for (var i = 0; i < 4; i++) {
        expect(find.byKey(ValueKey('chat-suggestion-$i')), findsOneWidget);
      }
      expect(find.byKey(const ValueKey('chat-suggestion-4')), findsNothing);
      String hint(int i) => tester
          .widget<Text>(
            find.descendant(
              of: find.byKey(ValueKey('chat-suggestion-$i')),
              matching: find.byKey(const ValueKey('chat-suggestion-hint')),
            ),
          )
          .data!;
      expect(hint(0), startsWith('Report ${bidiIsolate('cbc4')}'));
      expect(hint(1), 'Heart health · 73 of 100');
      expect(hint(2), 'Last meal ≈ 420 kcal');
      expect(hint(3), 'From your wearable readings');
      expect(find.text('What do you think of my last meal?'), findsOneWidget);
      expect(
        find.text('How have my heart rate readings been?'),
        findsOneWidget,
      );
    });

    testWidgets('the report hint does not repeat "تقرير"', (tester) async {
      _phone(tester);
      await tester.pumpWidget(
        _app(
          _Repository(),
          locale: const Locale('ar'),
          hints: ChatHints(
            latestReport: ChatReportHint(
              reportId: 'rep_9',
              name: 'تقرير الدم الكامل',
              date: DateTime(2026, 11, 20),
            ),
          ),
        ),
      );
      await _settle(tester);
      final hint = tester
          .widget<Text>(
            find.descendant(
              of: find.byKey(const ValueKey('chat-suggestion-0')),
              matching: find.byKey(const ValueKey('chat-suggestion-hint')),
            ),
          )
          .data!;
      expect(hint, startsWith('${bidiIsolate('تقرير الدم الكامل')} · '));
      expect(_withoutIsolates(hint), isNot(contains('تقرير تقرير')));
    });

    testWidgets('suggestion hints fall back to generic texts', (tester) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository(), locale: const Locale('ar')));
      await _settle(tester);
      for (final hint in [
        'تقاريرك المرفوعة',
        'صحة القلب',
        'من تحليلات وجباتك',
        'من قراءات سوارك',
      ]) {
        expect(find.text(hint), findsOneWidget);
      }
    });

    final cases = [
      (
        i: 0,
        hints: _hints,
        q: _en.chatSuggestionReport,
        type: 'MEDICAL_REPORT',
        id: 'rep_9',
      ),
      (
        i: 1,
        hints: _hints,
        q: _en.chatSuggestionScore,
        type: 'HEALTH_SUMMARY',
        id: null,
      ),
      (
        i: 2,
        hints: _hints,
        q: _en.chatSuggestionMeal,
        type: 'MEAL_ANALYSIS',
        id: 'meal_7',
      ),
      (
        i: 3,
        hints: _hints,
        q: _en.chatSuggestionHeartRate,
        type: 'GENERAL',
        id: null,
      ),
      (
        i: 0,
        hints: ChatHints.empty,
        q: _en.chatSuggestionReport,
        type: 'GENERAL',
        id: null,
      ),
      (
        i: 2,
        hints: ChatHints.empty,
        q: _en.chatSuggestionMeal,
        type: 'GENERAL',
        id: null,
      ),
    ];
    for (final c in cases) {
      testWidgets('suggestion ${c.i} sends its text in ${c.type} '
          '(${c.hints == ChatHints.empty ? 'no data' : 'with data'})', (
        tester,
      ) async {
        _phone(tester);
        final repository = _Repository();
        await tester.pumpWidget(_app(repository, hints: c.hints));
        await _settle(tester);
        final card = find.byKey(ValueKey('chat-suggestion-${c.i}'));
        await tester.ensureVisible(card);
        await tester.tap(card);
        await _settle(tester);
        expect(repository.sent, [(content: c.q, type: c.type, id: c.id)]);
        expect(find.byKey(const ValueKey('chat-suggestion-0')), findsNothing);
        expect(find.text('Reply 1.'), findsOneWidget);
      });
    }
  });

  group('messages', () {
    final conversation = [
      _msg('u1', 'USER', 'Hello there'),
      _msg('a1', 'ASSISTANT', 'First answer.'),
      _msg('u2', 'USER', 'And now?'),
      _msg(
        'a2',
        'ASSISTANT',
        '**Summary:** fine\n\n## Causes\n\n- Iron deficiency\n- Thalassemia trait',
      ),
    ];

    for (final direction in bothDirections) {
      testWidgets('user bubble at the end, AI badge at the start '
          '(${direction.name})', (tester) async {
        _phone(tester);
        await _openSession(
          tester,
          _Repository(),
          conversation,
          locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
        );
        final bubble = tester.getRect(find.text('Hello there'));
        final badge = tester.getRect(
          find.descendant(
            of: find.byKey(const ValueKey('chat-message-a1')),
            matching: find.byType(AiBadge),
          ),
        );
        if (direction == TextDirection.ltr) {
          expect(bubble.right, greaterThan(300));
          expect(badge.left, lessThan(30));
        } else {
          expect(bubble.left, lessThan(100));
          expect(badge.right, greaterThan(370));
        }
        // The gradient bubble is at most ~82% of the row.
        final userRow = tester.getRect(
          find.byKey(const ValueKey('chat-message-u1')),
        );
        final decorated = tester.getRect(
          find
              .ancestor(
                of: find.text('Hello there'),
                matching: find.byType(DecoratedBox),
              )
              .first,
        );
        expect(decorated.width, lessThanOrEqualTo(userRow.width * 0.82 + 0.5));
      });
    }

    testWidgets('Markdown renders bold, headings and brand bullets', (
      tester,
    ) async {
      _phone(tester);
      await _openSession(tester, _Repository(), conversation);
      final spans = _markdownSpans(tester).toList();
      final bold = spans.firstWhere((s) => s.text == 'Summary:');
      expect(bold.style!.fontWeight, FontWeight.w600);
      expect(bold.style!.color, AppColors.ink);
      expect(spans.any((s) => (s.text ?? '').contains('**')), isFalse);
      final heading = spans.firstWhere((s) => s.text == 'Causes');
      expect(heading.style!.fontFamily, 'Alexandria');
      expect(heading.style!.fontWeight, FontWeight.w600);
      expect(
        find.byKey(const ValueKey('chat-markdown-bullet')),
        findsNWidgets(2),
      );
      expect(spans.any((s) => s.text == 'Iron deficiency'), isTrue);
    });

    testWidgets('an English answer in the Arabic UI reads left to right', (
      tester,
    ) async {
      _phone(tester);
      await _openSession(tester, _Repository(), [
        _msg('u1', 'USER', 'What is LDL?'),
        _msg('a1', 'ASSISTANT', 'LDL is the bad cholesterol.'),
      ], locale: const Locale('ar'));
      final answer = find.byType(SelectableText).first;
      expect(Directionality.of(tester.element(answer)), TextDirection.ltr);
      expect(
        tester.widget<Text>(find.text('What is LDL?')).textDirection,
        TextDirection.ltr,
      );
    });

    testWidgets('an Arabic answer in the English UI reads right to left', (
      tester,
    ) async {
      _phone(tester);
      await _openSession(tester, _Repository(), [
        _msg('u1', 'USER', 'ما معنى LDL؟'),
        _msg('a1', 'ASSISTANT', 'LDL… **الخلاصة:** هو الكوليسترول الضار.'),
        _msg('a2', 'ASSISTANT', '**الخلاصة:** هو الكوليسترول الضار.'),
      ]);
      final answers = find.byType(SelectableText);
      // First strong letter decides: "LDL" → LTR, "الخلاصة" → RTL.
      expect(
        Directionality.of(tester.element(answers.first)),
        TextDirection.ltr,
      );
      expect(
        Directionality.of(tester.element(answers.last)),
        TextDirection.rtl,
      );
      expect(
        tester.widget<Text>(find.text('ما معنى LDL؟')).textDirection,
        TextDirection.rtl,
      );
    });

    testWidgets('context reference chips carry an icon per context type', (
      tester,
    ) async {
      _phone(tester);
      final router = _router(initial: AppRoutes.aiChatSession('s1'));
      final repository = _Repository()
        ..stored = _session([
          _msg('u1', 'USER', 'Q'),
          _msg(
            'a1',
            'ASSISTANT',
            'A.',
            refs: const [
              ChatContextReference(
                contextType: 'MEDICAL_REPORT',
                contextId: 'rep_1',
                label: 'cbc4',
              ),
              ChatContextReference(
                contextType: 'REPORT_INSIGHT',
                contextId: 'rep_1',
                label: 'Insight',
              ),
              ChatContextReference(
                contextType: 'HEALTH_SUMMARY',
                contextId: null,
                label: 'Health score',
              ),
              ChatContextReference(
                contextType: 'MEAL_ANALYSIS',
                contextId: 'm1',
                label: 'Lunch',
              ),
              ChatContextReference(
                contextType: 'HEALTH_ALERT',
                contextId: 'al1',
                label: 'Alert',
              ),
              ChatContextReference(
                contextType: 'OTHER',
                contextId: null,
                label: 'Source',
              ),
              ChatContextReference(
                contextType: 'OTHER',
                contextId: null,
                label: '  ',
              ),
            ],
          ),
        ]);
      await tester.pumpWidget(_app(repository, router: router));
      await _settle(tester);
      const icons = [
        Icons.description_outlined,
        Icons.description_outlined,
        Icons.favorite_border_rounded,
        Icons.restaurant_rounded,
        Icons.notifications_none_rounded,
        Icons.link_rounded,
      ];
      for (var i = 0; i < icons.length; i++) {
        final chip = find.byKey(ValueKey('chat-reference-a1-$i'));
        expect(chip, findsOneWidget);
        expect(
          find.descendant(of: chip, matching: find.byIcon(icons[i])),
          findsOneWidget,
        );
      }
      // Blank labels are not shown.
      expect(find.byKey(const ValueKey('chat-reference-a1-6')), findsNothing);
      expect(find.text(bidiIsolate('cbc4')), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('chat-reference-a1-0')));
      await _settle(tester);
      expect(find.text('Report rep_1'), findsOneWidget);
      router.dispose();
    });

    testWidgets('copy puts the plain answer on the clipboard and confirms', (
      tester,
    ) async {
      _phone(tester);
      String? copied;
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        SystemChannels.platform,
        (call) async {
          if (call.method == 'Clipboard.setData') {
            copied = (call.arguments as Map)['text'] as String;
          }
          return null;
        },
      );
      addTearDown(
        () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          SystemChannels.platform,
          null,
        ),
      );
      await _openSession(tester, _Repository(), conversation);
      expect(find.byTooltip('Copy reply'), findsNWidgets(2));
      await tester.tap(find.byKey(const ValueKey('chat-copy-a2')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(
        copied,
        stripMarkdown(conversation.last.content, singleLine: false),
      );
      expect(copied, contains('• Iron deficiency'));
      expect(find.text('Reply copied'), findsOneWidget);
    });

    testWidgets('ranges and units are isolated on screen, copied as written', (
      tester,
    ) async {
      _phone(tester);
      String? copied;
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        SystemChannels.platform,
        (call) async {
          if (call.method == 'Clipboard.setData') {
            copied = (call.arguments as Map)['text'] as String;
          }
          return null;
        },
      );
      addTearDown(
        () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          SystemChannels.platform,
          null,
        ),
      );
      const question = 'ما معنى 37.5 g/dL؟';
      const answer =
          'الهيموغلوبين **13.2 g/dL** (المرجع 13-17 g/dL).\n\n'
          '- MCV `80-100 fL`';
      await _openSession(tester, _Repository(), [
        _msg('u1', 'USER', question),
        _msg('a1', 'ASSISTANT', answer),
      ], locale: const Locale('ar'));

      String lri(String run) =>
          '$kLeftToRightIsolate$run$kPopDirectionalIsolate';
      const nb = kNoBreakSpace;
      const wj = kWordJoiner;

      // User bubble.
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('chat-message-u1')),
          matching: find.text('ما معنى ${lri('37.5${nb}g/${wj}dL')}؟'),
        ),
        findsOneWidget,
      );

      // Assistant Markdown: bold still parsed, code span untouched.
      final shown = tester
          .widgetList<SelectableText>(
            find.descendant(
              of: find.byKey(const ValueKey('chat-message-a1')),
              matching: find.byType(SelectableText),
            ),
          )
          .map((t) => t.textSpan!.toPlainText())
          .join('\n');
      expect(shown, contains(lri('13.2${nb}g/${wj}dL')));
      expect(shown, contains('(المرجع ${lri('13-${wj}17${nb}g/${wj}dL')})'));
      expect(shown, contains('80-100 fL'));
      expect(shown, isNot(contains('**')));

      await tester.tap(find.byKey(const ValueKey('chat-copy-a1')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(copied, stripMarkdown(answer, singleLine: false));
      for (final mark in [kLeftToRightIsolate, nb, wj]) {
        expect(copied, isNot(contains(mark)));
      }
    });

    testWidgets('message time shows only when createdAt exists', (
      tester,
    ) async {
      _phone(tester);
      await _openSession(tester, _Repository(), [
        _msg('u1', 'USER', 'Q', at: DateTime(2026, 12, 4, 9, 5)),
        _msg('a1', 'ASSISTANT', 'A.'),
      ]);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('chat-message-u1')),
          matching: find.textContaining('9:05'),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('chat-message-a1')),
          matching: find.textContaining(':'),
        ),
        findsNothing,
      );
    });
  });

  group('follow-ups', () {
    testWidgets('only after the latest answer; send in the current context '
        'and hide while sending', (tester) async {
      _phone(tester);
      final repository = _Repository();
      final intent = ChatLaunchIntent(
        question: 'Explain my report.',
        contextType: 'MEDICAL_REPORT',
        contextId: 'rep_1',
        reportId: 'rep_1',
      );
      await tester.pumpWidget(
        _app(repository, home: AiChatPage(intent: intent)),
      );
      await _settle(tester);
      expect(repository.sends, 1);
      expect(find.byKey(const ValueKey('chat-follow-ups')), findsOneWidget);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('chat-message-a1')),
          matching: find.byKey(const ValueKey('chat-follow-ups')),
        ),
        findsOneWidget,
      );

      repository.gate = Completer();
      await tester.tap(find.text('Explain it more simply'));
      await tester.pump();
      expect(repository.sent.last, (
        content: 'Explain it more simply',
        type: 'MEDICAL_REPORT',
        id: 'rep_1',
      ));
      expect(find.byKey(const ValueKey('chat-follow-ups')), findsNothing);

      repository.waiting!.complete(
        _Repository.reply('Explain it more simply', 'Simpler.', n: 2),
      );
      await _settle(tester);
      expect(find.byKey(const ValueKey('chat-follow-ups')), findsOneWidget);
      // Now after the second answer only.
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('chat-message-a2')),
          matching: find.byKey(const ValueKey('chat-follow-ups')),
        ),
        findsOneWidget,
      );
      expect(find.text('What should I ask my doctor?'), findsOneWidget);
    });
  });

  group('sending', () {
    testWidgets('valid send clears the input, keeps the question pending and '
        'shows the typing indicator', (tester) async {
      _phone(tester);
      final repository = _Repository()..gate = Completer();
      await tester.pumpWidget(_app(repository));
      await _settle(tester);

      expect(_sendEnabled(tester), isFalse);
      await _type(tester, 'What is hemoglobin?');
      expect(_field(tester).focusNode!.hasFocus, isTrue);
      expect(_sendEnabled(tester), isTrue);
      await tester.tap(find.byTooltip('Send'));
      await tester.pump();

      expect(repository.sends, 1);
      expect(_field(tester).controller!.text, isEmpty);
      expect(_field(tester).focusNode!.hasFocus, isFalse);
      expect(find.byKey(const ValueKey('chat-pending')), findsOneWidget);
      expect(find.text('What is hemoglobin?'), findsOneWidget);
      expect(find.byKey(const ValueKey('chat-typing')), findsOneWidget);
      expect(find.text('repoCare is preparing a response...'), findsOneWidget);
      expect(find.byKey(const ValueKey('chat-send-progress')), findsOneWidget);
      expect(_sendEnabled(tester), isFalse);

      repository.waiting!.complete(
        _Repository.reply('What is hemoglobin?', 'A backend response.'),
      );
      await _settle(tester);
      expect(find.byKey(const ValueKey('chat-typing')), findsNothing);
      expect(find.byKey(const ValueKey('chat-send-progress')), findsNothing);
      expect(find.text('A backend response.'), findsOneWidget);
      expect(find.byKey(const ValueKey('chat-message-a1')), findsOneWidget);
    });

    testWidgets('blank and too-long input cannot be sent', (tester) async {
      _phone(tester);
      final repository = _Repository();
      await tester.pumpWidget(_app(repository));
      await _settle(tester);
      await _type(tester, '   ');
      expect(_sendEnabled(tester), isFalse);
      await _tapSend(tester);
      expect(repository.sends, 0);
      expect(_field(tester).controller!.text, '   ');

      await _type(tester, 'x' * 4001);
      expect(_sendEnabled(tester), isFalse);
      expect(
        find.byKey(const ValueKey('chat-composer-counter')),
        findsOneWidget,
      );
      await _tapSend(tester);
      expect(repository.sends, 0);
    });

    testWidgets('composer outline turns brand while focused', (tester) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository()));
      await _settle(tester);
      Color border() =>
          ((tester
                              .widget<AnimatedContainer>(
                                find.byKey(const ValueKey('chat-composer')),
                              )
                              .decoration!
                          as BoxDecoration)
                      .border!
                  as Border)
              .top
              .color;
      expect(border(), AppColors.border);
      await tester.tap(find.byKey(const ValueKey('chat-composer-field')));
      await tester.pump(const Duration(milliseconds: 200));
      expect(border(), AppColors.brandFocus);
    });

    testWidgets('typed text sets the field direction', (tester) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository(), locale: const Locale('ar')));
      await _settle(tester);
      expect(_field(tester).textDirection, isNull);
      await _type(tester, 'What is LDL?');
      expect(_field(tester).textDirection, TextDirection.ltr);
      await _type(tester, 'ما معنى LDL؟');
      expect(_field(tester).textDirection, TextDirection.rtl);
    });

    testWidgets(
      'Arabic multiline send clears input and retains question once',
      (tester) async {
        _phone(tester);
        final repository = _Repository()..gate = Completer();
        await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
        await _settle(tester);
        await _type(tester, 'ما هو الهيموغلوبين؟\nاشرح أكثر.');
        await tester.tap(find.byTooltip('إرسال'));
        await tester.pump();
        expect(_field(tester).controller!.text, isEmpty);
        expect(
          repository.sent.single.content,
          'ما هو الهيموغلوبين؟\nاشرح أكثر.',
        );
        expect(find.text('ما هو الهيموغلوبين؟\nاشرح أكثر.'), findsOneWidget);
      },
    );

    for (final direction in bothDirections) {
      testWidgets('send arrow points to the end edge (${direction.name})', (
        tester,
      ) async {
        _phone(tester);
        await tester.pumpWidget(
          _app(
            _Repository(),
            locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
          ),
        );
        await _settle(tester);
        final icon = find.byIcon(ChatComposer.sendIcon);
        expect(icon, findsOneWidget);
        expect(ChatComposer.sendIcon.matchTextDirection, isTrue);
        expect(isIconMirrored(tester, icon), direction == TextDirection.rtl);
      });
    }
  });

  group('errors', () {
    testWidgets('a failed send shows an inline Retry that resends once', (
      tester,
    ) async {
      _phone(tester);
      final repository = _Repository()
        ..failNext = DioException(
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
        );
      await tester.pumpWidget(_app(repository));
      await _settle(tester);
      await _type(tester, 'Please explain this.');
      await _tapSend(tester);
      await _settle(tester);

      final error = find.byKey(const ValueKey('chat-error'));
      expect(error, findsOneWidget);
      expect(
        find.text('repoCare could not generate a response. Please try again.'),
        findsOneWidget,
      );
      expect(find.text('Please explain this.'), findsOneWidget);
      expect(
        find.descendant(of: error, matching: find.text('Retry')),
        findsOneWidget,
      );
      expect(find.byIcon(Icons.error_outline_rounded), findsOneWidget);
      // Inline, not a full-page state: the composer stays.
      expect(find.byKey(const ValueKey('chat-composer-field')), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('chat-error-action')));
      await _settle(tester);
      expect(repository.sends, 2);
      expect(find.byKey(const ValueKey('chat-error')), findsNothing);
      expect(find.text('Reply 2.'), findsOneWidget);
    });

    testWidgets('an uncertain send offers Check status, never a second POST', (
      tester,
    ) async {
      _phone(tester);
      final repository = _Repository()
        ..failNext = DioException(
          requestOptions: RequestOptions(),
          type: DioExceptionType.receiveTimeout,
        );
      await tester.pumpWidget(_app(repository));
      await _settle(tester);
      await _type(tester, 'Slow question');
      await _tapSend(tester);
      await _settle(tester);

      expect(find.text('Check conversation status'), findsOneWidget);
      expect(_sendEnabled(tester), isFalse);
      expect(find.byKey(const ValueKey('chat-send-progress')), findsNothing);
      final getsBefore = repository.gets;
      await tester.tap(find.byKey(const ValueKey('chat-error-action')));
      await _settle(tester);
      expect(repository.gets, getsBefore + 1);
      expect(repository.sends, 1);
    });
  });

  group('layout', () {
    testWidgets('the navigation hides with the keyboard; the composer sits '
        'right above it', (tester) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository()));
      await _settle(tester);
      expect(find.byType(DashboardBottomNavigation), findsOneWidget);
      final navTop = tester.getRect(find.byType(DashboardBottomNavigation)).top;
      expect(
        tester.getRect(find.byKey(const ValueKey('chat-disclaimer'))).bottom,
        lessThan(navTop),
      );

      tester.view.viewInsets = const FakeViewPadding(bottom: 300);
      addTearDown(tester.view.resetViewInsets);
      await tester.pump();
      expect(find.byType(DashboardBottomNavigation), findsNothing);
      expect(
        tester.getRect(find.byKey(const ValueKey('chat-disclaimer'))).bottom,
        closeTo(900 - 300 - 12, 1),
      );
    });

    testWidgets('the Ask tab is the active one', (tester) async {
      _phone(tester);
      await tester.pumpWidget(_app(_Repository()));
      await _settle(tester);
      expect(find.byKey(const ValueKey('bottom-nav-ask-true')), findsOneWidget);
    });

    testWidgets('loading a conversation shows a skeleton of messages', (
      tester,
    ) async {
      _phone(tester);
      final repository = _Repository()..getGate = Completer();
      await tester.pumpWidget(
        _app(repository, home: const AiChatPage(sessionId: 's1')),
      );
      await _settle(tester);
      expect(
        find.byKey(const ValueKey('chat-loading-skeleton')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('chat-ai-orb')), findsNothing);
      repository.stored = _session([_msg('a1', 'ASSISTANT', 'Loaded.')]);
      repository.getGate!.complete();
      await _settle(tester);
      expect(find.byKey(const ValueKey('chat-loading-skeleton')), findsNothing);
      expect(find.text('Loaded.'), findsOneWidget);
    });

    testWidgets('narrow large-text Arabic chat has no overflow', (
      tester,
    ) async {
      tester.view.physicalSize = const Size(320, 700);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      await tester.pumpWidget(
        _app(_Repository(), locale: const Locale('ar'), hints: _hints),
      );
      await _settle(tester);
      expect(tester.takeException(), isNull);
    });
  });

  group('launch intent', () {
    for (final contextType in ['MEDICAL_REPORT', 'REPORT_INSIGHT']) {
      testWidgets('$contextType intent sends once, keeps its context for '
          'follow-ups, and resets on New chat', (tester) async {
        _phone(tester);
        final repository = _Repository()..gate = Completer();
        final intent = ChatLaunchIntent(
          question: 'Please explain Hemoglobin: Report finding.',
          contextType: contextType,
          contextId: 'rep_123456',
          reportId: 'rep_123456',
          biomarkerCode: 'HGB',
          biomarkerName: 'Hemoglobin',
          insightText: 'Report finding.',
        );
        Widget app() => _app(repository, home: AiChatPage(intent: intent));
        await tester.pumpWidget(app());
        await _settle(tester);
        expect(repository.creates, 1);
        expect(repository.sent.single, (
          content: 'Please explain Hemoglobin: Report finding.',
          type: contextType,
          id: 'rep_123456',
        ));
        expect(_field(tester).controller!.text, isEmpty);

        // A rebuild does not send the consumed intent again.
        await tester.pumpWidget(app());
        await tester.pump();
        expect(repository.sends, 1);

        repository.waiting!.complete(
          _Repository.reply(intent.question, '**Backend reply**'),
        );
        await _settle(tester);
        expect(find.text('Backend reply'), findsOneWidget);

        await _type(tester, 'What does high creatinine mean?');
        await _tapSend(tester);
        await _settle(tester);
        expect(repository.sent.last.type, contextType);
        expect(repository.sent.last.id, 'rep_123456');

        await tester.tap(find.byKey(const ValueKey('chat-header-new')));
        await tester.pump();
        expect(find.byKey(const ValueKey('chat-ai-orb')), findsOneWidget);
        await _type(tester, 'General question');
        await _tapSend(tester);
        expect(repository.sent.last, (
          content: 'General question',
          type: 'GENERAL',
          id: null,
        ));
      });
    }
  });
}
