import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_range_bar.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_attention_section.dart';

import 'dashboard_test_support.dart';

void main() {
  final flagged = [
    highlight('TG', 'HIGH', value: '1315', displayName: 'Triglycerides'),
    highlight('LDL', 'NORMAL'),
    highlight('HDL', 'LOW', value: '22.50', displayName: 'HDL Cholesterol'),
    highlight('CHOL', 'CRITICAL_HIGH'),
    highlight('GLU', 'HIGH'),
  ];

  testWidgets('shows only non-NORMAL items, at most 3, in backend order', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: flagged),
      ),
    );

    final cards = find.byWidgetPredicate(
      (w) =>
          w.key is ValueKey<String> &&
          (w.key! as ValueKey<String>).value.startsWith(
            'dashboard-attention-item-',
          ),
    );
    expect(
      tester.widgetList(cards).map((w) => (w.key! as ValueKey<String>).value),
      [
        'dashboard-attention-item-TG',
        'dashboard-attention-item-HDL',
        'dashboard-attention-item-CHOL',
      ],
    );
    expect(find.text('Name LDL'), findsNothing);
    expect(find.text('Name GLU'), findsNothing);

    // Value + unit as one isolated run, coloured by flag.
    final tg = tester.widget<BidiValueUnit>(
      find.byKey(const ValueKey('dashboard-attention-value-TG')),
    );
    expect(tg.plainText, bidiValueUnit('1315', 'mg/dL'));
    expect(tg.valueStyle?.color, AppColors.highText);
    final hdl = tester.widget<BidiValueUnit>(
      find.byKey(const ValueKey('dashboard-attention-value-HDL')),
    );
    expect(hdl.plainText, bidiValueUnit('22.5', 'mg/dL'));
    expect(hdl.valueStyle?.color, AppColors.lowText);
    expect(find.byType(AppStatusChip), findsNWidgets(3));
  });

  testWidgets('value comparators render like the report screens', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(
          latestBiomarkers: [
            highlight(
              'CRP',
              'HIGH',
              value: '5',
              comparator: 'GT',
              unit: 'mg/L',
            ),
          ],
        ),
      ),
    );
    expect(
      tester
          .widget<BidiValueUnit>(
            find.byKey(const ValueKey('dashboard-attention-value-CRP')),
          )
          .value,
      '> 5',
    );
  });

  testWidgets('range bar and panel come from the latest report details', (
    tester,
  ) async {
    final reports = FakeReportsRepository(biomarkers: [reportBiomarker('TG')]);
    await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: [flagged.first]),
      ),
      reportsRepository: reports,
    );

    expect(
      find.byKey(const ValueKey('dashboard-attention-range-TG')),
      findsOneWidget,
    );
    final bar = tester.widget<AppRangeBar>(find.byType(AppRangeBar));
    expect(bar.referenceMin, 0);
    expect(bar.referenceMax, 150);
    expect(bar.flag, 'HIGH');
    expect(find.textContaining('Lipid Profile'), findsOneWidget);
    expect(find.textContaining('Nov 20, 2026'), findsOneWidget);
    expect(reports.reportCalls, 1);
  });

  testWidgets('no range bar without a usable RANGE reference', (tester) async {
    await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: [flagged.first]),
      ),
      reportsRepository: FakeReportsRepository(
        biomarkers: [
          reportBiomarker('TG', referenceRule: 'LT', referenceMin: null),
        ],
      ),
    );
    expect(find.byType(AppRangeBar), findsNothing);
    expect(find.text('Triglycerides'), findsOneWidget);
  });

  testWidgets('a long English name is LTR in Arabic: two lines, cut at '
      'its end', (tester) async {
    await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(
          latestBiomarkers: [
            highlight(
              'MCHC',
              'HIGH',
              displayName:
                  'Mean Corpuscular Hemoglobin Concentration Calculated Value',
            ),
          ],
        ),
      ),
      locale: const Locale('ar'),
      surface: const Size(320, 1400),
    );
    final name = tester.widget<Text>(
      find.descendant(
        of: find.byKey(const ValueKey('dashboard-attention-name-MCHC')),
        matching: find.byType(Text),
      ),
    );
    expect(
      name.data,
      'Mean Corpuscular Hemoglobin Concentration Calculated Value',
    );
    expect(name.textDirection, TextDirection.ltr);
    expect(name.textAlign, TextAlign.right);
    expect(name.maxLines, 2);
    expect(name.overflow, TextOverflow.ellipsis);
    expect(tester.takeException(), isNull);
  });

  testWidgets('range bar is hidden when the report request fails', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: [flagged.first]),
      ),
      reportsRepository: FakeReportsRepository(failReport: true),
    );
    expect(find.byType(AppRangeBar), findsNothing);
    // The card itself still shows value and chip.
    expect(find.text('Triglycerides'), findsOneWidget);
    expect(find.byType(AppStatusChip), findsOneWidget);
    expect(find.textContaining('Nov 20, 2026'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('all-normal report shows the positive card with a report link', (
    tester,
  ) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(
          latestBiomarkers: [
            highlight('LDL', 'NORMAL'),
            highlight('HDL', 'NORMAL'),
          ],
        ),
      ),
    );
    expect(
      find.byKey(const ValueKey('dashboard-attention-all-normal')),
      findsOneWidget,
    );
    expect(
      find.text('All results in your latest report are within range'),
      findsOneWidget,
    );
    await tester.tap(find.text('View report'));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.reportDetails('rep-1'));
  });

  testWidgets('no report shows the upload empty state (Arabic)', (
    tester,
  ) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestReportId: null, latestReportDate: null),
      ),
      locale: const Locale('ar'),
    );
    expect(
      find.byKey(const ValueKey('dashboard-attention-empty')),
      findsOneWidget,
    );
    expect(find.text('لا توجد تقارير بعد'), findsOneWidget);
    // No "All" action without a report.
    expect(find.text('الكل'), findsNothing);
    await tester.tap(find.text('رفع تقرير'));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.reportsUpload);
  });

  testWidgets('"What does it mean?" opens chat with the biomarker intent', (
    tester,
  ) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: [flagged.first]),
      ),
    );
    await tester.tap(find.text('What does it mean?'));
    await tester.pumpAndSettle();

    expect(log.last, AppRoutes.aiChat);
    final intent = log.lastExtra! as ChatLaunchIntent;
    expect(
      intent.question,
      'What does my high ${bidiIsolate('Triglycerides')} result mean?',
    );
    expect(intent.insightText, isNull);
    expect(intent.contextType, 'MEDICAL_REPORT');
    expect(intent.contextId, 'rep-1');
    expect(intent.reportId, 'rep-1');
    expect(intent.biomarkerCode, 'TG');
    expect(intent.biomarkerName, 'Triglycerides');
  });

  testWidgets('card opens the biomarker details route', (tester) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: [flagged.first]),
      ),
    );
    await tester.tap(find.text('Triglycerides'));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.reportBiomarkerDetails('rep-1', 'TG'));
  });

  testWidgets('"All" opens the latest report', (tester) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardAttentionSection(
        summary: dashboardSummary(latestBiomarkers: [flagged.first]),
      ),
    );
    await tester.tap(find.text('All'));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.reportDetails('rep-1'));
  });

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets('footer puts the chip at the start and the button at the end '
        '(${locale.languageCode})', (tester) async {
      await pumpDashboardSection(
        tester,
        DashboardAttentionSection(
          summary: dashboardSummary(latestBiomarkers: [flagged.first]),
        ),
        locale: locale,
      );
      final footer = tester.getRect(
        find.byKey(const ValueKey('dashboard-attention-footer-TG')),
      );
      final chip = tester.getRect(find.byType(AppStatusChip));
      final button = tester.getRect(
        find.byKey(const ValueKey('dashboard-attention-ask-TG')),
      );
      if (locale.languageCode == 'ar') {
        expect(chip.right, footer.right);
        expect(button.left, footer.left);
      } else {
        expect(chip.left, footer.left);
        expect(button.right, footer.right);
      }
      expect(tester.takeException(), isNull);
    });
  }
}
