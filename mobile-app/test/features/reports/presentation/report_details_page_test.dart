import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_radius.dart';
import 'package:mobile/core/theme/app_text_styles.dart';
import 'package:mobile/core/widgets/app_hero_card.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_range_bar.dart';
import 'package:mobile/core/widgets/app_segmented_tabs.dart';
import 'package:mobile/core/widgets/app_skeleton.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/app_status_donut.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/presentation/pages/report_details_page.dart';
import 'package:mobile/features/reports/presentation/pages/reports_page.dart';
import 'package:mobile/features/reports/presentation/widgets/report_details/out_of_range_result_card.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

import '../../../core/widgets/widget_test_harness.dart';
import 'report_details_test_support.dart';

final _en = AppLocalizationsEn();
final _ar = AppLocalizationsAr();

/// Lipids + glucose report: 3 out of range (TG high with a range bar, HDL
/// low with a GTE reference, GLU high with a `>` comparator), 2 normal, one
/// without a flag and one placeholder without a value.
GetMedicalReportResponse _mixedReport({String status = 'COMPLETED'}) {
  return completedReport(
    status: status,
    reportType: 'MIXED',
    detectedReportTypes: const ['LIPID_PROFILE', 'BLOOD_GLUCOSE'],
    biomarkers: [
      biomarkerJson(
        code: 'TG',
        displayName: 'Triglycerides',
        panelType: 'LIPID_PROFILE',
        value: 315,
        unit: 'mg/dL',
        referenceMin: 0,
        referenceMax: 150,
        flag: 'HIGH',
        order: 1,
      ),
      biomarkerJson(
        code: 'HDL',
        displayName: 'HDL Cholesterol',
        panelType: 'LIPID_PROFILE',
        value: 22.5,
        unit: 'mg/dL',
        referenceMin: 40,
        referenceMax: null,
        referenceRule: 'GTE',
        flag: 'LOW',
        order: 2,
      ),
      biomarkerJson(
        code: 'LDL',
        displayName: 'LDL Cholesterol',
        panelType: 'LIPID_PROFILE',
        value: 36,
        unit: 'mg/dL',
        referenceMin: null,
        referenceMax: 100,
        referenceRule: 'LT',
        flag: 'NORMAL',
        order: 3,
      ),
      biomarkerJson(
        code: 'HBA1C',
        displayName: 'HbA1c',
        panelType: 'BLOOD_GLUCOSE',
        value: 3.8,
        unit: '%',
        referenceMin: 2.9,
        referenceMax: 4.2,
        flag: 'NORMAL',
        order: 1,
      ),
      biomarkerJson(
        code: 'GLU',
        displayName: 'Glucose',
        panelType: 'BLOOD_GLUCOSE',
        value: 250,
        comparator: 'GT',
        unit: 'mg/dL',
        referenceMin: 70,
        referenceMax: 100,
        flag: 'HIGH',
        order: 2,
      ),
      biomarkerJson(
        code: 'MCH',
        displayName: 'MCH',
        panelType: 'BLOOD_GLUCOSE',
        value: 30,
        unit: 'pg',
        referenceMin: null,
        referenceMax: null,
        referenceRule: 'NONE',
        flag: null,
        order: 3,
      ),
      biomarkerJson(
        code: 'EMPTY',
        displayName: 'Placeholder',
        panelType: 'BLOOD_GLUCOSE',
        value: null,
        comparator: null,
        flag: null,
        order: 4,
      ),
    ],
  );
}

ReportInsightResponse _mixedInsight({String language = 'en'}) {
  return insightResponse(
    language: language,
    explanations: [
      explanationJson(
        'TG',
        flag: 'HIGH',
        about: 'About TG.',
        meaning: 'TG meaning.',
      ),
      explanationJson(
        'HDL',
        flag: 'LOW',
        about: 'About HDL.',
        meaning: 'HDL meaning.',
      ),
      explanationJson(
        'LDL',
        flag: 'NORMAL',
        about: 'About LDL.',
        meaning: 'LDL meaning.',
      ),
    ],
    findings: [
      findingJson('GLU', 'Glucose finding.'),
      // Same text as the explanation meaning: never shown twice.
      findingJson('TG', 'TG meaning.'),
    ],
  );
}

Future<void> _pumpMixed(
  WidgetTester tester, {
  Object? insightResult,
  Locale? locale,
}) async {
  await useTallSurface(tester);
  await pumpReportDetails(
    tester,
    report: _mixedReport(),
    insightResult: insightResult ?? _mixedInsight(),
    locale: locale,
  );
}

Finder _card(String code) => find.byKey(ValueKey('biomarker-card-$code'));

Finder _inCard(String code, Finder matching) =>
    find.descendant(of: _card(code), matching: matching);

AppSegmentedTabs _tabs(WidgetTester tester) =>
    tester.widget<AppSegmentedTabs>(find.byType(AppSegmentedTabs));

Future<void> _selectTab(WidgetTester tester, int index) async {
  await tester.tap(find.byKey(ValueKey('app-segment-$index')));
  await tester.pumpAndSettle();
}

void main() {
  group('navigation', () {
    testWidgets('a reports card opens Report Details', (tester) async {
      await useTallSurface(tester);
      final repository = FakeReportsRepository(report: completedReport());
      final router = GoRouter(
        initialLocation: AppRoutes.reports,
        routes: [
          GoRoute(
            path: AppRoutes.reports,
            builder: (_, _) => const ReportsPage(),
          ),
          GoRoute(
            path: AppRoutes.reportDetailsPath,
            builder: (_, state) => ReportDetailsPage(
              reportId: state.pathParameters['reportId'] ?? '',
            ),
          ),
        ],
      );

      await tester.pumpWidget(
        reportsTestApp(repository: repository, router: router),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('report-card-rep-1')));
      await tester.pumpAndSettle();

      expect(find.byType(ReportDetailsPage), findsOneWidget);
      expect(repository.lastReportId, 'rep-1');
      expect(find.text('Report results'), findsOneWidget);
    });

    testWidgets('tapping a card header or a normal row opens the biomarker', (
      tester,
    ) async {
      await useTallSurface(tester);
      final router = reportsTestRouter(
        initialLocation: AppRoutes.reportDetails('rep-1'),
      );
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(
            report: _mixedReport(),
            insightResult: _mixedInsight(),
          ),
          router: router,
        ),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('biomarker-card-header-TG')));
      await tester.pumpAndSettle();
      expect(find.byType(BiomarkerDetailsPage), findsOneWidget);
      expect(
        stripBidi(
          rawText(
            tester,
            find.byKey(const ValueKey('biomarker-details-title')),
          ),
        ),
        'Triglycerides',
      );

      router.pop();
      await tester.pumpAndSettle();
      await _selectTab(tester, 1);
      await tester.tap(_card('HBA1C'));
      await tester.pumpAndSettle();
      expect(
        stripBidi(
          rawText(
            tester,
            find.byKey(const ValueKey('biomarker-details-title')),
          ),
        ),
        'HbA1c',
      );
    });
  });

  group('header', () {
    for (final direction in bothDirections) {
      testWidgets('back points to the start edge and there is no share button '
          '(${direction.name})', (tester) async {
        await useTallSurface(tester);
        await pumpReportDetails(
          tester,
          report: completedReport(),
          locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
        );

        final back = find.byIcon(AppPageHeader.backIcon);
        expect(back, findsOneWidget);
        // Mirrored by Flutter only (matchTextDirection), never swapped too.
        expect(isIconMirrored(tester, back), direction == TextDirection.rtl);
        expect(find.byIcon(Icons.arrow_forward_ios_rounded), findsNothing);

        expect(find.byType(AppHeaderButton), findsOneWidget);
        expect(find.byIcon(Icons.ios_share_rounded), findsNothing);
        expect(find.byTooltip(_en.comingSoon), findsNothing);
        expect(
          find.text(
            direction == TextDirection.rtl ? 'نتائج التقرير' : 'Report results',
          ),
          findsOneWidget,
        );
      });
    }
  });

  group('summary card', () {
    testWidgets('status, date, name, panels, donut and legend', (tester) async {
      await _pumpMixed(tester);

      final chip = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('report-status-chip')),
      );
      expect(chip.tone, AppStatusTone.normal);
      expect(chip.label, 'Completed');

      final date = find.byKey(const ValueKey('report-summary-date'));
      expect(rawText(tester, date), bidiIsolate('Sep 16, 2026'));
      expect(
        rawText(tester, find.byKey(const ValueKey('report-summary-title'))),
        bidiIsolate('Annual Lab Report'),
      );
      expect(
        stripBidi(
          rawText(tester, find.byKey(const ValueKey('report-summary-panels'))),
        ),
        '${_en.lipidProfile} · ${_en.bloodGlucose}',
      );

      // 6 displayed results (the placeholder without a value is not one).
      final donut = tester.widget<AppStatusDonut>(
        find.byKey(const ValueKey('report-summary-donut')),
      );
      expect(donut.total, 6);
      expect(donut.label, 'results');
      expect(donut.segments.map((s) => (s.value, s.color)), [
        (2, AppColors.normal),
        (2, AppColors.high),
        (1, AppColors.low),
      ]);
      final painter =
          tester
                  .widget<CustomPaint>(
                    find.byKey(const ValueKey('app-status-donut-paint')),
                  )
                  .painter!
              as AppStatusDonutPainter;
      // Normal, high, low + the unflagged result as plain track.
      expect(painter.arcs.map((a) => a.color), [
        AppColors.normal,
        AppColors.high,
        AppColors.low,
        AppColors.neutralTint,
      ]);

      for (final (flag, label, count) in [
        ('NORMAL', 'Normal', '2'),
        ('HIGH', 'High', '2'),
        ('LOW', 'Low', '1'),
      ]) {
        final row = find.byKey(ValueKey('report-summary-legend-$flag'));
        expect(find.descendant(of: row, matching: find.text(label)), findsOne);
        expect(find.descendant(of: row, matching: find.text(count)), findsOne);
      }
    });

    testWidgets('legend lists only statuses that occur', (tester) async {
      await useTallSurface(tester);
      await pumpReportDetails(tester, report: completedReport());

      expect(
        find.byKey(const ValueKey('report-summary-legend-NORMAL')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('report-summary-legend-HIGH')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('report-summary-legend-LOW')),
        findsNothing,
      );
    });

    testWidgets('no donut without a completed report with results', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(
          biomarkers: [biomarkerJson(value: null, flag: null)],
        ),
      );
      expect(find.byType(AppStatusDonut), findsNothing);
      expect(find.byType(AppSegmentedTabs), findsNothing);

      await pumpReportDetails(
        tester,
        report: completedReport(status: 'PROCESSING', biomarkers: const []),
        settle: false,
      );
      expect(find.byType(AppStatusDonut), findsNothing);
      expect(
        tester
            .widget<AppStatusChip>(
              find.byKey(const ValueKey('report-status-chip')),
            )
            .tone,
        AppStatusTone.info,
      );
    });
  });

  group('results tabs', () {
    testWidgets('default tab is Out of range when any result is', (
      tester,
    ) async {
      await _pumpMixed(tester);

      expect(_tabs(tester).labels, [
        'Out of range · 3',
        'Normal · 2',
        'All · 6',
      ]);
      expect(_tabs(tester).selectedIndex, 0);
      for (final code in ['TG', 'HDL', 'GLU']) {
        expect(_card(code), findsOneWidget, reason: code);
      }
      for (final code in ['LDL', 'HBA1C', 'MCH', 'EMPTY']) {
        expect(_card(code), findsNothing, reason: code);
      }
      // Grouped under panel headings, in display order.
      expect(
        find.byKey(const ValueKey('report-panel-heading-LIPID_PROFILE')),
        findsOneWidget,
      );
      expect(
        tester.getTopLeft(_card('HDL')).dy,
        lessThan(tester.getTopLeft(_card('GLU')).dy),
      );
    });

    testWidgets('default tab is All when every result is in range', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpReportDetails(tester, report: completedReport());

      expect(_tabs(tester).labels, [
        'Out of range · 0',
        'Normal · 1',
        'All · 1',
      ]);
      expect(_tabs(tester).selectedIndex, 2);
      expect(_card('HGB'), findsOneWidget);

      await _selectTab(tester, 0);
      expect(find.text(_en.reportNoOutOfRangeResults), findsOneWidget);
    });

    testWidgets('switching tabs shows the matching lists', (tester) async {
      await _pumpMixed(tester);

      await _selectTab(tester, 1);
      expect(_tabs(tester).selectedIndex, 1);
      expect(findPlainText('Within range'), findsOneWidget);
      expect(_card('LDL'), findsOneWidget);
      expect(_card('HBA1C'), findsOneWidget);
      expect(_card('TG'), findsNothing);
      expect(_card('MCH'), findsNothing);

      await _selectTab(tester, 2);
      for (final code in ['TG', 'HDL', 'GLU', 'LDL', 'HBA1C', 'MCH']) {
        expect(_card(code), findsOneWidget, reason: code);
      }
      expect(_card('EMPTY'), findsNothing);
      expect(findPlainText('Other results'), findsOneWidget);
      // Out-of-range cards first, then the compact lists.
      final order = ['TG', 'HDL', 'GLU', 'LDL', 'HBA1C', 'MCH'];
      for (var i = 1; i < order.length; i++) {
        expect(
          tester.getTopLeft(_card(order[i - 1])).dy,
          lessThan(tester.getTopLeft(_card(order[i])).dy),
          reason: '${order[i - 1]} before ${order[i]}',
        );
      }

      await _selectTab(tester, 0);
      expect(_card('LDL'), findsNothing);
    });
  });

  group('out-of-range cards', () {
    testWidgets('only the first card starts expanded; expand and hide', (
      tester,
    ) async {
      await _pumpMixed(tester);

      final tgExplanation = find.byKey(
        const ValueKey('insight-explanation-TG'),
      );
      expect(_inCard('TG', tgExplanation), findsOneWidget);
      expect(_inCard('TG', find.text('About TG.')), findsOneWidget);
      expect(_inCard('TG', find.text('TG meaning.')), findsOneWidget);
      expect(_inCard('TG', find.text('About this test')), findsOneWidget);
      expect(
        _inCard('TG', find.text('What your result may mean')),
        findsOneWidget,
      );
      for (final code in ['HDL', 'GLU']) {
        expect(find.byKey(ValueKey('insight-explanation-$code')), findsNothing);
        expect(_inCard(code, find.text('What does it mean?')), findsOneWidget);
      }
      expect(find.byKey(const ValueKey('ask-about-this-button')), findsOne);
      expect(
        tester
            .widget<AnimatedSize>(
              find.descendant(
                of: _card('TG'),
                matching: find.byType(AnimatedSize),
              ),
            )
            .duration,
        const Duration(milliseconds: 200),
      );

      await tester.tap(find.byKey(const ValueKey('biomarker-expand-GLU')));
      await tester.pumpAndSettle();
      // The finding is the "what it may mean" text when there is no
      // explanation for the result.
      expect(
        _inCard('GLU', find.byKey(const ValueKey('insight-explanation-GLU'))),
        findsOneWidget,
      );
      expect(_inCard('GLU', find.text('Glucose finding.')), findsOneWidget);
      expect(_inCard('GLU', find.text('About this test')), findsNothing);

      await tester.tap(find.byKey(const ValueKey('biomarker-collapse-TG')));
      await tester.pumpAndSettle();
      expect(tgExplanation, findsNothing);
      expect(_inCard('TG', find.text('What does it mean?')), findsOneWidget);

      // Expansion survives tab switches.
      await _selectTab(tester, 2);
      expect(
        find.byKey(const ValueKey('insight-explanation-GLU')),
        findsOneWidget,
      );
      expect(tgExplanation, findsNothing);
    });

    testWidgets('a long English name is LTR in Arabic: cut at its end', (
      tester,
    ) async {
      await useTallSurface(tester, size: const Size(320, 2600));
      await pumpReportDetails(
        tester,
        locale: const Locale('ar'),
        report: completedReport(
          biomarkers: [
            biomarkerJson(
              code: 'MCHC',
              displayName:
                  'Mean Corpuscular Hemoglobin Concentration Calculated Value',
              value: 38,
              referenceMin: 32,
              referenceMax: 36,
              flag: 'HIGH',
            ),
          ],
        ),
      );
      final finder = find.descendant(
        of: find.byKey(const ValueKey('biomarker-name-MCHC')),
        matching: find.byType(Text),
      );
      final name = tester.widget<Text>(finder);
      expect(name.data, startsWith('Mean Corpuscular'));
      expect(name.textDirection, TextDirection.ltr);
      expect(name.textAlign, TextAlign.right);
      expect(name.maxLines, 2);
      expect(name.overflow, TextOverflow.ellipsis);
      final paragraph = tester.renderObject<RenderParagraph>(finder);
      expect(paragraph.didExceedMaxLines, isTrue);
      expect(tester.takeException(), isNull);
    });

    testWidgets('header: name, flag chip, value colour and comparator', (
      tester,
    ) async {
      await _pumpMixed(tester);

      expect(_inCard('TG', findPlainText('Triglycerides')), findsOneWidget);
      final name = tester.widget<BidiNameText>(
        find.byKey(const ValueKey('biomarker-name-TG')),
      );
      expect(name.text, 'Triglycerides');
      expect(name.maxLines, 2);
      final chip = tester.widget<AppStatusChip>(
        _inCard('TG', find.byKey(const ValueKey('biomarker-flag-HIGH'))),
      );
      expect(chip.flag, 'HIGH');
      expect(
        _inCard('HDL', find.byKey(const ValueKey('biomarker-flag-LOW'))),
        findsOneWidget,
      );

      final tg = tester.widget<BidiValueUnit>(
        find.byKey(const ValueKey('biomarker-value-TG')),
      );
      expect(tg.value, '315');
      expect(tg.unit, 'mg/dL');
      expect(tg.plainText, '\u2066315 mg/dL\u2069');
      expect(tg.valueStyle?.color, AppColors.highText);
      expect(tg.valueStyle?.fontSize, AppTextStyles.metricL.fontSize);
      expect(tg.unitStyle, AppTextStyles.unit);
      expect(
        tester
            .widget<BidiValueUnit>(
              find.byKey(const ValueKey('biomarker-value-HDL')),
            )
            .valueStyle
            ?.color,
        AppColors.lowText,
      );
      expect(
        tester
            .widget<BidiValueUnit>(
              find.byKey(const ValueKey('biomarker-value-GLU')),
            )
            .value,
        '> 250',
      );
    });

    testWidgets('range bar only where a position can be claimed', (
      tester,
    ) async {
      await _pumpMixed(tester);

      final tgBar = _inCard(
        'TG',
        find.byKey(const ValueKey('biomarker-range-indicator')),
      );
      expect(tgBar, findsOneWidget);
      final bar = tester.widget<AppRangeBar>(tgBar);
      expect(bar.referenceMin, 0);
      expect(bar.referenceMax, 150);
      expect(bar.flag, 'HIGH');
      expect(bar.markerFraction, isNotNull);
      // GTE reference and a `>` comparator: no bar at all (no zones-only).
      expect(_inCard('HDL', find.byType(AppRangeBar)), findsNothing);
      expect(_inCard('GLU', find.byType(AppRangeBar)), findsNothing);
      expect(find.byType(AppRangeBar), findsOneWidget);
    });

    testWidgets('reference: label + LTR range Text; no range → plain note', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(
          biomarkers: [
            biomarkerJson(
              code: 'TG',
              value: 315,
              referenceMin: 0,
              referenceMax: 150,
              flag: 'HIGH',
              order: 1,
            ),
            biomarkerJson(
              code: 'HDL',
              value: 22,
              referenceMin: 40,
              referenceMax: null,
              referenceRule: 'GTE',
              flag: 'LOW',
              order: 2,
            ),
            biomarkerJson(
              code: 'CRP',
              value: 9,
              referenceMin: null,
              referenceMax: null,
              referenceRule: 'NONE',
              flag: 'HIGH',
              order: 3,
            ),
          ],
        ),
      );

      void expectReference(String code, String range) {
        final line = tester.widget<BidiLabeledValue>(
          find.byKey(ValueKey('biomarker-reference-$code')),
        );
        expect(line.label, 'Reference range:');
        expect(line.value, range);
        final value = tester.widget<Text>(
          find.byKey(ValueKey('biomarker-reference-range-$code')),
        );
        expect(value.data, range);
        expect(value.textDirection, TextDirection.ltr);
      }

      expectReference('TG', '0 – 150');
      expectReference('HDL', '≥ 40');
      expect(
        rawText(tester, find.byKey(const ValueKey('biomarker-reference-CRP'))),
        'Reference not available',
      );
      expect(find.text('Reference not available'), findsOneWidget);
      expect(find.textContaining('Reference range: Reference'), findsNothing);
    });

    testWidgets('loading insight shows placeholders in the expanded card', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: _mixedReport(),
        insightResult: Completer<ReportInsightResponse>(),
        settle: false,
      );
      expect(_inCard('TG', find.byType(AppSkeleton)), findsNWidgets(2));
      expect(
        find.byKey(const ValueKey('insight-explanation-TG')),
        findsNothing,
      );
    });

    testWidgets('without insight text the existing fallback is shown', (
      tester,
    ) async {
      await _pumpMixed(
        tester,
        insightResult: const ReportInsightUnavailableException(),
      );
      expect(
        _inCard('TG', find.text(_en.noAdditionalBiomarkerInfo)),
        findsOneWidget,
      );
    });
  });

  group('normal results list', () {
    testWidgets('compact rows: dot, name, panel · reference, value', (
      tester,
    ) async {
      await _pumpMixed(tester);
      await _selectTab(tester, 2);

      Color? dot(String code) =>
          (tester
                      .widget<Container>(
                        find.byKey(ValueKey('biomarker-dot-$code')),
                      )
                      .decoration!
                  as BoxDecoration)
              .color;
      expect(dot('LDL'), AppColors.normal);
      expect(dot('HBA1C'), AppColors.normal);
      expect(dot('MCH'), AppColors.neutralMark);

      expect(_inCard('HBA1C', findPlainText('HbA1c')), findsOneWidget);
      final subtitle = tester.widget<BidiLabeledValue>(
        find.byKey(const ValueKey('biomarker-subtitle-HBA1C')),
      );
      expect(
        subtitle.label,
        '${bidiIsolate(_en.bloodGlucose)} · Reference range',
      );
      expect(subtitle.value, '2.9 – 4.2');
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('biomarker-subtitle-range-HBA1C')),
            )
            .textDirection,
        TextDirection.ltr,
      );
      // No reference → just the panel.
      expect(
        rawText(tester, find.byKey(const ValueKey('biomarker-subtitle-MCH'))),
        bidiIsolate(_en.bloodGlucose),
      );
      final value = tester.widget<BidiValueUnit>(
        find.byKey(const ValueKey('biomarker-value-HBA1C')),
      );
      expect(value.plainText, '\u20663.8%\u2069');
      expect(value.valueStyle, AppTextStyles.metricS);
      expect(find.byKey(const ValueKey('biomarker-value-LDL')), findsOneWidget);
      expect(tester.takeException(), isNull);
    });
  });

  group('insight hero', () {
    testWidgets('available: summary, follow-up and one source', (tester) async {
      await _pumpMixed(tester);

      expect(find.byType(AppHeroCard), findsOneWidget);
      final hero = find.byKey(const ValueKey('report-insight-hero'));
      expect(
        find.descendant(of: hero, matching: find.text('Insights')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hero, matching: find.text('Backend summary.')),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: hero,
          matching: find.text('Backend recommended follow-up.'),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: hero,
          matching: find.byKey(const ValueKey('insight-source-attribution')),
        ),
        findsOneWidget,
      );
      expect(find.text('Source: MedlinePlus.'), findsOneWidget);
      // Per-result explanations stay in their cards.
      expect(
        find.descendant(of: hero, matching: find.text('About TG.')),
        findsNothing,
      );
      expect(
        find.descendant(
          of: hero,
          matching: find.byKey(const ValueKey('ask-repocare-ai-button')),
        ),
        findsOneWidget,
      );
    });

    testWidgets('loading: three placeholder lines inside the hero', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(),
        insightResult: Completer<ReportInsightResponse>(),
        settle: false,
      );
      final loading = find.byKey(const ValueKey('report-insight-loading'));
      expect(loading, findsOneWidget);
      expect(
        find.descendant(of: loading, matching: find.byType(AppSkeleton)),
        findsNWidgets(3),
      );
      expect(
        find.byKey(const ValueKey('ask-repocare-ai-button')),
        findsOneWidget,
      );
    });

    for (final (name, result) in [
      ('unavailable', const ReportInsightUnavailableException()),
      ('failed', Exception('boom')),
    ]) {
      testWidgets('$name: the existing message, ask still available', (
        tester,
      ) async {
        await useTallSurface(tester);
        await pumpReportDetails(
          tester,
          report: completedReport(),
          insightResult: result,
        );
        final message = find.text('Insights are not available yet.');
        expect(message, findsOneWidget);
        expect(
          tester.widget<Text>(message).style?.color,
          AppColors.onDarkSecondary,
        );
        expect(
          find.byKey(const ValueKey('insight-source-attribution')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('ask-repocare-ai-button')),
          findsOneWidget,
        );
        expect(_card('HGB'), findsOneWidget);
      });
    }

    testWidgets('Arabic backend text keeps its RTL direction', (tester) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(),
        insightResult: insightResponse(
          language: 'ar',
          summary: 'ملخص التقرير',
          sourceAttribution: 'المصدر: MedlinePlus.',
        ),
        locale: const Locale('en'),
      );
      expect(
        tester.widget<Text>(find.text('ملخص التقرير')).textDirection,
        TextDirection.rtl,
      );
      expect(find.text('المصدر: MedlinePlus.'), findsOneWidget);
    });
  });

  group('Arabic', () {
    testWidgets('labels, flags and explanation headings are localized', (
      tester,
    ) async {
      await _pumpMixed(
        tester,
        locale: const Locale('ar'),
        insightResult: _mixedInsight(language: 'ar'),
      );

      expect(_tabs(tester).labels, [
        'خارج النطاق · 3',
        'طبيعي · 2',
        'الكل · 6',
      ]);
      expect(find.text('اسأل عن التقرير'), findsOneWidget);
      expect(find.text('اسأل عن هذه النتيجة'), findsOneWidget);
      expect(find.text('إخفاء الشرح'), findsOneWidget);
      expect(find.text('ماذا تعني النتيجة؟'), findsNWidgets(2));
      expect(_inCard('TG', find.text('مرتفع')), findsOneWidget);
      expect(_inCard('HDL', find.text('منخفض')), findsOneWidget);
      expect(_inCard('TG', find.text('عن التحليل')), findsOneWidget);
      expect(_inCard('TG', find.text('ماذا قد تعني نتيجتك')), findsOneWidget);
      expect(
        tester.widget<Text>(find.text('About TG.')).textDirection,
        TextDirection.rtl,
      );
      expect(find.text('نتائج'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('value and range read left to right in RTL', (tester) async {
      await _pumpMixed(tester, locale: const Locale('ar'));
      await _selectTab(tester, 2);

      final range = find.byKey(
        const ValueKey('biomarker-subtitle-range-HBA1C'),
      );
      expect(rawText(tester, range), '2.9 – 4.2');
      final (twoLeft, _) = textRangeX(tester, range, 0, 1);
      final (fourLeft, _) = textRangeX(tester, range, 6, 7);
      expect(twoLeft, lessThan(fourLeft));
      // The range follows the Arabic label: to its left, or on the next line.
      final label = tester.getRect(
        find.descendant(
          of: find.byKey(const ValueKey('biomarker-subtitle-HBA1C')),
          matching: find.textContaining(_ar.referenceRange),
        ),
      );
      final rangeRect = tester.getRect(range);
      expect(
        rangeRect.right <= label.left || rangeRect.top >= label.bottom,
        isTrue,
      );

      final value = find.byKey(const ValueKey('biomarker-value-HBA1C'));
      final valueText = tester.widget<BidiValueUnit>(value).plainText;
      final (digitLeft, _) = textRangeX(tester, value, 1, 2);
      final percent = valueText.indexOf('%');
      final (percentLeft, _) = textRangeX(tester, value, percent, percent + 1);
      expect(digitLeft, lessThan(percentLeft));
    });
  });

  group('ask buttons', () {
    testWidgets('"Ask about this report" opens the report chat', (
      tester,
    ) async {
      await useTallSurface(tester);
      ChatLaunchIntent? launched;
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(
            report: completedReport(),
            insightResult: insightResponse(),
          ),
          router: reportsTestRouter(
            initialLocation: AppRoutes.reportDetails('rep-1'),
            onChat: (intent) => launched = intent,
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Ask about this report'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('ask-repocare-ai-button')));
      await tester.pumpAndSettle();

      expect(find.text('Chat destination'), findsOneWidget);
      expect(launched!.question, _en.chatReportQuestion);
      expect(launched!.contextType, 'MEDICAL_REPORT');
      expect(launched!.contextId, 'rep-1');
      expect(launched!.reportId, 'rep-1');
      expect(launched!.biomarkerCode, '');
      expect(launched!.biomarkerName, '');
      expect(launched!.insightText, isNull);
    });

    testWidgets('"Ask about this result" asks the short question in the '
        'insight context', (tester) async {
      await useTallSurface(tester);
      ChatLaunchIntent? launched;
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(
            report: _mixedReport(),
            insightResult: _mixedInsight(),
          ),
          router: reportsTestRouter(
            initialLocation: AppRoutes.reportDetails('rep-1'),
            onChat: (intent) => launched = intent,
          ),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('ask-about-this-button')));
      await tester.pumpAndSettle();

      expect(launched!.contextType, 'REPORT_INSIGHT');
      expect(launched!.contextId, 'rep-1');
      expect(launched!.reportId, 'rep-1');
      expect(launched!.biomarkerCode, 'TG');
      expect(launched!.biomarkerName, 'Triglycerides');
      // Short question by flag; the insight text is never pasted in.
      expect(
        launched!.question,
        'What does my high ${bidiIsolate('Triglycerides')} result mean?',
      );
      expect(launched!.question, isNot(contains('TG meaning.')));
      expect(launched!.insightText, isNull);
    });

    testWidgets('without an insight it asks in the report context', (
      tester,
    ) async {
      await useTallSurface(tester);
      ChatLaunchIntent? launched;
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(report: _mixedReport()),
          router: reportsTestRouter(
            initialLocation: AppRoutes.reportDetails('rep-1'),
            onChat: (intent) => launched = intent,
          ),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('ask-about-this-button')));
      await tester.pumpAndSettle();

      expect(launched!.contextType, 'MEDICAL_REPORT');
      expect(
        launched!.question,
        'What does my high ${bidiIsolate('Triglycerides')} result mean?',
      );
      expect(launched!.insightText, isNull);
      expect(launched!.biomarkerCode, 'TG');
    });
  });

  group('footer actions', () {
    testWidgets('delete: cancel keeps the report', (tester) async {
      await useTallSurface(tester);
      final repository = FakeReportsRepository(report: completedReport());
      await pumpReportDetails(
        tester,
        report: completedReport(),
        repository: repository,
      );

      await tester.tap(find.byKey(const ValueKey('delete-report-button')));
      await tester.pumpAndSettle();
      expect(find.text('Delete report?'), findsOneWidget);
      final dialog = tester.widget<AlertDialog>(find.byType(AlertDialog));
      expect(
        (dialog.shape! as RoundedRectangleBorder).borderRadius,
        BorderRadius.circular(AppRadius.xl),
      );

      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(repository.deleteCallCount, 0);
      expect(find.byType(AlertDialog), findsNothing);
    });

    testWidgets('delete: confirm deletes and leaves the details', (
      tester,
    ) async {
      await useTallSurface(tester);
      final repository = FakeReportsRepository(report: completedReport());
      await tester.pumpWidget(
        reportsTestApp(
          repository: repository,
          router: reportsTestRouter(
            initialLocation: AppRoutes.reportDetails('rep-1'),
          ),
        ),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('delete-report-button')));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('confirm-delete-report-button')),
      );
      await tester.pumpAndSettle();

      expect(repository.deleteCallCount, 1);
      expect(find.text('History'), findsOneWidget);
      expect(find.text('Report deleted successfully.'), findsOneWidget);
    });

    testWidgets('"Original report" opens the file route', (tester) async {
      await useTallSurface(tester);
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(report: completedReport()),
          router: reportsTestRouter(
            initialLocation: AppRoutes.reportDetails('rep-1'),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('Original report'), findsOneWidget);
      await tester.tap(
        find.byKey(const ValueKey('view-original-report-button')),
      );
      await tester.pumpAndSettle();
      expect(find.text('Original file viewer'), findsOneWidget);
    });
  });

  group('report states', () {
    testWidgets('processing: soft indicator and the existing texts', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(status: 'PROCESSING', biomarkers: const []),
        settle: false,
      );

      expect(
        find.byKey(const ValueKey('report-processing-card')),
        findsOneWidget,
      );
      expect(find.text('Processing your report'), findsOneWidget);
      expect(find.text('Your report is still being processed.'), findsOne);
      expect(
        find.byKey(const ValueKey('report-processing-indicator')),
        findsOneWidget,
      );
      expect(find.byType(AppSegmentedTabs), findsNothing);
      expect(find.byKey(const ValueKey('retry-report-button')), findsNothing);
    });

    testWidgets('failed: message and retry; retry switches to processing', (
      tester,
    ) async {
      await useTallSurface(tester);
      final repository = FakeReportsRepository(
        report: completedReport(status: 'FAILED', biomarkers: const []),
        reportAfterRetry: completedReport(
          status: 'PROCESSING',
          biomarkers: const [],
        ),
      );
      await pumpReportDetails(
        tester,
        report: repository.report,
        repository: repository,
      );

      expect(find.byKey(const ValueKey('report-failed-card')), findsOneWidget);
      expect(find.text('Report processing failed'), findsOneWidget);
      expect(find.text('Retry processing'), findsOneWidget);
      expect(
        tester
            .widget<AppStatusChip>(
              find.byKey(const ValueKey('report-status-chip')),
            )
            .tone,
        AppStatusTone.high,
      );

      await tester.tap(find.byKey(const ValueKey('retry-report-button')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      expect(repository.retryCallCount, 1);
      expect(find.text('Processing your report'), findsOneWidget);
    });

    testWidgets('retry only appears for failed reports', (tester) async {
      await useTallSurface(tester);
      for (final status in ['PROCESSING', 'COMPLETED', 'UNSUPPORTED']) {
        await pumpReportDetails(
          tester,
          report: completedReport(status: status, biomarkers: const []),
          settle: status != 'PROCESSING',
        );
        expect(
          find.byKey(const ValueKey('retry-report-button')),
          findsNothing,
          reason: 'Retry must not appear for $status',
        );
      }
    });

    testWidgets('unsupported: the existing explanation', (tester) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(status: 'UNSUPPORTED', biomarkers: const []),
      );
      expect(
        find.text(
          'This report does not contain a currently supported laboratory '
          'panel.',
        ),
        findsOneWidget,
      );
      expect(_card('HGB'), findsNothing);
    });

    testWidgets('page loading: skeleton mirroring the layout', (tester) async {
      await useTallSurface(tester);
      await pumpReportDetails(
        tester,
        report: completedReport(),
        repository: FakeReportsRepository(
          report: completedReport(),
          reportCompleter: Completer(),
        ),
        settle: false,
      );
      expect(
        find.byKey(const ValueKey('report-details-skeleton')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('report-skeleton-hero')), findsOne);
      expect(find.text('Report results'), findsOneWidget);
    });

    testWidgets('page error: retry loads the report', (tester) async {
      await useTallSurface(tester);
      final repository = FakeReportsRepository(
        report: completedReport(),
        failReports: true,
      );
      await pumpReportDetails(
        tester,
        report: completedReport(),
        repository: repository,
        settle: false,
      );

      expect(find.text('Unable to load report'), findsOneWidget);
      repository.failReports = false;
      final callsBefore = repository.reportCallCount;
      await tester.tap(find.byKey(const ValueKey('retry-report-button')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      expect(repository.reportCallCount, greaterThan(callsBefore));

      expect(find.text('Unable to load report'), findsNothing);
      expect(_card('HGB'), findsOneWidget);
    });
  });

  for (final direction in bothDirections) {
    testWidgets('narrow screen with large text does not overflow '
        '(${direction.name})', (tester) async {
      tester.view.physicalSize = const Size(320, 640);
      tester.view.devicePixelRatio = 1;
      tester.platformDispatcher.textScaleFactorTestValue = 1.5;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      await pumpReportDetails(
        tester,
        report: _mixedReport(),
        insightResult: _mixedInsight(),
        locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
      );
      expect(tester.takeException(), isNull);
      for (var i = 0; i < 8; i++) {
        await tester.drag(
          find.byKey(const ValueKey('report-details-list')),
          const Offset(0, -400),
        );
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
      }
      expect(
        find.byType(OutOfRangeResultCard, skipOffstage: false),
        findsWidgets,
      );
    });
  }
}
