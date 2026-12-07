import 'package:flutter/material.dart';
import 'dart:ui' show Tristate;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/features/devices/data/glucose_data_exception.dart';
import 'package:mobile/features/devices/presentation/controllers/glucose_analytics_controller.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_data_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_analytics_section.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../glucose_data_fakes.dart';

// All values are synthetic.
const _csvSources = {
  'sources': [
    {
      'provider': 'CARELINK_CSV',
      'sourceId': 'csv-1',
      'kind': 'IMPORT',
      'timeZone': 'Asia/Riyadh',
      'readings': {
        'coverageFrom': '2026-11-01T00:00:00Z',
        'coverageTo': '2026-11-14T20:55:00Z',
        'lastSuccessAt': '2026-11-15T10:00:00Z',
      },
    },
  ],
};

void main() {
  testWidgets('a representative CSV period shows its source as imported, '
      'metrics, GMI with its note, ranges, patterns and comparison', (
    tester,
  ) async {
    final glucose = FakeGlucoseDataRepository(
      sourcesJson: _csvSources,
      analyticsJson: (days, zone) => syntheticAnalyticsJson(
        days: days,
        timeZone: zone,
        readings: 4000,
        sufficiency: 'REPRESENTATIVE',
        gmi: 7.0026,
        patternStatus: 'DETECTED',
        findings: [
          {
            'kind': 'HIGH',
            'thresholdMgDl': 250.0,
            'blockStartHour': 21,
            'blockEndHour': 24,
            'eligibleDays': 14,
            'affectedDays': 5,
            'episodes': 6,
            'medianEpisodeMinutes': 40.0,
          },
        ],
        comparison: {
          'status': 'COMPARED',
          'deltas': {'meanMgDl': -4.6, 'tirPp': 3.25, 'tbrPp': 0.0},
          'previous': {'coveragePercent': 95.0},
        },
        treatmentSources: [
          {
            'provider': 'CARELINK_CSV',
            'totals': {
              'deliveredBoluses': 40,
              'deliveredBolusUnits': 120.45,
              'carbEntries': 38,
              'carbGrams': 1200.0,
            },
          },
        ],
      ),
    );
    await _pump(tester, glucose);

    // The zone the user confirmed for their import is used.
    expect(glucose.calls, contains('analytics:14:Asia/Riyadh'));
    expect(
      find.byKey(const ValueKey('glucose-analytics-source')),
      findsOneWidget,
    );
    expect(find.textContaining('imported history, not live'), findsOneWidget);
    expect(find.text('Local days and hours in Asia/Riyadh'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('glucose-analytics-representative')),
      findsOneWidget,
    );
    expect(find.text('154 mg/dL'), findsOneWidget);
    expect(find.text('32.5%'), findsOneWidget);
    expect(find.text('7.0%'), findsOneWidget);
    expect(
      find.text(
        'GMI estimates A1C from average sensor glucose. It is not a '
        'laboratory HbA1c result.',
      ),
      findsOneWidget,
    );
    expect(find.text('In range (70–180)'), findsOneWidget);
    expect(find.text('64.3%'), findsOneWidget);
    expect(
      find.text('Highs (above 250) starting 21:00–24:00 on 5 of 14 days'),
      findsOneWidget,
    );
    expect(find.text('Average glucose: −5 mg/dL'), findsOneWidget);
    expect(find.text('Time in range: +3.3 percentage points'), findsOneWidget);
    expect(
      find.text('Time below range: 0.0 percentage points'),
      findsOneWidget,
    );
    expect(
      find.text(
        'CareLink CSV import: 40 boluses, 120.5 U delivered; 38 carbohydrate '
        'entries, 1200 g',
      ),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-not-tdd')),
      findsOneWidget,
    );
    expect(find.textContaining('total daily dose'), findsOneWidget);
  });

  testWidgets('a short period is descriptive: GMI is withheld, never zero', (
    tester,
  ) async {
    final glucose = FakeGlucoseDataRepository(
      sourcesJson: _csvSources,
      analyticsJson: (days, zone) => syntheticAnalyticsJson(
        days: days,
        timeZone: zone,
        readings: 800,
        sufficiency: 'DESCRIPTIVE',
        partial: true,
      ),
    );
    await _pump(tester, glucose);

    expect(
      find.byKey(const ValueKey('glucose-analytics-descriptive')),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('glucose-analytics-gmi')), findsNothing);
    expect(
      find.byKey(const ValueKey('glucose-analytics-gmi-suppressed')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-partial')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-patterns-insufficient')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-no-prior')),
      findsOneWidget,
    );
  });

  testWidgets('choosing 30 days requests 30 days in the same zone', (
    tester,
  ) async {
    final glucose = FakeGlucoseDataRepository(
      sourcesJson: _csvSources,
      analyticsJson: (days, zone) => syntheticAnalyticsJson(
        days: days,
        timeZone: zone,
        readings: 100,
        sufficiency: 'DESCRIPTIVE',
      ),
    );
    await _pump(tester, glucose);

    await tester.tap(find.byKey(const ValueKey('glucose-analytics-days-30')));
    await tester.pumpAndSettle();

    expect(glucose.calls, contains('analytics:30:Asia/Riyadh'));
    // The 30-day segment is now the selected tab.
    final semantics = tester.ensureSemantics();
    await tester.pump();
    expect(
      tester
          .getSemantics(find.byKey(const ValueKey('glucose-analytics-days-30')))
          .flagsCollection
          .isSelected,
      Tristate.isTrue,
    );
    semantics.dispose();
  });

  testWidgets('no readings shows the empty state; a sync source is not '
      'called imported; several sources are explained', (tester) async {
    await _pump(tester, FakeGlucoseDataRepository());
    expect(
      find.byKey(const ValueKey('glucose-analytics-empty')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-metrics')),
      findsNothing,
    );

    final synced = FakeGlucoseDataRepository(
      analyticsJson: (days, zone) => syntheticAnalyticsJson(
        days: days,
        timeZone: zone,
        readings: 500,
        sufficiency: 'DESCRIPTIVE',
        provider: 'NIGHTSCOUT',
        kind: 'SYNC',
        live: true,
        reason: 'MULTIPLE_SOURCES_NOT_COMBINED',
        treatmentSources: [
          for (final provider in ['NIGHTSCOUT', 'CARELINK_CSV'])
            {
              'provider': provider,
              'totals': {
                'deliveredBoluses': 2,
                'deliveredBolusUnits': 4.0,
                'carbEntries': 1,
                'carbGrams': 30.0,
              },
            },
        ],
        treatmentsUnavailable: 'CROSS_SOURCE_TREATMENTS_UNVERIFIED',
        meter: 3,
      ),
    );
    await _pump(tester, synced);
    expect(find.textContaining('imported history'), findsNothing);
    expect(find.textContaining('last synced'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('glucose-analytics-multiple-sources')),
      findsOneWidget,
    );
    expect(
      find.text(
        'Sources are listed separately because their entries are not '
        'confirmed to be the same.',
      ),
      findsOneWidget,
    );
    expect(
      find.text(
        '3 fingerstick meter readings are not part of these sensor figures.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('an unused source with newer data or gap readings is stated, '
      'and the summary can be switched to it', (tester) async {
    final glucose = FakeGlucoseDataRepository(
      sourcesJson: _csvSources,
      analyticsJson: (days, zone) => syntheticAnalyticsJson(
        days: days,
        timeZone: zone,
        readings: 1500,
        sufficiency: 'DESCRIPTIVE',
        reason: 'MULTIPLE_SOURCES_NOT_COMBINED',
        partial: true,
        excluded: [
          {
            'provider': 'NIGHTSCOUT',
            'cgmReadings': 900,
            'readingsInSelectedGaps': 12,
            'readingsAfterSelectedEnd': 48,
          },
        ],
      ),
    );
    await _pump(tester, glucose);

    expect(
      find.text(
        'Nightscout has 48 newer readings after this data ends. They are '
        'not included; choose Nightscout to see them.',
      ),
      findsOneWidget,
    );
    expect(
      find.text(
        'Nightscout has 12 readings during gaps in this data. They are not '
        'included; choose Nightscout to see them.',
      ),
      findsOneWidget,
    );

    await tester.tap(
      find.byKey(const ValueKey('glucose-analytics-source-NIGHTSCOUT')),
    );
    await tester.pumpAndSettle();

    expect(glucose.calls, contains('analytics:14:Asia/Riyadh:NIGHTSCOUT'));
    final chip = tester.widget<AppChoiceChip>(
      find.byKey(const ValueKey('glucose-analytics-source-NIGHTSCOUT')),
    );
    expect(chip.selected, isTrue);
  });

  testWidgets('a single source shows no source chips', (tester) async {
    await _pump(
      tester,
      FakeGlucoseDataRepository(
        sourcesJson: _csvSources,
        analyticsJson: (days, zone) => syntheticAnalyticsJson(
          days: days,
          timeZone: zone,
          readings: 100,
          sufficiency: 'DESCRIPTIVE',
        ),
      ),
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-source-AUTO')),
      findsNothing,
    );
  });

  testWidgets('a failed request says so', (tester) async {
    await _pump(
      tester,
      FakeGlucoseDataRepository(
        analyticsError: const GlucoseDataException(
          GlucoseDataErrorKind.unexpected,
        ),
      ),
    );
    expect(
      find.byKey(const ValueKey('glucose-analytics-failed')),
      findsOneWidget,
    );
  });

  testWidgets('Arabic renders the summary without overflow', (tester) async {
    final glucose = FakeGlucoseDataRepository(
      sourcesJson: _csvSources,
      analyticsJson: (days, zone) => syntheticAnalyticsJson(
        days: days,
        timeZone: zone,
        readings: 4000,
        sufficiency: 'REPRESENTATIVE',
        gmi: 7.0,
      ),
    );
    await _pump(tester, glucose, locale: const Locale('ar'));

    expect(find.text('ملخص الجلوكوز'), findsOneWidget);
    expect(find.text('GMI (تقدير)'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  test('the analytics zone is the import zone, else Riyadh at UTC+3, '
      'else UTC', () {
    expect(
      glucoseAnalyticsZone(
        importZone: 'Africa/Cairo',
        deviceOffset: const Duration(hours: 3),
      ),
      'Africa/Cairo',
    );
    expect(
      glucoseAnalyticsZone(
        importZone: null,
        deviceOffset: const Duration(hours: 3),
      ),
      'Asia/Riyadh',
    );
    expect(
      glucoseAnalyticsZone(importZone: null, deviceOffset: Duration.zero),
      'UTC',
    );
  });
}

Future<void> _pump(
  WidgetTester tester,
  FakeGlucoseDataRepository glucose, {
  Locale? locale,
}) async {
  tester.view.physicalSize = const Size(430, 4000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  await tester.pumpWidget(
    ProviderScope(
      key: UniqueKey(),
      overrides: [
        glucoseDataRepositoryProvider.overrideWithValue(glucose),
        nightscoutUserIdProvider.overrideWithValue('user-a'),
        careLinkDeviceOffsetProvider.overrideWithValue(Duration.zero),
      ],
      child: MaterialApp(
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: const Scaffold(
          body: SingleChildScrollView(child: GlucoseAnalyticsSection()),
        ),
      ),
    ),
  );
  await tester.pumpAndSettle();
}
