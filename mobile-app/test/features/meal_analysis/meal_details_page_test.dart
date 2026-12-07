import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/meal_analysis/data/datasources/meal_analysis_remote_datasource.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/data/repositories/meal_analysis_repository.dart';
import 'package:mobile/features/meal_analysis/presentation/pages/meal_details_page.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('saved analysis: header name, sections and saved note', (
    tester,
  ) async {
    final repository = _Repository(meal: _meal(name: 'Lunch bowl'));
    await _pump(tester, repository);

    expect(
      tester.widget<Text>(find.byKey(const ValueKey('meal-header-title'))).data,
      'Lunch bowl',
    );
    expect(find.byKey(const ValueKey('meal-summary-card')), findsOneWidget);
    expect(find.byKey(const ValueKey('meal-saved-photo-note')), findsOneWidget);
    expect(find.byKey(const ValueKey('meal-calories-card')), findsOneWidget);
    expect(find.text('2 foods'), findsOneWidget);
    expect(find.byKey(const ValueKey('meal-notes-section')), findsOneWidget);
    expect(find.byKey(const ValueKey('meal-nutrition-take')), findsOneWidget);
    expect(find.byKey(const ValueKey('meal-ask-bar')), findsOneWidget);
    final delete = tester.widget<AppButton>(
      find.byKey(const ValueKey('meal-delete-button')),
    );
    expect(delete.variant, AppButtonVariant.destructiveSoft);
    expect(delete.label, 'Delete analysis');
  });

  testWidgets('unnamed meal uses "Meal details" as the header title', (
    tester,
  ) async {
    await _pump(tester, _Repository(meal: _meal()), locale: const Locale('ar'));
    expect(
      tester.widget<Text>(find.byKey(const ValueKey('meal-header-title'))).data,
      'تفاصيل الوجبة',
    );
    expect(find.text('وجبة'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('loading shows the skeleton', (tester) async {
    final repository = _Repository(meal: _meal(), holdGet: true);
    await _pump(tester, repository, settle: false);
    await tester.pump();
    expect(find.byKey(const ValueKey('meal-details-loading')), findsOneWidget);
  });

  testWidgets('ask bar opens the chat with the meal context', (tester) async {
    await _pump(tester, _Repository(meal: _meal()), locale: const Locale('ar'));
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('meal-ask-bar')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('اسأل عن هذه الوجبة'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('meal-ask-bar')));
    await tester.pumpAndSettle();

    final intent = _lastIntent!;
    expect(intent.contextType, 'MEAL_ANALYSIS');
    expect(intent.contextId, 'meal-1');
    expect(intent.question, 'ما رأيك في هذه الوجبة؟');
  });

  testWidgets('delete asks first; cancel keeps, confirm deletes and leaves', (
    tester,
  ) async {
    final repository = _Repository(meal: _meal());
    await _pump(tester, repository);
    await _tapDelete(tester);

    expect(find.byKey(const ValueKey('meal-delete-dialog')), findsOneWidget);
    expect(find.text('Delete this analysis?'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('meal-delete-cancel')));
    await tester.pumpAndSettle();
    expect(repository.deleted, isEmpty);
    expect(find.byKey(const ValueKey('meal-summary-card')), findsOneWidget);

    await _tapDelete(tester);
    await tester.tap(find.byKey(const ValueKey('meal-delete-confirm')));
    await tester.pumpAndSettle();
    expect(repository.deleted, ['meal-1']);
    expect(find.text('meals-home'), findsOneWidget);
  });

  testWidgets('a failed delete keeps the analysis and says so', (tester) async {
    final repository = _Repository(
      meal: _meal(),
      deleteError: Exception('server'),
    );
    await _pump(tester, repository);
    await _tapDelete(tester);
    await tester.tap(find.byKey(const ValueKey('meal-delete-confirm')));
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('meal-delete-error')), findsOneWidget);
    expect(
      find.text('Could not delete the analysis. Please try again.'),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('meal-summary-card')), findsOneWidget);
  });

  testWidgets('failed analysis: failure card, Try again goes to capture', (
    tester,
  ) async {
    final repository = _Repository(meal: _meal(status: 'FAILED'));
    await _pump(tester, repository);

    expect(find.byKey(const ValueKey('meal-failed-card')), findsOneWidget);
    expect(
      find.text('This photo could not be analyzed. You can try a new photo.'),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('meal-delete-button')), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('meal-try-again')));
    await tester.pumpAndSettle();
    expect(find.text('meals-home'), findsOneWidget);
  });

  testWidgets('404 shows "unavailable" with a retry', (tester) async {
    final options = RequestOptions(path: '/meals/meal-1');
    final repository = _Repository(
      getError: DioException(
        requestOptions: options,
        response: Response(requestOptions: options, statusCode: 404),
      ),
    );
    await _pump(tester, repository);

    expect(find.byKey(const ValueKey('meal-details-error')), findsOneWidget);
    expect(
      find.text("This analysis is unavailable or you don't have access."),
      findsOneWidget,
    );
    repository
      ..getError = null
      ..meal = _meal(name: 'Back');
    await tester.tap(find.byKey(const ValueKey('meal-details-retry')));
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('meal-summary-card')), findsOneWidget);
    expect(repository.gets, 2);
  });
}

ChatLaunchIntent? _lastIntent;

Future<void> _tapDelete(WidgetTester tester) async {
  await tester.scrollUntilVisible(
    find.byKey(const ValueKey('meal-delete-button')),
    200,
    scrollable: find.byType(Scrollable).first,
  );
  await tester.tap(find.byKey(const ValueKey('meal-delete-button')));
  await tester.pumpAndSettle();
}

Future<void> _pump(
  WidgetTester tester,
  _Repository repository, {
  Locale locale = const Locale('en'),
  bool settle = true,
}) async {
  tester.view.physicalSize = const Size(400, 1400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  _lastIntent = null;
  final router = GoRouter(
    initialLocation: AppRoutes.mealDetails('meal-1'),
    routes: [
      GoRoute(
        path: AppRoutes.meals,
        builder: (_, _) => const Scaffold(body: Text('meals-home')),
      ),
      GoRoute(
        path: AppRoutes.mealDetailsPath,
        builder: (_, state) =>
            MealDetailsPage(mealId: state.pathParameters['mealId']!),
      ),
      GoRoute(
        path: AppRoutes.aiChat,
        builder: (_, state) {
          _lastIntent = state.extra as ChatLaunchIntent?;
          return const Scaffold(body: Text('chat'));
        },
      ),
    ],
  );
  addTearDown(router.dispose);
  await tester.pumpWidget(
    ProviderScope(
      retry: (_, _) => null,
      overrides: [
        mealUserIdProvider.overrideWith((ref) => 'user-1'),
        mealRepositoryProvider.overrideWith((ref) => repository),
        profileOptionalDetailsBadgeProvider.overrideWith(
          (ref) => const AsyncData(false),
        ),
      ],
      child: MaterialApp.router(
        routerConfig: router,
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
      ),
    ),
  );
  if (settle) await tester.pumpAndSettle();
}

MealAnalysis _meal({String? name, String status = 'COMPLETED'}) {
  final failed = status == 'FAILED';
  return MealAnalysis.fromJson({
    'mealId': 'meal-1',
    'mealName': name,
    'status': status,
    'detectedFoods': failed
        ? <Object>[]
        : [
            {'name': 'Chicken', 'category': 'POULTRY'},
            {'name': 'Rice'},
          ],
    'mealNotes': failed
        ? null
        : [
            {
              'key': 'K',
              'kind': 'LIMIT',
              'text': 'Limit sweet drinks with this meal.',
              'biomarker': 'HBA1C',
              'reportDate': '2026-06-20',
              'source': 'Backend source',
            },
          ],
    'estimatedCalories': failed ? null : 420,
    'nutritionSummary': 'A balanced plate.',
    'riskLevel': failed ? 'UNKNOWN' : 'ATTENTION',
    'createdAt': '2026-11-25T12:15:00Z',
    'updatedAt': '2026-11-25T12:15:00Z',
  });
}

class _Repository extends MealAnalysisRepository {
  _Repository({
    this.meal,
    this.getError,
    this.deleteError,
    this.holdGet = false,
  }) : super(MealAnalysisRemoteDatasource(DioClient()));

  MealAnalysis? meal;
  Object? getError;
  final Object? deleteError;
  final bool holdGet;
  final deleted = <String>[];
  int gets = 0;

  @override
  Future<MealAnalysis> get(String id) async {
    gets++;
    if (holdGet) return Completer<MealAnalysis>().future;
    if (getError != null) throw getError!;
    return meal!;
  }

  @override
  Future<void> delete(String id) async {
    if (deleteError != null) throw deleteError!;
    deleted.add(id);
  }

  @override
  Future<List<MealAnalysis>> list() async => [];
}
