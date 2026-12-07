import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/features/devices/data/glucose_data_exception.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/glucose_data_models.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/domain/carelink_export_guide.dart';
import 'package:mobile/features/devices/presentation/pages/carelink_export_guide_page.dart';
import 'package:mobile/features/devices/presentation/pages/carelink_import_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_data_sources_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_insights_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_data_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_chart.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../glucose_data_fakes.dart';
import '../nightscout_fakes.dart';

// Every file, value and date here is synthetic.
final _now = DateTime.utc(2026, 12, 1, 9, 56);

void main() {
  group('Glucose Insights without Nightscout', () {
    testWidgets('offers both options and the export guide link', (
      tester,
    ) async {
      await _surface(tester);
      // Overview of a new user: both ways to add data, one tap away.
      await tester.pumpWidget(
        _insights(FakeNightscoutRepository(), FakeGlucoseDataRepository()),
      );
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('glucose-overview-no-data')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('glucose-overview-import')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('glucose-overview-connect')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('glucose-history')), findsNothing);

      // Data Sources: the import option with its guide, and the connect form.
      await tester.pumpWidget(
        _insights(
          FakeNightscoutRepository(),
          FakeGlucoseDataRepository(),
          page: const GlucoseDataSourcesPage(),
        ),
      );
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('carelink-import-entry')),
        findsOneWidget,
      );
      expect(find.text('Import CareLink CSV'), findsOneWidget);
      expect(find.text('How to export your glucose data?'), findsOneWidget);
      expect(find.text('Connect Nightscout'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('nightscout-connect-form')),
        findsOneWidget,
      );
      // Nothing stored yet: no empty history card.
      expect(find.byKey(const ValueKey('glucose-history')), findsNothing);
      expect(find.textContaining('Dexcom'), findsNothing);
    });

    testWidgets('a CSV-only user sees the imported history at its own dates, '
        'labelled as imported and never as live', (tester) async {
      await _surface(tester);
      final dataTo = DateTime.utc(2026, 10, 30, 20, 55);
      final glucose = FakeGlucoseDataRepository(
        sourcesJson: {
          'sources': [csvSourceJson()],
        },
        readings: [
          for (var i = 0; i < 24; i++)
            (
              dataTo.subtract(Duration(minutes: 5 * i)),
              100.0 + i,
              'CARELINK_CSV',
            ),
        ],
        dataFrom: DateTime.utc(2026, 10, 1, 21),
        dataTo: dataTo,
        meterCount: 1,
      );
      await tester.pumpWidget(_insights(FakeNightscoutRepository(), glucose));
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('glucose-sources')), findsOneWidget);
      expect(find.text('Imported · not live'), findsOneWidget);
      expect(find.textContaining('Last import:'), findsOneWidget);
      expect(find.text('Time zone: Asia/Riyadh'), findsOneWidget);
      expect(find.byType(GlucoseChart), findsOneWidget);
      expect(find.text('Data from: CareLink CSV import'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('glucose-history-imported-note')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('glucose-history-meter-note')),
        findsOneWidget,
      );
      for (final word in ['Current', 'Live', 'live now']) {
        expect(find.text(word), findsNothing, reason: word);
      }
      // First the "now" window (empty), then the window ending at the data.
      expect(glucose.windows, hasLength(2));
      expect(glucose.windows.last.$2, dataTo.add(const Duration(minutes: 1)));
      // Later is possible (towards now), earlier too (data starts a month before).
      final later = tester.widget<IconButton>(
        find.byKey(const ValueKey('glucose-history-later')),
      );
      final earlier = tester.widget<IconButton>(
        find.byKey(const ValueKey('glucose-history-earlier')),
      );
      expect(later.onPressed, isNotNull);
      expect(earlier.onPressed, isNotNull);

      await tester.tap(find.byKey(const ValueKey('glucose-history-earlier')));
      await tester.pumpAndSettle();
      expect(
        glucose.windows.last.$2,
        dataTo
            .add(const Duration(minutes: 1))
            .subtract(const Duration(hours: 24)),
      );
    });

    testWidgets('stored Nightscout data stays visible after a disconnect', (
      tester,
    ) async {
      await _surface(tester);
      final glucose = FakeGlucoseDataRepository(
        sourcesJson: {
          'sources': [
            {
              'provider': 'NIGHTSCOUT',
              'sourceId': 'site-1',
              'kind': 'SYNC',
              'readings': {
                'coverageFrom': '2026-12-01T08:00:00Z',
                'coverageTo': '2026-12-01T09:00:00Z',
                'lastSuccessAt': '2026-12-01T09:00:10Z',
              },
            },
          ],
        },
        readings: [
          for (var i = 0; i < 12; i++)
            (
              DateTime.utc(2026, 12, 1, 9).subtract(Duration(minutes: 5 * i)),
              120.0,
              'NIGHTSCOUT',
            ),
        ],
        dataFrom: DateTime.utc(2026, 12, 1, 8),
        dataTo: DateTime.utc(2026, 12, 1, 9),
      );
      await tester.pumpWidget(
        _insights(
          FakeNightscoutRepository(
            statusJson: {
              'state': 'DISCONNECTED',
              'siteHost': 'demo.nightscoutpro.com',
            },
          ),
          glucose,
        ),
      );
      await tester.pumpAndSettle();

      expect(find.byType(GlucoseChart), findsOneWidget);
      expect(find.text('Data from: Nightscout'), findsOneWidget);
      // The last stored value is shown as stored, never as live.
      expect(
        find.byKey(const ValueKey('glucose-overview-latest-stored')),
        findsOneWidget,
      );
      expect(find.text('120 mg/dL'), findsOneWidget);

      await tester.pumpWidget(
        _insights(
          FakeNightscoutRepository(
            statusJson: {
              'state': 'DISCONNECTED',
              'siteHost': 'demo.nightscoutpro.com',
            },
          ),
          glucose,
          page: const GlucoseDataSourcesPage(),
        ),
      );
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('nightscout-connect-form')),
        findsOneWidget,
      );
    });

    testWidgets('the import option opens the import screen', (tester) async {
      await _surface(tester);
      final router = GoRouter(
        initialLocation: AppRoutes.devicesGlucoseInsightsSources,
        routes: [
          GoRoute(
            path: AppRoutes.devicesGlucoseInsightsSources,
            builder: (_, _) => const GlucoseDataSourcesPage(),
          ),
          GoRoute(
            path: AppRoutes.devicesGlucoseInsightsImport,
            builder: (_, _) => const CareLinkImportPage(),
          ),
          GoRoute(
            path: AppRoutes.devicesGlucoseInsightsCareLinkGuide,
            builder: (_, _) => const CareLinkExportGuidePage(),
          ),
        ],
      );
      await tester.pumpWidget(
        _scope(
          FakeNightscoutRepository(),
          FakeGlucoseDataRepository(),
          MaterialApp.router(
            routerConfig: router,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
          ),
        ),
      );
      await tester.pumpAndSettle();
      await tester.ensureVisible(
        find.byKey(const ValueKey('carelink-guide-open')),
      );
      await tester.tap(find.byKey(const ValueKey('carelink-guide-open')));
      await tester.pumpAndSettle();
      expect(find.byType(CareLinkExportGuidePage), findsOneWidget);
      router.pop();
      await tester.pumpAndSettle();
      await tester.ensureVisible(
        find.byKey(const ValueKey('carelink-import-open')),
      );
      await tester.tap(find.byKey(const ValueKey('carelink-import-open')));
      await tester.pumpAndSettle();
      expect(find.byType(CareLinkImportPage), findsOneWidget);
    });
  });

  group('import screen', () {
    testWidgets(
      'needs a file and a confirmed time zone, then shows the summary',
      (tester) async {
        await _surface(tester);
        final glucose = FakeGlucoseDataRepository();
        final picker = FakeCareLinkFilePicker(
          syntheticCsv(name: 'Synthetic Person.csv', size: 120),
        );
        await tester.pumpWidget(
          _importPage(glucose, picker, offset: const Duration(hours: 3)),
        );
        await tester.pumpAndSettle();

        expect(_submit(tester).onPressed, isNull);
        await tester.tap(find.byKey(const ValueKey('carelink-choose-file')));
        await tester.pumpAndSettle();
        expect(
          find.text('Selected file: Synthetic Person.csv'),
          findsOneWidget,
        );
        // Suggested from the phone's offset, but not yet confirmed.
        expect(find.text('Asia/Riyadh'), findsOneWidget);
        expect(_submit(tester).onPressed, isNull);

        await tester.tap(
          find.byKey(const ValueKey('carelink-time-zone-confirm')),
        );
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('carelink-import-submit')));
        await tester.pumpAndSettle();

        expect(glucose.imports, [(120, 'Asia/Riyadh', false)]);
        expect(
          find.byKey(const ValueKey('carelink-outcome-succeeded')),
          findsOneWidget,
        );
        expect(find.text('New records: 8850'), findsOneWidget);
        expect(
          find.text(
            'Rows not imported (basal, alerts, daily totals and similar): 120',
          ),
          findsOneWidget,
        );
        expect(find.text('Time zone used: Asia/Riyadh'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('carelink-insulin-incomplete')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('carelink-view-insights')),
          findsOneWidget,
        );
      },
    );

    testWidgets('the earlier import zone is suggested before the phone zone', (
      tester,
    ) async {
      await _surface(tester);
      final glucose = FakeGlucoseDataRepository(
        sourcesJson: {
          'sources': [
            {...csvSourceJson(), 'timeZone': 'Europe/London'},
          ],
        },
      );
      await tester.pumpWidget(
        _importPage(
          glucose,
          FakeCareLinkFilePicker(syntheticCsv()),
          offset: const Duration(hours: 3),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Europe/London'), findsOneWidget);
    });

    testWidgets('a repeated import says nothing new was added', (tester) async {
      await _surface(tester);
      final glucose = FakeGlucoseDataRepository(
        importResults: [
          importJson(result: 'ALREADY_IMPORTED', accepted: 0, duplicate: 8850),
        ],
      );
      await _pickConfirmAndImport(tester, glucose);

      expect(
        find.text('This export was already imported. Nothing new was added.'),
        findsOneWidget,
      );
      expect(find.text('Already imported: 8850'), findsOneWidget);
    });

    testWidgets(
      'a partial failure is never shown as success and can be retried',
      (tester) async {
        await _surface(tester);
        final partial = importJson(
          result: 'PARTIAL_FAILURE',
          accepted: 8500,
          failed: 350,
        );
        final glucose = FakeGlucoseDataRepository(
          importResults: [
            GlucoseDataException(
              GlucoseDataErrorKind.storageFailure,
              partial: _result(partial),
            ),
            importJson(accepted: 350, duplicate: 8500),
          ],
        );
        await _pickConfirmAndImport(tester, glucose);

        expect(
          find.byKey(const ValueKey('carelink-outcome-partialFailure')),
          findsOneWidget,
        );
        expect(find.text('Not saved: 350'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('carelink-view-insights')),
          findsNothing,
        );
        await tester.ensureVisible(
          find.byKey(const ValueKey('carelink-retry')),
        );
        await tester.tap(find.byKey(const ValueKey('carelink-retry')));
        await tester.pumpAndSettle();

        expect(glucose.imports, hasLength(2));
        expect(
          find.byKey(const ValueKey('carelink-outcome-succeeded')),
          findsOneWidget,
        );
      },
    );

    testWidgets(
      'a different time zone than earlier imports needs confirmation',
      (tester) async {
        await _surface(tester);
        final glucose = FakeGlucoseDataRepository(
          importResults: [
            const GlucoseDataException(
              GlucoseDataErrorKind.timezoneMismatch,
              previousTimeZone: 'Europe/London',
            ),
            importJson(),
          ],
        );
        await _pickConfirmAndImport(tester, glucose);

        expect(
          find.byKey(const ValueKey('carelink-zone-mismatch-dialog')),
          findsOneWidget,
        );
        expect(find.textContaining('Europe/London'), findsWidgets);
        await tester.tap(
          find.byKey(const ValueKey('carelink-zone-mismatch-confirm')),
        );
        await tester.pumpAndSettle();

        expect(glucose.imports.map((i) => i.$3), [false, true]);
        expect(
          find.byKey(const ValueKey('carelink-outcome-succeeded')),
          findsOneWidget,
        );
      },
    );

    testWidgets('files and backend errors are explained without guessing', (
      tester,
    ) async {
      await _surface(tester);
      final picker = FakeCareLinkFilePicker(syntheticCsv(name: 'export.xlsx'));
      final glucose = FakeGlucoseDataRepository(
        importResults: [
          const GlucoseDataException(GlucoseDataErrorKind.notACareLinkExport),
        ],
      );
      await tester.pumpWidget(_importPage(glucose, picker));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('carelink-choose-file')));
      await tester.pumpAndSettle();
      expect(
        find.textContaining(
          "Archives, spreadsheets and PDFs can't be imported",
        ),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('carelink-selected-file')),
        findsNothing,
      );

      picker.file = syntheticCsv(size: 6 * 1024 * 1024);
      await tester.tap(find.byKey(const ValueKey('carelink-choose-file')));
      await tester.pumpAndSettle();
      expect(
        find.text('This file is larger than 5 MB. Export a shorter period.'),
        findsOneWidget,
      );

      picker.file = syntheticCsv();
      await tester.tap(find.byKey(const ValueKey('carelink-choose-file')));
      await tester.pumpAndSettle();
      await _chooseZoneAndConfirm(tester);
      await tester.tap(find.byKey(const ValueKey('carelink-import-submit')));
      await tester.pumpAndSettle();
      expect(
        find.text(
          "This file doesn't look like a CareLink Personal CSV export.",
        ),
        findsOneWidget,
      );
      expect(glucose.imports, hasLength(1));
    });

    testWidgets('Arabic import screen fits a narrow phone with large text', (
      tester,
    ) async {
      tester.view.physicalSize = const Size(320, 2400);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      final glucose = FakeGlucoseDataRepository();
      await tester.pumpWidget(
        _importPage(
          glucose,
          FakeCareLinkFilePicker(syntheticCsv()),
          locale: const Locale('ar'),
          textScale: 1.3,
          offset: const Duration(hours: 3),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('carelink-choose-file')));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('carelink-time-zone-confirm')),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('carelink-import-submit')));
      await tester.pumpAndSettle();

      expect(tester.takeException(), isNull);
      expect(find.text('اكتمل الاستيراد.'), findsOneWidget);
    });
  });

  group('export guide', () {
    testWidgets(
      'four steps, no invented screenshots, CareLink opens externally',
      (tester) async {
        await _surface(tester);
        final opened = <Uri>[];
        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              nightscoutLinkLauncherProvider.overrideWith(
                (ref) => (uri) async {
                  opened.add(uri);
                  return true;
                },
              ),
            ],
            child: MaterialApp(
              localizationsDelegates: AppLocalizations.localizationsDelegates,
              supportedLocales: AppLocalizations.supportedLocales,
              home: const CareLinkExportGuidePage(),
            ),
          ),
        );
        await tester.pumpAndSettle();

        for (var step = 1; step <= 4; step++) {
          expect(
            find.byKey(ValueKey('carelink-guide-step-$step')),
            findsOneWidget,
          );
        }
        expect(find.byType(Image), findsNothing);
        expect(find.textContaining('Dexcom'), findsNothing);
        await tester.tap(
          find.byKey(const ValueKey('carelink-guide-open-carelink')),
        );
        await tester.pumpAndSettle();
        expect(opened, [
          Uri.parse('https://www.medtronic-diabetes.com/en-MENA/carelink'),
        ]);
      },
    );

    test('the time-zone suggestion never guesses beyond what it knows', () {
      expect(
        suggestedCareLinkTimeZone(
          previousImportZone: 'Europe/Paris',
          deviceOffset: Duration.zero,
        ),
        'Europe/Paris',
      );
      expect(
        suggestedCareLinkTimeZone(
          previousImportZone: null,
          deviceOffset: const Duration(hours: 3),
        ),
        'Asia/Riyadh',
      );
      expect(
        suggestedCareLinkTimeZone(
          previousImportZone: null,
          deviceOffset: const Duration(hours: 1),
        ),
        isNull,
      );
    });
  });
}

// ---- helpers ----

CareLinkImportResult _result(Map<String, dynamic> json) =>
    CareLinkImportResult.fromJson(json)!;

AppButton _submit(WidgetTester tester) => tester.widget<AppButton>(
  find.byKey(const ValueKey('carelink-import-submit')),
);

Future<void> _chooseZoneAndConfirm(WidgetTester tester) async {
  await tester.tap(find.byKey(const ValueKey('carelink-time-zone')));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Asia/Riyadh').last);
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const ValueKey('carelink-time-zone-confirm')));
  await tester.pumpAndSettle();
}

Future<void> _pickConfirmAndImport(
  WidgetTester tester,
  FakeGlucoseDataRepository glucose,
) async {
  await tester.pumpWidget(
    _importPage(glucose, FakeCareLinkFilePicker(syntheticCsv())),
  );
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const ValueKey('carelink-choose-file')));
  await tester.pumpAndSettle();
  await _chooseZoneAndConfirm(tester);
  await tester.tap(find.byKey(const ValueKey('carelink-import-submit')));
  await tester.pumpAndSettle();
}

Future<void> _surface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _scope(
  FakeNightscoutRepository nightscout,
  FakeGlucoseDataRepository glucose,
  Widget child, {
  FakeCareLinkFilePicker? picker,
  Duration offset = Duration.zero,
}) {
  return ProviderScope(
    overrides: [
      nightscoutRepositoryProvider.overrideWith((ref) => nightscout),
      glucoseDataRepositoryProvider.overrideWith((ref) => glucose),
      if (picker != null)
        careLinkFilePickerProvider.overrideWith((ref) => picker),
      nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
      nightscoutClockProvider.overrideWith(
        (ref) =>
            () => _now,
      ),
      careLinkDeviceOffsetProvider.overrideWith((ref) => offset),
      devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: child,
  );
}

Widget _insights(
  FakeNightscoutRepository nightscout,
  FakeGlucoseDataRepository glucose, {
  Widget page = const GlucoseInsightsPage(),
}) {
  return _scope(
    nightscout,
    glucose,
    MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: page,
    ),
  );
}

Widget _importPage(
  FakeGlucoseDataRepository glucose,
  FakeCareLinkFilePicker picker, {
  Locale? locale,
  double textScale = 1,
  Duration offset = Duration.zero,
}) {
  return _scope(
    FakeNightscoutRepository(),
    glucose,
    picker: picker,
    offset: offset,
    MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(
          context,
        ).copyWith(textScaler: TextScaler.linear(textScale)),
        child: child!,
      ),
      home: const CareLinkImportPage(),
    ),
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
