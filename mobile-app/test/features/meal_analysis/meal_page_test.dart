import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:image_picker/image_picker.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/features/meal_analysis/data/datasources/meal_analysis_remote_datasource.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/data/repositories/meal_analysis_repository.dart';
import 'package:mobile/features/meal_analysis/presentation/pages/meal_analysis_page.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('429 keeps image and inputs without automatic retry', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(400, 1200);
    tester.view.devicePixelRatio = 1;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    final picker = _Picker('assets/images/meal_example.jpg');
    final repository = _Repository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          mealUserIdProvider.overrideWith((ref) => 'user-1'),
          mealHistoryProvider('user-1').overrideWith((ref) async => []),
          mealPickerProvider.overrideWith((ref) => picker),
          mealRepositoryProvider.overrideWith((ref) => repository),
          profileOptionalDetailsBadgeProvider.overrideWith(
            (ref) => const AsyncData(false),
          ),
        ],
        child: const MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: MealAnalysisPage(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    await tester.runAsync(() async {
      await tester.tap(find.text('Choose from library'));
      await Future<void>.delayed(const Duration(milliseconds: 100));
    });
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).at(0), 'Lunch');
    await tester.enterText(find.byType(TextField).at(1), 'Homemade');
    await tester.runAsync(() async {
      await tester.tap(find.text('Analyze meal'));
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
    expect(find.textContaining('2 minutes'), findsOneWidget);
    expect(find.text('Change'), findsOneWidget);
    expect(find.text('Lunch'), findsOneWidget);
    expect(find.text('Homemade'), findsOneWidget);
    expect(repository.uploads, 1);
  });
  testWidgets('home renders photo actions and actual empty history', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(400, 1200);
    tester.view.devicePixelRatio = 1;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          mealUserIdProvider.overrideWith((ref) => 'user-1'),
          mealHistoryProvider('user-1').overrideWith((ref) async => []),
          profileOptionalDetailsBadgeProvider.overrideWith(
            (ref) => const AsyncData(false),
          ),
        ],
        child: const MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: MealAnalysisPage(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Take a photo'), findsOneWidget);
    expect(find.text('Choose from library'), findsOneWidget);
    expect(find.text('No meals analyzed yet.'), findsOneWidget);
    expect(find.text('EXAMPLE'), findsOneWidget);
    expect(find.text('Grilled chicken bowl'), findsNothing);
  });

  testWidgets(
    'gallery, change, camera, and confirmation keep the selected image',
    (tester) async {
      tester.view.physicalSize = const Size(400, 1200);
      tester.view.devicePixelRatio = 1;
      addTearDown(() {
        tester.view.resetPhysicalSize();
        tester.view.resetDevicePixelRatio();
      });
      final picker = _Picker('assets/images/meal_example.jpg');
      final repository = _Repository();
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            mealUserIdProvider.overrideWith((ref) => 'user-1'),
            mealHistoryProvider('user-1').overrideWith((ref) async => []),
            mealPickerProvider.overrideWith((ref) => picker),
            mealRepositoryProvider.overrideWith((ref) => repository),
            profileOptionalDetailsBadgeProvider.overrideWith(
              (ref) => const AsyncData(false),
            ),
          ],
          child: const MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: MealAnalysisPage(),
          ),
        ),
      );
      await tester.pumpAndSettle();
      await tester.runAsync(() async {
        await tester.tap(find.text('Choose from library'));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      await tester.pumpAndSettle();
      expect(picker.sources, [ImageSource.gallery]);
      expect(picker.widths, [1568]);
      expect(picker.qualities, [85]);
      expect(find.text('Photo ready for analysis'), findsOneWidget);
      expect(find.text('Analyze meal'), findsOneWidget);
      expect(repository.uploads, 0);
      await tester.tap(find.text('Change'));
      await tester.pumpAndSettle();
      await tester.runAsync(() async {
        await tester.tap(find.text('Take a photo'));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      await tester.pumpAndSettle();
      expect(picker.sources, [ImageSource.gallery, ImageSource.camera]);
      expect(picker.widths, [1568, 1568]);
      expect(picker.qualities, [85, 85]);
      expect(repository.uploads, 0);
      await tester.runAsync(() async {
        await tester.tap(find.text('Analyze meal'));
        await Future<void>.delayed(const Duration(milliseconds: 100));
      });
      await tester.pump();
      expect(find.text('Analyzing your meal...'), findsOneWidget);
      expect(repository.uploads, 1);
      await tester.tap(find.text('Analyze meal'));
      expect(repository.uploads, 1);
      repository.complete();
      await tester.pumpAndSettle();
      expect(find.text('Actual backend summary'), findsOneWidget);
    },
  );
}

class _Picker extends ImagePicker {
  _Picker(this.path);
  final String path;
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
    sources.add(source);
    widths.add(maxWidth);
    qualities.add(imageQuality);
    return XFile(path);
  }
}

class _Repository extends MealAnalysisRepository {
  _Repository() : super(MealAnalysisRemoteDatasource(DioClient()));
  int uploads = 0;
  final _pending = Completer<MealAnalysis>();

  void complete() => _pending.complete(
    MealAnalysis.fromJson({
      'mealId': 'meal-1',
      'mealName': 'Lunch',
      'status': 'COMPLETED',
      'detectedFoods': [
        {'name': 'Rice', 'confidence': null},
      ],
      'estimatedCalories': 420,
      'nutritionSummary': 'Actual backend summary',
      'riskLevel': 'UNKNOWN',
      'createdAt': '2026-11-25T12:15:00Z',
      'updatedAt': '2026-11-25T12:15:00Z',
    }),
  );
  void fail(Object error) => _pending.completeError(error);
  @override
  Future<MealAnalysis> analyze(
    File image, {
    String? mealName,
    String? notes,
  }) async {
    uploads++;
    return _pending.future;
  }
}
