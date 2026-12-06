import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/meal_analysis/data/datasources/meal_analysis_remote_datasource.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/data/repositories/meal_analysis_repository.dart';
import 'package:mobile/features/meal_analysis/presentation/pages/meal_analysis_page.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

final _now = DateTime(2026, 11, 25, 18);

void main() {
  group('home', () {
    testWidgets('capture card, empty recent meals and disclaimer', (
      tester,
    ) async {
      await _pump(tester, history: (_) async => []);
      expect(find.byKey(const ValueKey('meal-capture-card')), findsOneWidget);
      expect(find.text('Take a photo'), findsOneWidget);
      expect(find.text('From gallery'), findsOneWidget);
      expect(find.text('Example'), findsOneWidget);
      expect(find.text('Meal analysis'), findsOneWidget);
      expect(find.byKey(const ValueKey('recent-meals-empty')), findsOneWidget);
      expect(find.text('No meals analyzed yet.'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('meal-disclaimer')),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(
        find.text(
          'Nutrition information is estimated and is not medical advice.',
        ),
        findsOneWidget,
      );
    });

    testWidgets('Arabic home renders RTL without layout errors', (
      tester,
    ) async {
      await _pump(tester, history: (_) async => [], locale: const Locale('ar'));
      expect(find.text('تحليل الوجبة'), findsOneWidget);
      expect(find.text('التقاط صورة'), findsOneWidget);
      expect(find.text('من المعرض'), findsOneWidget);
      expect(find.text('الوجبات الأخيرة'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('recent meals load with skeleton rows', (tester) async {
      final pending = Completer<List<MealAnalysis>>();
      await _pump(tester, history: (_) => pending.future, settle: false);
      await tester.pump();
      expect(
        find.byKey(const ValueKey('recent-meals-loading')),
        findsOneWidget,
      );
      // Capture stays usable while the list loads.
      expect(find.byKey(const ValueKey('meal-capture-camera')), findsOneWidget);
      pending.complete([]);
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('recent-meals-empty')), findsOneWidget);
    });

    testWidgets('recent meals error retries the list', (tester) async {
      var calls = 0;
      await _pump(
        tester,
        history: (_) async {
          calls++;
          if (calls == 1) throw Exception('offline');
          return [_meal(id: 'm1', name: 'Lunch')];
        },
      );
      expect(find.byKey(const ValueKey('recent-meals-error')), findsOneWidget);
      expect(find.text('Could not load recent meals.'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-capture-card')), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('recent-meals-retry')));
      await tester.pumpAndSettle();
      expect(calls, 2);
      expect(find.byKey(const ValueKey('recent-meal-m1')), findsOneWidget);
    });

    testWidgets('recent meals are grouped by recency and open details', (
      tester,
    ) async {
      final meals = [
        _meal(id: 'old', name: 'Old dinner', at: DateTime(2026, 9, 3, 20)),
        _meal(
          id: 'today',
          name: 'Lunch',
          at: _now.subtract(const Duration(hours: 4)),
          risk: 'ATTENTION',
        ),
        _meal(
          id: 'yesterday',
          name: 'Breakfast',
          at: _now.subtract(const Duration(days: 1)),
        ),
        _meal(id: 'failed', status: 'FAILED', at: DateTime(2026, 11, 21, 9)),
      ];
      final router = GoRouter(
        initialLocation: AppRoutes.meals,
        routes: [
          GoRoute(
            path: AppRoutes.meals,
            builder: (_, _) => MealAnalysisPage(now: _now),
          ),
          GoRoute(
            path: AppRoutes.mealDetailsPath,
            builder: (_, state) => Scaffold(
              body: Text('details-${state.pathParameters['mealId']}'),
            ),
          ),
        ],
      );
      addTearDown(router.dispose);
      await _pump(tester, history: (_) async => meals, router: router);

      final order = [
        'recent-meals-group-today',
        'recent-meal-today',
        'recent-meals-group-yesterday',
        'recent-meal-yesterday',
        'recent-meals-group-previous7Days',
        'recent-meal-failed',
        'recent-meals-group-month-2026-09',
        'recent-meal-old',
      ];
      final tops = [
        for (final key in order)
          tester.getTopLeft(find.byKey(ValueKey(key))).dy,
      ];
      for (var i = 1; i < tops.length; i++) {
        expect(tops[i], greaterThan(tops[i - 1]), reason: order[i]);
      }
      expect(find.text('Linked to your reports'), findsOneWidget);
      expect(find.text('Not recognized'), findsOneWidget);
      expect(find.text('Meal'), findsOneWidget);
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('recent-meal-calories-today')),
            )
            .data,
        '≈ 420 kcal',
      );

      await tester.tap(find.byKey(const ValueKey('recent-meal-today')));
      await tester.pumpAndSettle();
      expect(find.text('details-today'), findsOneWidget);
    });

    testWidgets('picker failure shows the existing message', (tester) async {
      await _pump(
        tester,
        history: (_) async => [],
        picker: _Picker('missing.jpg', throwOnPick: true),
      );
      await tester.runAsync(() async {
        await tester.tap(find.byKey(const ValueKey('meal-capture-camera')));
        await Future<void>.delayed(const Duration(milliseconds: 50));
      });
      await tester.pumpAndSettle();
      expect(
        find.text('Could not open the camera or photo library.'),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('meal-capture-card')), findsOneWidget);
    });
  });

  group('capture and analysis', () {
    testWidgets(
      'gallery, change, camera, analyzing state, then the inline result',
      (tester) async {
        final picker = _Picker('assets/images/meal_example.jpg');
        final repository = _Repository();
        await _pump(
          tester,
          history: (_) async => [],
          picker: picker,
          repository: repository,
        );

        await tester.runAsync(() async {
          await tester.tap(find.byKey(const ValueKey('meal-capture-gallery')));
          await Future<void>.delayed(const Duration(milliseconds: 100));
        });
        await tester.pumpAndSettle();
        expect(picker.sources, [ImageSource.gallery]);
        expect(picker.widths, [1568]);
        expect(picker.qualities, [85]);
        expect(find.byKey(const ValueKey('meal-photo-ready')), findsOneWidget);
        expect(find.text('Photo ready for analysis'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('meal-optional-fields')),
          findsOneWidget,
        );
        expect(repository.uploads, 0);

        await tester.tap(find.byKey(const ValueKey('meal-photo-change')));
        await tester.pumpAndSettle();
        await tester.runAsync(() async {
          await tester.tap(find.byKey(const ValueKey('meal-change-camera')));
          await Future<void>.delayed(const Duration(milliseconds: 100));
        });
        await tester.pumpAndSettle();
        expect(picker.sources, [ImageSource.gallery, ImageSource.camera]);
        expect(picker.widths, [1568, 1568]);
        expect(picker.qualities, [85, 85]);
        expect(repository.uploads, 0);

        await tester.enterText(
          find.descendant(
            of: find.byKey(const ValueKey('meal-name-field')),
            matching: find.byType(TextField),
          ),
          'Lunch',
        );
        await tester.runAsync(() async {
          await tester.tap(find.byKey(const ValueKey('meal-analyze-button')));
          await Future<void>.delayed(const Duration(milliseconds: 100));
        });
        await tester.pump();
        expect(find.byKey(const ValueKey('meal-analyzing')), findsOneWidget);
        expect(find.byKey(const ValueKey('meal-scan-line')), findsOneWidget);
        expect(find.text('Analyzing your meal…'), findsOneWidget);
        expect(find.text('This may take a few seconds.'), findsOneWidget);
        expect(find.byKey(const ValueKey('meal-analyze-button')), findsNothing);
        expect(repository.uploads, 1);
        expect(repository.lastName, 'Lunch');

        repository.complete(_mealJson(name: 'Lunch'));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('meal-analyzing')), findsNothing);
        expect(find.byKey(const ValueKey('meal-summary-card')), findsOneWidget);
        expect(find.text('Actual backend summary'), findsOneWidget);
        expect(find.text('≈ 420 kcal'), findsOneWidget);
        expect(find.byKey(const ValueKey('meal-ask-bar')), findsOneWidget);
        // Just analyzed: the photo is shown, not the "saved" note.
        expect(
          find.byKey(const ValueKey('meal-saved-photo-note')),
          findsNothing,
        );

        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('meal-new-button')),
          200,
          scrollable: find.byType(Scrollable).first,
        );
        await tester.tap(find.byKey(const ValueKey('meal-new-button')));
        await tester.pumpAndSettle();
        expect(find.byKey(const ValueKey('meal-capture-card')), findsOneWidget);
      },
    );

    testWidgets('429 keeps image and inputs without automatic retry', (
      tester,
    ) async {
      final repository = _Repository();
      await _pump(
        tester,
        history: (_) async => [],
        picker: _Picker('assets/images/meal_example.jpg'),
        repository: repository,
      );
      await tester.runAsync(() async {
        await tester.tap(find.byKey(const ValueKey('meal-capture-gallery')));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).at(0), 'Lunch');
      await tester.enterText(find.byType(TextField).at(1), 'Homemade');
      await tester.runAsync(() async {
        await tester.tap(find.byKey(const ValueKey('meal-analyze-button')));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      final options = RequestOptions(path: '/meals/analyze');
      repository.fail(
        DioException(
          requestOptions: options,
          response: Response(
            requestOptions: options,
            statusCode: 429,
            headers: Headers.fromMap({
              'retry-after': ['61'],
            }),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('meal-error')), findsOneWidget);
      expect(find.textContaining('2 minutes'), findsOneWidget);
      expect(find.text('Change'), findsOneWidget);
      expect(find.text('Lunch'), findsOneWidget);
      expect(find.text('Homemade'), findsOneWidget);
      expect(repository.uploads, 1);
    });

    testWidgets('a saved FAILED analysis shows Try again back to capture', (
      tester,
    ) async {
      final repository = _Repository();
      await _pump(
        tester,
        history: (_) async => [],
        picker: _Picker('assets/images/meal_example.jpg'),
        repository: repository,
        locale: const Locale('ar'),
      );
      await tester.runAsync(() async {
        await tester.tap(find.byKey(const ValueKey('meal-capture-gallery')));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      await tester.pumpAndSettle();
      await tester.runAsync(() async {
        await tester.tap(find.byKey(const ValueKey('meal-analyze-button')));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      repository.complete(
        _mealJson(status: 'FAILED', calories: null, foods: const []),
      );
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('meal-failed-card')), findsOneWidget);
      expect(find.text('لم يتم التعرف'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-ask-bar')), findsNothing);
      await tester.tap(find.byKey(const ValueKey('meal-try-again')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('meal-capture-card')), findsOneWidget);
      expect(tester.takeException(), isNull);
    });
  });
}

Future<void> _pump(
  WidgetTester tester, {
  required Future<List<MealAnalysis>> Function(Ref ref) history,
  ImagePicker? picker,
  MealAnalysisRepository? repository,
  Locale locale = const Locale('en'),
  GoRouter? router,
  bool settle = true,
}) async {
  tester.view.physicalSize = const Size(400, 1400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  final overrides = [
    mealUserIdProvider.overrideWith((ref) => 'user-1'),
    mealHistoryProvider('user-1').overrideWith(history),
    if (picker != null) mealPickerProvider.overrideWith((ref) => picker),
    if (repository != null)
      mealRepositoryProvider.overrideWith((ref) => repository),
    profileOptionalDetailsBadgeProvider.overrideWith(
      (ref) => const AsyncData(false),
    ),
  ];
  await tester.pumpWidget(
    ProviderScope(
      // No automatic retries: the error state stays until the user retries.
      retry: (_, _) => null,
      overrides: overrides,
      child: router == null
          ? MaterialApp(
              locale: locale,
              localizationsDelegates: AppLocalizations.localizationsDelegates,
              supportedLocales: AppLocalizations.supportedLocales,
              home: MealAnalysisPage(now: _now),
            )
          : MaterialApp.router(
              routerConfig: router,
              locale: locale,
              localizationsDelegates: AppLocalizations.localizationsDelegates,
              supportedLocales: AppLocalizations.supportedLocales,
            ),
    ),
  );
  if (settle) await tester.pumpAndSettle();
}

Map<String, dynamic> _mealJson({
  String id = 'meal-1',
  String? name,
  String status = 'COMPLETED',
  int? calories = 420,
  String risk = 'UNKNOWN',
  List<Map<String, dynamic>> foods = const [
    {'name': 'Rice', 'confidence': null},
  ],
  DateTime? at,
}) {
  final created = (at ?? _now.subtract(const Duration(hours: 1)))
      .toUtc()
      .toIso8601String();
  return {
    'mealId': id,
    'mealName': name,
    'status': status,
    'detectedFoods': foods,
    'estimatedCalories': calories,
    'nutritionSummary': 'Actual backend summary',
    'riskLevel': risk,
    'createdAt': created,
    'updatedAt': created,
  };
}

MealAnalysis _meal({
  required String id,
  String? name,
  String status = 'COMPLETED',
  String risk = 'UNKNOWN',
  DateTime? at,
}) => MealAnalysis.fromJson(
  _mealJson(
    id: id,
    name: name,
    status: status,
    risk: risk,
    at: at,
    calories: status == 'FAILED' ? null : 420,
  ),
);

class _Picker extends ImagePicker {
  _Picker(this.path, {this.throwOnPick = false});
  final String path;
  final bool throwOnPick;
  final List<ImageSource> sources = [];
  final List<double?> widths = [];
  final List<int?> qualities = [];

  @override
  Future<XFile?> pickImage({
    required ImageSource source,
    double? maxWidth,
    double? maxHeight,
    int? imageQuality,
    CameraDevice preferredCameraDevice = CameraDevice.rear,
    bool requestFullMetadata = true,
  }) async {
    if (throwOnPick) throw Exception('no camera');
    sources.add(source);
    widths.add(maxWidth);
    qualities.add(imageQuality);
    return XFile(path);
  }
}

class _Repository extends MealAnalysisRepository {
  _Repository() : super(MealAnalysisRemoteDatasource(DioClient()));
  int uploads = 0;
  String? lastName;
  final _pending = Completer<MealAnalysis>();

  void complete(Map<String, dynamic> json) =>
      _pending.complete(MealAnalysis.fromJson(json));
  void fail(Object error) => _pending.completeError(error);

  @override
  Future<MealAnalysis> analyze(
    File image, {
    String? mealName,
    String? notes,
  }) async {
    uploads++;
    lastName = mealName;
    return _pending.future;
  }
}
