import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_text_styles.dart';
import 'package:mobile/core/widgets/app_empty_state.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_range_bar.dart';
import 'package:mobile/core/widgets/app_skeleton.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/presentation/pages/report_details_page.dart';
import 'package:mobile/features/reports/presentation/widgets/backend_insight_text.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

import '../../../core/widgets/widget_test_harness.dart';
import 'report_details_test_support.dart';

final _en = AppLocalizationsEn();

BidiValueUnit _value(WidgetTester tester) => tester.widget<BidiValueUnit>(
  find.byKey(const ValueKey('biomarker-details-value')),
);

void main() {
  group('value card', () {
    testWidgets('header, panel, value, unit and backend flag', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        insightResult: insightResponse(),
      );

      final title = find.byKey(const ValueKey('biomarker-details-title'));
      expect(rawText(tester, title), 'Hemoglobin');
      expect(tester.widget<Text>(title).textDirection, TextDirection.ltr);
      expect(
        find.ancestor(of: title, matching: find.byType(AppPageHeader)),
        findsOneWidget,
      );

      expect(
        rawText(tester, find.byKey(const ValueKey('biomarker-details-panel'))),
        bidiIsolate('Complete Blood Count'),
      );

      final value = _value(tester);
      expect(value.value, '14.2');
      expect(value.unit, 'g/dL');
      expect(value.plainText, '\u206614.2 g/dL\u2069');
      expect(value.valueStyle?.fontSize, AppTextStyles.metricHero.fontSize);
      expect(value.valueStyle?.color, AppColors.normalText);
      expect(
        find.byKey(const ValueKey('biomarker-details-unit')),
        findsOneWidget,
      );

      final chip = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('biomarker-details-flag')),
      );
      expect(chip.flag, 'NORMAL');
      expect(chip.resolvedTone, AppStatusTone.normal);
    });

    testWidgets('value colour follows the flag; no chip without a flag', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(biomarkers: [biomarkerJson(flag: 'HIGH')]),
      );
      expect(_value(tester).valueStyle?.color, AppColors.highText);

      await pumpBiomarkerDetails(
        tester,
        report: completedReport(
          biomarkers: [biomarkerJson(flag: null, unit: null)],
        ),
      );
      expect(
        find.byKey(const ValueKey('biomarker-details-flag')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('biomarker-details-value')),
        findsOneWidget,
      );
      expect(_value(tester).valueStyle?.color, AppColors.ink);
      expect(
        find.byKey(const ValueKey('biomarker-details-unit')),
        findsNothing,
      );
    });

    testWidgets('comparators: symbol, space, number', (tester) async {
      await useTallSurface(tester);
      for (final (comparator, value, expected) in [
        ('EQ', 60.0, '60'),
        ('LT', 5.0, '< 5'),
        ('LTE', 5.0, '≤ 5'),
        ('GT', 60.0, '> 60'),
        ('GTE', 60.0, '≥ 60'),
      ]) {
        await pumpBiomarkerDetails(
          tester,
          biomarkerCode: comparator,
          report: completedReport(
            reportId: 'rep-$comparator',
            biomarkers: [
              biomarkerJson(
                code: comparator,
                displayName: comparator,
                value: value,
                comparator: comparator,
              ),
            ],
          ),
        );
        expect(_value(tester).value, expected, reason: comparator);
        // A comparator value cannot claim a position on the bar.
        expect(
          find.byKey(const ValueKey('biomarker-detail-range-indicator')),
          comparator == 'EQ' ? findsOneWidget : findsNothing,
          reason: comparator,
        );
      }
    });

    testWidgets('large range bar with zone labels and bounds', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(tester, report: completedReport());

      final bar = tester.widget<AppRangeBar>(
        find.byKey(const ValueKey('biomarker-detail-range-indicator')),
      );
      expect(bar.large, isTrue);
      expect(bar.lowerBoundLabel, '13');
      expect(bar.upperBoundLabel, '17');
      expect(bar.markerFraction, isNotNull);
      expect(find.text('Low'), findsOneWidget);
      expect(find.text('High'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('app-range-bar-zone-normal')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('biomarker-current-value-bubble')),
        findsNothing,
      );
    });

    testWidgets('long English title in Arabic: one LTR line, cut at its end', (
      tester,
    ) async {
      await useTallSurface(tester, size: const Size(320, 2600));
      await pumpBiomarkerDetails(
        tester,
        biomarkerCode: 'MCHC',
        locale: const Locale('ar'),
        report: completedReport(
          biomarkers: [
            biomarkerJson(
              code: 'MCHC',
              displayName: 'Mean Corpuscular Hemoglobin Concentration',
            ),
          ],
        ),
      );
      final finder = find.byKey(const ValueKey('biomarker-details-title'));
      final title = tester.widget<Text>(finder);
      expect(title.data, 'Mean Corpuscular Hemoglobin Concentration');
      expect(title.textDirection, TextDirection.ltr);
      expect(title.maxLines, 1);
      final paragraph = tester.renderObject<RenderParagraph>(finder);
      expect(paragraph.didExceedMaxLines, isTrue);
    });

    testWidgets('no reference: value stays, no range bar', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        biomarkerCode: 'MCH',
        report: completedReport(
          biomarkers: [
            biomarkerJson(
              code: 'MCH',
              displayName: 'Mean Corpuscular Hemoglobin',
              value: 30,
              unit: 'pg',
              referenceMin: null,
              referenceMax: null,
              referenceRule: 'NONE',
              flag: null,
            ),
          ],
        ),
      );

      expect(
        rawText(tester, find.byKey(const ValueKey('biomarker-details-title'))),
        'Mean Corpuscular Hemoglobin',
      );
      expect(_value(tester).plainText, '\u206630 pg\u2069');
      expect(
        rawText(
          tester,
          find.byKey(const ValueKey('biomarker-reference-value')),
        ),
        'Reference not available',
      );
      expect(find.byType(AppRangeBar), findsNothing);
    });

    testWidgets('info tiles: isolated reference and last test', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(tester, report: completedReport());

      expect(find.text('Reference'), findsOneWidget);
      expect(
        rawText(
          tester,
          find.byKey(const ValueKey('biomarker-reference-value')),
        ),
        '\u206613 – 17 g/dL\u2069',
      );
      expect(find.text('Last test'), findsOneWidget);
      expect(
        rawText(
          tester,
          find.byKey(const ValueKey('biomarker-last-test-value')),
        ),
        'Not available',
      );
    });

    for (final direction in bothDirections) {
      testWidgets(
        'reference "2.9 – 4.2 %" never reorders (${direction.name})',
        (tester) async {
          // Wide enough for the test font to keep the range on one line.
          await useTallSurface(tester, size: const Size(800, 2600));
          await pumpBiomarkerDetails(
            tester,
            biomarkerCode: 'HBA1C',
            locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
            report: completedReport(
              biomarkers: [
                biomarkerJson(
                  code: 'HBA1C',
                  displayName: 'HbA1c',
                  panelType: 'BLOOD_GLUCOSE',
                  value: 3.8,
                  unit: '%',
                  referenceMin: 2.9,
                  referenceMax: 4.2,
                ),
              ],
            ),
          );

          final tile = find.byKey(const ValueKey('biomarker-reference-value'));
          final text = rawText(tester, tile);
          expect(stripBidi(text), '2.9 – 4.2 %');
          final start = text.indexOf('2.9');
          final percent = text.indexOf('%');
          final (twoLeft, _) = textRangeX(tester, tile, start, start + 1);
          final (fourLeft, _) = textRangeX(tester, tile, start + 6, start + 7);
          final (percentLeft, _) = textRangeX(
            tester,
            tile,
            percent,
            percent + 1,
          );
          expect(twoLeft, lessThan(fourLeft));
          expect(fourLeft, lessThan(percentLeft));
          expect(tester.takeException(), isNull);
        },
      );
    }
  });

  group('why this matters', () {
    testWidgets('about + meaning from the backend explanation', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        insightResult: insightResponse(
          explanations: [
            explanationJson(
              'HGB',
              flag: 'NORMAL',
              about: 'Hemoglobin about.',
              meaning: 'Normal result meaning.',
            ),
          ],
        ),
      );

      final card = find.byKey(const ValueKey('biomarker-why-card'));
      expect(
        find.descendant(of: card, matching: find.text('Why this matters')),
        findsOneWidget,
      );
      expect(find.text('Hemoglobin about.'), findsOneWidget);
      expect(find.text('About this test'), findsOneWidget);
      expect(find.text('What your result may mean'), findsOneWidget);
      expect(
        tester.widget<Text>(find.text('About this test')).style?.fontFamily,
        AppTextStyles.subheading.fontFamily,
      );
      expect(
        tester
            .widget<BackendInsightText>(
              find.byKey(const ValueKey('biomarker-why-message')),
            )
            .text,
        'Normal result meaning.',
      );
      expect(find.text('Backend summary.'), findsNothing);
    });

    testWidgets('a matching finding is the message when there is no meaning', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        insightResult: insightResponse(
          findings: [findingJson('HGB', 'Backend biomarker-specific message.')],
        ),
      );
      expect(
        tester
            .widget<BackendInsightText>(
              find.byKey(const ValueKey('biomarker-why-message')),
            )
            .text,
        'Backend biomarker-specific message.',
      );
      expect(find.text('What your result may mean'), findsNothing);
    });

    for (final (name, result) in [
      ('no match', insightResponse()),
      ('unavailable', const ReportInsightUnavailableException()),
    ]) {
      testWidgets('$name: the existing "no additional information" text', (
        tester,
      ) async {
        await useTallSurface(tester);
        await pumpBiomarkerDetails(
          tester,
          report: completedReport(),
          insightResult: result,
        );
        expect(
          tester
              .widget<BackendInsightText>(
                find.byKey(const ValueKey('biomarker-why-message')),
              )
              .text,
          _en.noAdditionalBiomarkerInfo,
        );
        expect(_value(tester).value, '14.2');
      });
    }

    testWidgets('loading: placeholders instead of the message', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        insightResult: Completer<ReportInsightResponse>(),
        settle: false,
      );
      final loading = find.byKey(const ValueKey('biomarker-why-loading'));
      expect(loading, findsOneWidget);
      expect(
        find.descendant(of: loading, matching: find.byType(AppSkeleton)),
        findsNWidgets(2),
      );
      expect(find.byKey(const ValueKey('biomarker-why-message')), findsNothing);
      expect(
        find.byKey(const ValueKey('ask-about-this-button')),
        findsOneWidget,
      );
    });

    testWidgets('"Ask about this" carries the insight into chat', (
      tester,
    ) async {
      await useTallSurface(tester);
      ChatLaunchIntent? launched;
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(
            report: completedReport(),
            insightResult: insightResponse(
              findings: [
                findingJson('HGB', 'Hemoglobin is above the reference range.'),
              ],
            ),
          ),
          router: reportsTestRouter(
            initialLocation: AppRoutes.reportBiomarkerDetails('rep-1', 'HGB'),
            onChat: (intent) => launched = intent,
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Ask about this'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('ask-about-this-button')));
      await tester.pumpAndSettle();

      expect(find.text('Chat destination'), findsOneWidget);
      expect(launched!.reportId, 'rep-1');
      expect(launched!.biomarkerCode, 'HGB');
      expect(launched!.biomarkerName, 'Hemoglobin');
      expect(launched!.contextType, 'REPORT_INSIGHT');
      expect(launched!.contextId, 'rep-1');
      expect(launched!.insightText, isNull);
      // Same short question as the report screen; NORMAL has no qualifier.
      expect(
        launched!.question,
        'What does my ${bidiIsolate('Hemoglobin')} result mean?',
      );
    });
  });

  group('states', () {
    testWidgets('unknown biomarker code: "Biomarker not found"', (
      tester,
    ) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        biomarkerCode: 'UNKNOWN',
        report: completedReport(),
      );
      final message = tester.widget<AppEmptyState>(
        find.byKey(const ValueKey('biomarker-details-message')),
      );
      expect(message.title, 'Biomarker not found');
      expect(
        stripBidi(
          rawText(
            tester,
            find.byKey(const ValueKey('biomarker-details-title')),
          ),
        ),
        'Biomarker details',
      );
    });

    testWidgets('a result without a value is not shown', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(biomarkers: [biomarkerJson(value: null)]),
      );
      expect(find.text('Biomarker not found'), findsOneWidget);
    });

    testWidgets('loading: skeleton', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        repository: FakeReportsRepository(
          report: completedReport(),
          reportCompleter: Completer(),
        ),
        settle: false,
      );
      expect(
        find.byKey(const ValueKey('biomarker-details-skeleton')),
        findsOneWidget,
      );
    });

    testWidgets('report error: "Unable to load report"', (tester) async {
      await useTallSurface(tester);
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        repository: FakeReportsRepository(
          report: completedReport(),
          failReports: true,
        ),
        settle: false,
      );
      expect(
        tester
            .widget<AppEmptyState>(
              find.byKey(const ValueKey('biomarker-details-message')),
            )
            .title,
        'Unable to load report',
      );
    });
  });

  for (final direction in bothDirections) {
    testWidgets('back points to the start edge and returns to the report '
        '(${direction.name})', (tester) async {
      await useTallSurface(tester);
      final router = reportsTestRouter(
        initialLocation: AppRoutes.reportBiomarkerDetails('rep-1', 'HGB'),
      );
      await tester.pumpWidget(
        reportsTestApp(
          repository: FakeReportsRepository(report: completedReport()),
          router: router,
          locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
        ),
      );
      await tester.pumpAndSettle();

      final back = find.byIcon(AppPageHeader.backIcon);
      expect(isIconMirrored(tester, back), direction == TextDirection.rtl);
      await tester.tap(back);
      await tester.pumpAndSettle();
      expect(find.byType(ReportDetailsPage), findsOneWidget);
    });
  }

  testWidgets('narrow screen with large text does not overflow', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1;
    tester.platformDispatcher.textScaleFactorTestValue = 1.5;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    for (final locale in const [Locale('en'), Locale('ar')]) {
      await pumpBiomarkerDetails(
        tester,
        report: completedReport(),
        insightResult: insightResponse(
          explanations: [
            explanationJson(
              'HGB',
              about: 'A longer explanation of the test that should wrap.',
              meaning: 'A longer description of what this may mean.',
            ),
          ],
        ),
        locale: locale,
      );
      expect(tester.takeException(), isNull);
      await tester.drag(
        find.byKey(const ValueKey('biomarker-details-list')),
        const Offset(0, -600),
      );
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
    }
  });
}
