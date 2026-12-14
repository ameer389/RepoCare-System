import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/core/widgets/app_trend_chart.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/pages/trend_details_page.dart';
import 'package:mobile/features/trends/presentation/pages/trends_page.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';
import 'package:mobile/features/trends/presentation/trend_presentation.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_chart.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_display_format.dart';
import 'package:mobile/l10n/app_localizations.dart';

final en = lookupAppLocalizations(const Locale('en'));

/// A value inside a "what changed" sentence.
String _sv(String value, String? unit) =>
    bidiLtrRun(bidiValueUnitText(value, unit));
final ar = lookupAppLocalizations(const Locale('ar'));

void main() {
  group('Trends page', () {
    testWidgets('tabs show counts and filter the sections', (tester) async {
      await _pump(tester, _data());
      expect(find.text('All · 10'), findsOneWidget);
      expect(find.text('Lab tests · 8'), findsOneWidget);
      expect(find.text('Wearable · 2'), findsOneWidget);
      expect(find.byKey(const ValueKey('trends-lab-section')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('trends-wearable-section')),
        findsOneWidget,
      );

      await tester.tap(find.text('Wearable · 2'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('trends-lab-section')), findsNothing);
      expect(find.byKey(const ValueKey('trends-highlight')), findsNothing);
      expect(
        find.byKey(const ValueKey('trends-wearable-section')),
        findsOneWidget,
      );

      await tester.tap(find.text('Lab tests · 8'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('trends-lab-section')), findsOneWidget);
      expect(find.byKey(const ValueKey('trends-highlight')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('trends-wearable-section')),
        findsNothing,
      );
    });

    testWidgets('tab bar is hidden when only one group exists', (tester) async {
      await _pump(
        tester,
        _response(biomarkers: _data().biomarkerTrends, sensors: const []),
      );
      expect(find.byKey(const ValueKey('trends-tabs')), findsNothing);
      expect(find.byKey(const ValueKey('trends-lab-section')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('trends-wearable-section')),
        findsNothing,
      );
    });

    testWidgets('header explains the screen once and shows the update time', (
      tester,
    ) async {
      await _pump(tester, _data());
      expect(find.text('Trends'), findsOneWidget);
      expect(
        find.text(
          'See how your lab results and wearable readings change with each '
          'new report and reading.',
        ),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('trends-updated')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('app-page-header-back')),
        findsOneWidget,
      );
    });

    testWidgets('highlight hero: biggest change, sentence, chart, ask bar', (
      tester,
    ) async {
      final data = _data();
      final log = await _pump(tester, data);
      final hero = find.byKey(const ValueKey('trends-highlight'));
      expect(hero, findsOneWidget);
      // LDL rises and its latest result is HIGH; HDL (earlier in the list)
      // falls but its latest result is NORMAL.
      expect(
        find.descendant(of: hero, matching: find.text('LDL Cholesterol')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hero, matching: find.text('Biggest change')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hero, matching: find.text('Rising')),
        findsOneWidget,
      );
      final ldl = data.biomarkerTrends[1];
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('trends-highlight-sentence')),
            )
            .data,
        'From ${_sv('112', 'mg/dL')} to '
        '${_sv('138', 'mg/dL')} over 3 months',
      );
      // Chart: no reference band, first/last tags, last dot in its flag
      // colour, the other dots hollow.
      final chart = tester.widget<AppTrendChart>(
        find.descendant(of: hero, matching: find.byType(AppTrendChart)),
      );
      expect(chart.onDark, isTrue);
      expect(chart.points.last.color, AppColors.high);
      expect(chart.points.last.hollow, isFalse);
      expect(chart.points.take(2).every((p) => p.hollow), isTrue);
      expect(chart.firstValueLabel, bidiValueUnit('112', 'mg/dL'));
      expect(chart.lastValueLabel, bidiValueUnit('138', 'mg/dL'));
      expect(
        find.descendant(
          of: hero,
          matching: find.byKey(TrendChart.firstDateKey),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hero, matching: find.byKey(TrendChart.lastDateKey)),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('trends-highlight-ask')));
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.aiChat);
      final intent = log.lastExtra! as ChatLaunchIntent;
      expect(intent.contextType, 'GENERAL');
      expect(intent.question, trendChatQuestion(ldl, en));
    });

    testWidgets('no hero without a rising or falling lab trend', (
      tester,
    ) async {
      await _pump(
        tester,
        _response(
          biomarkers: [
            _trend(
              'HCT',
              'Hematocrit',
              TrendDirection.unknown,
              _points([44, 43, 44], unit: '%'),
            ),
          ],
        ),
      );
      expect(find.byKey(const ValueKey('trends-highlight')), findsNothing);
    });

    testWidgets('tapping the hero opens trend details', (tester) async {
      await _pump(tester, _data());
      await tester.tap(find.text('Biggest change'));
      await tester.pumpAndSettle();
      expect(find.byType(TrendDetailsPage), findsOneWidget);
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('trend-details-title')))
            .data,
        'LDL Cholesterol',
      );
    });

    testWidgets(
      'wearable cards: localized names, %, sentence, 2-reading note',
      (tester) async {
        await _pump(tester, _data(), locale: const Locale('ar'));
        final heart = find.byKey(const ValueKey('trend-card-sensor:heartRate'));
        final spo2 = find.byKey(const ValueKey('trend-card-sensor:spo2'));
        await tester.ensureVisible(heart);
        expect(
          find.descendant(of: heart, matching: find.text('معدل النبض')),
          findsOneWidget,
        );
        expect(
          find.descendant(of: spo2, matching: find.text('الأكسجين')),
          findsOneWidget,
        );
        expect(find.text('Heart Rate'), findsNothing);
        // Latest value as one LTR run with "%" instead of "percent".
        expect(
          find.descendant(
            of: spo2,
            matching: find.text(bidiValueUnit('97.5', '%')),
          ),
          findsOneWidget,
        );
        expect(find.textContaining('percent'), findsNothing);
        expect(
          find.descendant(
            of: spo2,
            matching: find.text('قراءتان · نحتاج قراءة ثالثة'),
          ),
          findsOneWidget,
        );
        expect(
          find.descendant(of: heart, matching: find.text('3 قراءات')),
          findsOneWidget,
        );
        // Daily averages show at most one decimal.
        expect(
          find.descendant(
            of: heart,
            matching: find.text(bidiValueUnit('75', 'bpm')),
          ),
          findsOneWidget,
        );
        expect(
          tester
              .widget<Text>(
                find.byKey(const ValueKey('trend-sentence-sensor:heartRate')),
              )
              .data,
          'من ${_sv('72.5', 'bpm')} إلى ${_sv('75', 'bpm')} خلال 6 أيام',
        );
        // Brand line; no flags on wearable points, so no flag dot colours.
        final sparkline = tester.widget<AppSparkline>(
          find.descendant(of: heart, matching: find.byType(AppSparkline)),
        );
        expect(sparkline.color, AppColors.brand);
        expect(sparkline.dotColors, isNull);
        expect(
          find.descendant(of: heart, matching: find.text('متقلب')),
          findsOneWidget,
        );
        expect(find.text('آخر 7 أيام'), findsOneWidget);
        expect(tester.takeException(), isNull);
      },
    );

    testWidgets('directions are neutral: a LOW result rising into range has a '
        'brand chip and line; meaning stays in the dots', (tester) async {
      Color? colorOf(Finder text) => tester.widget<Text>(text).style?.color;
      final hgb = _trend(
        'HGB',
        'Hemoglobin',
        TrendDirection.increasing,
        _points(
          [10.9, 14.3, 15, 15],
          unit: 'g/dL',
          flags: ['LOW', 'NORMAL', 'NORMAL', 'NORMAL'],
          dates: [_d(6, 1), _d(7, 1), _d(8, 1), _d(9, 1)],
        ),
      );
      final log = await _pump(tester, _response(biomarkers: [hgb]));
      // Hero pill: the same neutral glass style for every direction.
      final pill = find.byKey(const ValueKey('trends-highlight-direction'));
      expect(
        colorOf(find.descendant(of: pill, matching: find.text('Rising'))),
        Colors.white,
      );
      expect(
        tester
            .widget<AppTrendChart>(
              find.descendant(
                of: find.byKey(const ValueKey('trends-highlight')),
                matching: find.byType(AppTrendChart),
              ),
            )
            .points
            .last
            .color,
        AppColors.normal,
      );
      // Lab row: brand chip, brand line, dots by their own flags.
      final row = find.byKey(const ValueKey('trend-card-biomarker:HGB'));
      await tester.ensureVisible(row);
      expect(
        colorOf(find.descendant(of: row, matching: find.text('Rising'))),
        AppColors.brandDark,
      );
      final sparkline = tester.widget<AppSparkline>(
        find.byKey(const ValueKey('trend-sparkline-biomarker:HGB')),
      );
      expect(sparkline.color, AppColors.brand);
      expect(sparkline.dotColors, [
        AppColors.low,
        AppColors.normal,
        AppColors.normal,
        AppColors.normal,
      ]);
      expect(sparkline.lastDotColor, AppColors.normal);
      expect(log.locations, isEmpty);

      // Details: brand line, dots by flag, legend explains them.
      await _pump(
        tester,
        _response(biomarkers: [hgb]),
        initial: AppRoutes.trendDetails('biomarker:HGB'),
      );
      final chart = tester.widget<AppTrendChart>(
        find.descendant(
          of: find.byKey(const ValueKey('trend-chart-card')),
          matching: find.byType(AppTrendChart),
        ),
      );
      expect(chart.lineColor, AppColors.brand);
      expect(chart.points.first.color, AppColors.low);
      expect(chart.points.last.color, AppColors.normal);
      final legend = find.byKey(TrendChart.legendKey);
      expect(
        find.descendant(of: legend, matching: find.text('Low')),
        findsOneWidget,
      );
      expect(
        colorOf(
          find.descendant(
            of: find.byKey(const ValueKey('trend-details-direction')),
            matching: find.text('Rising'),
          ),
        ),
        AppColors.brandDark,
      );
    });

    testWidgets('lab rows: name, chip, readings, sentence, sparkline, value', (
      tester,
    ) async {
      await _pump(tester, _data());
      final hba1c = find.byKey(const ValueKey('trend-card-biomarker:HBA1C'));
      await tester.ensureVisible(hba1c);
      expect(
        find.descendant(of: hba1c, matching: find.text('HbA1c')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hba1c, matching: find.text('Up and down')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hba1c, matching: find.text('3 readings')),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: hba1c,
          matching: find.text(bidiValueUnit('5.4', '%')),
        ),
        findsOneWidget,
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('trend-sentence-biomarker:HBA1C')),
            )
            .data,
        startsWith('From ${_sv('5.6', '%')} to'),
      );

      AppSparklineMode modeOf(String id) => tester
          .widget<AppSparkline>(find.byKey(ValueKey('trend-sparkline-$id')))
          .effectiveMode;
      expect(modeOf('biomarker:LDL'), AppSparklineMode.line);
      expect(modeOf('biomarker:GLU'), AppSparklineMode.dashed);
      expect(modeOf('biomarker:HCT'), AppSparklineMode.dotsOnly);
      expect(modeOf('biomarker:ALB'), AppSparklineMode.dotsOnly);
      // The latest dot is filled in its flag colour.
      expect(
        tester
            .widget<AppSparkline>(
              find.byKey(const ValueKey('trend-sparkline-biomarker:LDL')),
            )
            .lastDotColor,
        AppColors.high,
      );
      expect(
        tester
            .widget<AppSparkline>(
              find.byKey(const ValueKey('trend-sparkline-biomarker:HCT')),
            )
            .lastDotColor,
        isNull,
      );
      expect(find.text('8 markers'), findsOneWidget);
    });

    testWidgets('one-reading row says so; show more expands the list', (
      tester,
    ) async {
      await _pump(tester, _data());
      expect(
        find.byKey(const ValueKey('trend-card-biomarker:BASO')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('trend-card-biomarker:HGB')),
        findsNothing,
      );
      final more = find.byKey(const ValueKey('trends-show-more'));
      await tester.ensureVisible(more);
      expect(find.text('Show 2 more'), findsOneWidget);
      await tester.tap(more);
      await tester.pumpAndSettle();
      expect(more, findsNothing);
      final baso = find.byKey(const ValueKey('trend-card-biomarker:BASO'));
      expect(baso, findsOneWidget);
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('trend-sentence-biomarker:BASO')),
            )
            .data,
        'One reading so far: ${_sv('1', '%')}',
      );
      expect(
        find.byKey(const ValueKey('trend-card-biomarker:HGB')),
        findsOneWidget,
      );
    });

    testWidgets('unknown directions get one explanation note', (tester) async {
      await _pump(tester, _data());
      final note = find.byKey(const ValueKey('trends-unknown-note'));
      await tester.ensureVisible(note);
      expect(note, findsOneWidget);
      expect(find.text('Not enough readings'), findsWidgets);
      expect(find.text('Direction unavailable'), findsNothing);

      await _pump(
        tester,
        _response(
          biomarkers: [
            _trend(
              'LDL',
              'LDL Cholesterol',
              TrendDirection.increasing,
              _points([1, 2, 3]),
            ),
          ],
        ),
      );
      expect(note, findsNothing);
    });

    testWidgets('a lab row opens its details', (tester) async {
      await _pump(tester, _data());
      final row = find.byKey(const ValueKey('trend-card-biomarker:HCT'));
      await tester.ensureVisible(row);
      await tester.tap(row);
      await tester.pumpAndSettle();
      expect(find.byType(TrendDetailsPage), findsOneWidget);
    });

    testWidgets('Arabic: no English backend paragraphs, no overflow on a '
        'narrow phone, bottom navigation works', (tester) async {
      await _pump(
        tester,
        _data(),
        locale: const Locale('ar'),
        surface: const Size(320, 2600),
      );
      expect(find.textContaining('across the available results'), findsNothing);
      expect(find.text('الكل · 10'), findsOneWidget);
      expect(find.text('أبرز تغيّر'), findsOneWidget);
      expect(find.text('يرتفع'), findsWidgets);
      expect(find.text('LDL Cholesterol'), findsWidgets);
      expect(tester.takeException(), isNull);
      await tester.tap(find.text('الرئيسية'));
      await tester.pumpAndSettle();
      expect(find.text('route:${AppRoutes.dashboard}'), findsOneWidget);
    });

    testWidgets('empty: localized empty state with an upload action', (
      tester,
    ) async {
      final log = await _pump(tester, _response(), locale: const Locale('ar'));
      expect(find.text('لا توجد اتجاهات بعد'), findsOneWidget);
      expect(find.byType(AppTrendChart), findsNothing);
      await tester.tap(find.text('رفع تقرير'));
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.reportsUpload);
    });

    testWidgets('loading skeleton, error and retry', (tester) async {
      final repository = _Repo.failing(_data());
      await _pump(tester, _data(), repository: repository, settle: false);
      await tester.pump();
      expect(find.byKey(const ValueKey('trends-skeleton')), findsOneWidget);
      repository.pending!.completeError(StateError('offline'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('trends-error')), findsOneWidget);
      expect(find.text('Unable to load trends'), findsOneWidget);
      await tester.tap(find.text('Retry'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('trends-highlight')), findsOneWidget);
      expect(repository.calls, 2);
    });

    testWidgets('refreshes on return and app resume, not while covered', (
      tester,
    ) async {
      final repository = _Repo(_data());
      await _pump(tester, repository.data, repository: repository);
      expect(repository.calls, 1);
      await tester.tap(find.text('Biggest change'));
      await tester.pumpAndSettle();
      expect(repository.calls, 1);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
      await tester.pump();
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
      await tester.pumpAndSettle();
      expect(repository.calls, 2);
      GoRouter.of(
        tester.element(find.byType(TrendDetailsPage)),
      ).push(AppRoutes.reportDetails('rep_1'));
      await tester.pumpAndSettle();
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
      await tester.pump();
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
      await tester.pumpAndSettle();
      expect(repository.calls, 2);
      GoRouter.of(tester.element(find.text('route:/reports/rep_1'))).pop();
      await tester.pumpAndSettle();
      expect(repository.calls, 3);
      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      expect(find.byType(TrendsPage), findsOneWidget);
      expect(repository.calls, 4);
      await tester.drag(
        find.byKey(const ValueKey('trends-list')),
        // Past the refresh threshold (a quarter of this tall viewport).
        const Offset(0, 1200),
      );
      await tester.pumpAndSettle();
      expect(repository.calls, 5);
    });
  });

  group('Trend details', () {
    testWidgets('summary: big value, plain direction, sentence; English '
        'backend text only in English', (tester) async {
      await _pump(
        tester,
        _data(),
        initial: AppRoutes.trendDetails('biomarker:LDL'),
      );
      final summary = find.byKey(const ValueKey('trend-summary'));
      expect(
        find.descendant(
          of: summary,
          matching: find.text(bidiValueUnit('138', 'mg/dL')),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(of: summary, matching: find.text('Rising')),
        findsOneWidget,
      );
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('trend-change-sentence')))
            .data,
        'From ${_sv('112', 'mg/dL')} to '
        '${_sv('138', 'mg/dL')} over 3 months',
      );
      expect(
        find.text('LDL values increased across the available results.'),
        findsOneWidget,
      );
      expect(
        tester
            .widget<AppPageHeader>(find.byType(AppPageHeader))
            .titleTextDirection,
        TextDirection.ltr,
      );

      await _pump(
        tester,
        _data(),
        locale: const Locale('ar'),
        initial: AppRoutes.trendDetails('biomarker:LDL'),
      );
      expect(find.textContaining('across the available results'), findsNothing);
      expect(find.byKey(const ValueKey('trend-backend-summary')), findsNothing);
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('trend-change-sentence')))
            .data,
        'من ${_sv('112', 'mg/dL')} إلى '
        '${_sv('138', 'mg/dL')} خلال 3 أشهر',
      );
      expect(find.text('يرتفع'), findsOneWidget);
    });

    testWidgets('Arabic sensor details: localized title and dates', (
      tester,
    ) async {
      await _pump(
        tester,
        _data(),
        locale: const Locale('ar'),
        initial: AppRoutes.trendDetails('sensor:spo2'),
      );
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('trend-details-title')))
            .data,
        'الأكسجين',
      );
      expect(
        tester
            .widget<AppPageHeader>(find.byType(AppPageHeader))
            .titleTextDirection,
        isNull,
      );
      final first = tester.widget<Text>(find.byKey(TrendChart.firstDateKey));
      final last = tester.widget<Text>(find.byKey(TrendChart.lastDateKey));
      expect(first.data, trendDate(DateTime(2026, 12, 2), 'ar'));
      expect(last.data, trendDate(DateTime(2026, 12, 3), 'ar'));
      expect(last.data, contains('ديسمبر'));
      expect(find.textContaining('2026/12'), findsNothing);
      expect(
        tester.getCenter(find.byKey(TrendChart.firstDateKey)).dx,
        lessThan(tester.getCenter(find.byKey(TrendChart.lastDateKey)).dx),
      );
      expect(tester.takeException(), isNull);
    });

    testWidgets('chart: tags, legend only for several flag colours, point '
        'selection tooltip', (tester) async {
      await _pump(
        tester,
        _data(),
        initial: AppRoutes.trendDetails('biomarker:LDL'),
      );
      final card = find.byKey(const ValueKey('trend-chart-card'));
      expect(
        find.descendant(
          of: card,
          matching: find.byKey(AppTrendChart.firstValueKey),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: card,
          matching: find.byKey(AppTrendChart.lastValueKey),
        ),
        findsOneWidget,
      );
      // NORMAL and HIGH points → legend with both.
      final legend = find.byKey(TrendChart.legendKey);
      expect(legend, findsOneWidget);
      expect(
        find.descendant(of: legend, matching: find.text('Within range')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: legend, matching: find.text('High')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: legend, matching: find.text('Low')),
        findsNothing,
      );
      final chart = tester.widget<AppTrendChart>(
        find.descendant(of: card, matching: find.byType(AppTrendChart)),
      );
      expect(chart.points.first.color, AppColors.normal);
      expect(chart.points.last.color, AppColors.high);

      final paint = tester.getRect(
        find.descendant(of: card, matching: find.byKey(AppTrendChart.paintKey)),
      );
      await tester.tapAt(Offset(paint.right - 4, paint.center.dy));
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<Text>(
              find.descendant(
                of: find.byKey(AppTrendChart.tooltipKey),
                matching: find.byType(Text),
              ),
            )
            .data,
        '${bidiValueUnit('138', 'mg/dL')} · '
        '${trendDate(DateTime(2026, 11, 20), 'en', withYear: true)}',
      );

      // All points without flag colours → no legend.
      await _pump(
        tester,
        _data(),
        initial: AppRoutes.trendDetails('biomarker:HBA1C'),
      );
      expect(find.byKey(TrendChart.legendKey), findsNothing);
    });

    testWidgets('history: newest first, grouped by month, report rows open '
        'the report', (tester) async {
      final log = await _pump(
        tester,
        _data(),
        initial: AppRoutes.trendDetails('biomarker:LDL'),
      );
      final history = find.byKey(const ValueKey('trend-history'));
      await tester.ensureVisible(history);
      expect(find.text('November 2026'), findsOneWidget);
      expect(find.text('October 2026'), findsOneWidget);
      expect(find.text('August 2026'), findsOneWidget);
      expect(
        tester.getTopLeft(find.text('November 2026')).dy,
        lessThan(tester.getTopLeft(find.text('August 2026')).dy),
      );
      final newest = find.byKey(const ValueKey('trend-history-row-2'));
      expect(
        find.descendant(of: newest, matching: find.text('High')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: newest, matching: find.text('From a lab report')),
        findsOneWidget,
      );
      final normalRow = find.byKey(const ValueKey('trend-history-row-0'));
      expect(
        find.descendant(of: normalRow, matching: find.text('Normal')),
        findsNothing,
      );
      await tester.ensureVisible(newest);
      await tester.tap(newest);
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.reportDetails('rep_3'));
    });

    testWidgets('wearable history rows are not tappable', (tester) async {
      final log = await _pump(
        tester,
        _data(),
        initial: AppRoutes.trendDetails('sensor:heartRate'),
      );
      final row = find.byKey(const ValueKey('trend-history-row-0'));
      await tester.ensureVisible(row);
      expect(
        find.descendant(of: row, matching: find.text('From your wearable')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: row, matching: find.byType(InkWell)),
        findsNothing,
      );
      await tester.tap(row);
      await tester.pumpAndSettle();
      expect(log.locations, isEmpty);
    });

    testWidgets('ask bar opens chat with the trend question', (tester) async {
      final log = await _pump(
        tester,
        _data(),
        initial: AppRoutes.trendDetails('biomarker:LDL'),
      );
      final ask = find.byKey(const ValueKey('trend-details-ask'));
      await tester.ensureVisible(ask);
      await tester.tap(ask);
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.aiChat);
      final intent = log.lastExtra! as ChatLaunchIntent;
      expect(intent.contextType, 'GENERAL');
      expect(
        intent.question,
        'What does my ${bidiIsolate('LDL Cholesterol')} trend mean?',
      );
    });

    testWidgets('missing trend shows the empty state', (tester) async {
      await _pump(tester, _data(), initial: AppRoutes.trendDetails('nope'));
      expect(find.text('Trend no longer available'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('trend-details-missing')),
        findsOneWidget,
      );
    });
  });

  group('Session cache', () {
    testWidgets('reopened: cached trends at once (no skeleton), refreshed in '
        'the background; a failed refresh keeps them', (tester) async {
      final repository = _Repo(_data());
      await _pump(tester, repository.data, repository: repository);
      expect(repository.calls, 1);
      final router = GoRouter.of(tester.element(find.byType(TrendsPage)));

      router.go(AppRoutes.dashboard);
      await tester.pumpAndSettle();
      expect(find.byType(TrendsPage), findsNothing);

      final refresh = Completer<GetTrendsResponse>();
      repository.next = refresh;
      router.go(AppRoutes.trends);
      await tester.pump();
      // First frame (the page is still entering, so offstage).
      expect(
        find.byKey(const ValueKey('trends-skeleton'), skipOffstage: false),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('trends-highlight'), skipOffstage: false),
        findsOneWidget,
      );
      await tester.pump();
      expect(repository.calls, 2);

      refresh.completeError(StateError('offline'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('trends-skeleton')), findsNothing);
      expect(find.byKey(const ValueKey('trends-error')), findsNothing);
      expect(find.byKey(const ValueKey('trends-highlight')), findsOneWidget);
    });
  });
}

// ---- Fixtures ----

DateTime _d(int month, int day) => DateTime(2026, month, day);

List<TrendPoint> _points(
  List<double> values, {
  String? unit = 'mg/dL',
  List<String?>? flags,
  List<DateTime>? dates,
  String source = 'MEDICAL_REPORT',
}) => [
  for (var i = 0; i < values.length; i++)
    TrendPoint(
      value: values[i],
      unit: unit,
      recordedDate: dates?[i] ?? _d(8 + i, 20),
      sourceType: source,
      sourceId: source == 'MEDICAL_REPORT' ? 'rep_${i + 1}' : null,
      flag: flags?[i],
      quality: null,
    ),
];

Trend _trend(
  String code,
  String name,
  TrendDirection direction,
  List<TrendPoint> points, {
  String category = 'BIOMARKER',
}) => Trend(
  trendId: '${category == 'SENSOR' ? 'sensor' : 'biomarker'}:$code',
  category: category,
  name: name,
  code: code,
  unit: points.isEmpty ? null : points.first.unit,
  direction: direction,
  points: points,
  summary: TrendSummary(
    title: '$name history',
    message: '$name values increased across the available results.',
  ),
);

GetTrendsResponse _response({
  List<Trend> biomarkers = const [],
  List<Trend> sensors = const [],
}) => GetTrendsResponse(
  biomarkerTrends: biomarkers,
  sensorTrends: sensors,
  healthScoreTrend: null,
  generatedAt: DateTime(2026, 12, 4, 9),
);

/// Real-looking data: 8 lab trends (one per sparkline case) and 2 wearable
/// trends from the last week.
GetTrendsResponse _data() => _response(
  biomarkers: [
    _trend(
      'HDL',
      'HDL Cholesterol',
      TrendDirection.decreasing,
      _points([48, 45, 41], flags: ['NORMAL', 'NORMAL', 'NORMAL']),
    ),
    Trend(
      trendId: 'biomarker:LDL',
      category: 'BIOMARKER',
      name: 'LDL Cholesterol',
      code: 'LDL',
      unit: 'mg/dL',
      direction: TrendDirection.increasing,
      points: _points(
        [112, 125, 138],
        flags: ['NORMAL', 'NORMAL', 'HIGH'],
        dates: [_d(8, 20), _d(10, 1), _d(11, 20)],
      ),
      summary: const TrendSummary(
        title: 'LDL Cholesterol history',
        message: 'LDL values increased across the available results.',
      ),
    ),
    _trend(
      'HBA1C',
      'HbA1c',
      TrendDirection.fluctuating,
      _points([5.6, 5.2, 5.4], unit: '%'),
    ),
    _trend(
      'GLU',
      'Glucose',
      TrendDirection.stable,
      _points([92, 94], flags: ['NORMAL', 'NORMAL']),
    ),
    _trend(
      'HCT',
      'Hematocrit',
      TrendDirection.unknown,
      _points([44, 43, 44], unit: 'percent'),
    ),
    _trend(
      'ALB',
      'Albumin',
      TrendDirection.unknown,
      _points([4.1, 4.3], unit: 'g/dL'),
    ),
    _trend(
      'BASO',
      'Basophils',
      TrendDirection.unknown,
      _points([1], unit: '%'),
    ),
    _trend(
      'HGB',
      'Hemoglobin',
      TrendDirection.stable,
      _points([14.1, 14.0, 14.2], unit: 'g/dL'),
    ),
  ],
  sensors: [
    _trend(
      'heartRate',
      'Heart Rate',
      TrendDirection.fluctuating,
      _points(
        [72.458333, 78, 75],
        unit: 'bpm',
        dates: [_d(11, 28), _d(12, 1), _d(12, 4)],
        source: 'SENSOR_READING',
      ),
      category: 'SENSOR',
    ),
    _trend(
      'spo2',
      'Blood Oxygen (SpO2)',
      TrendDirection.unknown,
      _points(
        [97, 97.5],
        unit: 'percent',
        dates: [_d(12, 2), _d(12, 3)],
        source: 'SENSOR_READING',
      ),
      category: 'SENSOR',
    ),
  ],
);

// ---- Harness ----

class _NavLog {
  final List<String> locations = [];
  Object? lastExtra;
  String? get last => locations.isEmpty ? null : locations.last;
}

Future<_NavLog> _pump(
  WidgetTester tester,
  GetTrendsResponse data, {
  Locale locale = const Locale('en'),
  _Repo? repository,
  String initial = AppRoutes.trends,
  Size surface = const Size(420, 2600),
  bool settle = true,
}) async {
  tester.view.physicalSize = surface;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final log = _NavLog();
  Widget stub(GoRouterState state) {
    log.locations.add(state.uri.toString());
    log.lastExtra = state.extra;
    return Scaffold(body: Text('route:${state.uri}'));
  }

  final router = GoRouter(
    initialLocation: initial,
    observers: [appRouteObserver],
    routes: [
      GoRoute(path: AppRoutes.trends, builder: (_, _) => const TrendsPage()),
      GoRoute(
        path: AppRoutes.trendDetailsPath,
        builder: (_, state) =>
            TrendDetailsPage(trendId: state.pathParameters['trendId']!),
      ),
      for (final path in [
        AppRoutes.dashboard,
        AppRoutes.reportDetailsPath,
        AppRoutes.reportsUpload,
        AppRoutes.aiChat,
      ])
        GoRoute(path: path, builder: (_, state) => stub(state)),
    ],
  );
  addTearDown(router.dispose);

  // A fresh scope per pump, so repeated pumps in one test start clean.
  await tester.pumpWidget(const SizedBox.shrink());
  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        trendsUserIdProvider.overrideWith((ref) => 'test-user'),
        trendsRepositoryProvider.overrideWithValue(repository ?? _Repo(data)),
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
  return log;
}

class _Repo implements TrendsRepository {
  _Repo(this.data) : _failFirst = false;
  _Repo.failing(this.data) : _failFirst = true;

  final GetTrendsResponse data;
  final bool _failFirst;
  Completer<GetTrendsResponse>? pending;

  /// When set, the next request waits for it.
  Completer<GetTrendsResponse>? next;
  int calls = 0;

  @override
  Future<GetTrendsResponse> getTrends() {
    calls++;
    final waiting = next;
    if (waiting != null) {
      next = null;
      return waiting.future;
    }
    if (_failFirst && calls == 1) {
      pending = Completer<GetTrendsResponse>();
      return pending!.future;
    }
    return Future.value(data);
  }
}
