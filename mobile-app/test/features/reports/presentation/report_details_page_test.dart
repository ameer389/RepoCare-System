import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/report_file_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/data/models/retry_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_request.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/pages/report_details_page.dart';
import 'package:mobile/features/reports/presentation/pages/reports_page.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/reports/presentation/services/report_polling_scheduler.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('Reports card opens Report Details', (tester) async {
    final repository = _WidgetReportsRepository(report: _completedReport());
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

    await tester.pumpWidget(_app(repository: repository, router: router));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('report-card-rep-1')));
    await tester.pumpAndSettle();

    expect(find.byType(ReportDetailsPage), findsOneWidget);
    expect(repository.lastReportId, 'rep-1');
    expect(find.text('Report results'), findsOneWidget);
  });

  testWidgets('tapping displayed biomarker opens Biomarker Details route', (
    tester,
  ) async {
    final repository = _WidgetReportsRepository(report: _completedReport());
    final router = GoRouter(
      initialLocation: AppRoutes.reportDetails('rep-1'),
      routes: [
        GoRoute(
          path: AppRoutes.reportDetailsPath,
          builder: (_, state) => ReportDetailsPage(
            reportId: state.pathParameters['reportId'] ?? '',
          ),
        ),
        GoRoute(
          path: AppRoutes.reportBiomarkerDetailsPath,
          builder: (_, state) => BiomarkerDetailsPage(
            reportId: state.pathParameters['reportId'] ?? '',
            biomarkerCode: state.pathParameters['biomarkerCode'] ?? '',
          ),
        ),
      ],
    );

    await tester.pumpWidget(_app(repository: repository, router: router));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('biomarker-card-HGB')),
      300,
    );
    await tester.drag(find.byType(ListView), const Offset(0, -260));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('biomarker-card-HGB')));
    await tester.pumpAndSettle();

    expect(find.byType(BiomarkerDetailsPage), findsOneWidget);
    expect(repository.lastReportId, 'rep-1');
    expect(find.text('Hemoglobin'), findsOneWidget);
  });

  testWidgets('completed report displays metadata biomarkers and insight', (
    tester,
  ) async {
    await _pumpDetails(
      tester,
      report: _completedReport(
        reportType: 'MIXED',
        detectedReportTypes: const ['LFT', 'KFT', 'BLOOD_GLUCOSE'],
        biomarkers: [
          _biomarker(
            code: 'ALT',
            displayName: 'ALT',
            panelType: 'LFT',
            value: 32,
            unit: 'U/L',
            referenceMin: 7,
            referenceMax: 55,
            flag: 'NORMAL',
            order: 1,
          ),
          _biomarker(
            code: 'EGFR',
            displayName: 'eGFR',
            panelType: 'KFT',
            value: 60,
            comparator: 'GT',
            unit: 'mL/min',
            referenceMin: 60,
            referenceMax: null,
            referenceRule: 'GTE',
            flag: 'NORMAL',
            order: 1,
          ),
          _biomarker(
            code: 'GLUCOSE',
            displayName: 'Glucose',
            panelType: 'BLOOD_GLUCOSE',
            value: null,
            comparator: null,
            unit: 'mg/dL',
            referenceMin: null,
            referenceMax: null,
            referenceRule: 'NONE',
            flag: null,
            order: 1,
          ),
        ],
      ),
      insightResult: _insight(),
    );

    expect(find.text('Annual Lab Report'), findsOneWidget);
    expect(
      find.text('Liver Function • Kidney Function • Blood Glucose'),
      findsOneWidget,
    );
    expect(find.text('Biomarker results'), findsOneWidget);
    expect(find.text('Liver Function'), findsWidgets);
    expect(find.text('Kidney Function'), findsWidgets);
    expect(find.text('ALT'), findsOneWidget);
    expect(find.text('eGFR'), findsOneWidget);
    expect(find.text('> 60'), findsOneWidget);
    expect(find.text('Reference range: ≥ 60'), findsOneWidget);
    expect(find.byKey(const ValueKey('biomarker-card-GLUCOSE')), findsNothing);
    expect(find.byKey(const ValueKey('biomarker-flag-NORMAL')), findsWidgets);
    await tester.scrollUntilVisible(find.text('Backend summary.'), 260);
    expect(find.text('Backend summary.'), findsOneWidget);
    expect(find.text('Recommended follow-up'), findsOneWidget);
  });

  testWidgets(
    'Biomarker Details displays header value panel and backend flag',
    (tester) async {
      await _pumpBiomarkerDetails(
        tester,
        report: _completedReport(),
        insightResult: _insight(),
      );

      expect(
        find.byKey(const ValueKey('biomarker-details-title')),
        findsOneWidget,
      );
      expect(find.text('Hemoglobin'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('biomarker-details-value')),
        findsOneWidget,
      );
      expect(find.text('14.2'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('biomarker-details-unit')),
        findsOneWidget,
      );
      expect(find.text('g/dL'), findsWidgets);
      expect(find.text('Complete Blood Count'), findsWidgets);
      expect(
        find.byKey(const ValueKey('biomarker-details-flag')),
        findsOneWidget,
      );
    },
  );

  testWidgets('Biomarker Details comparator formatting remains correct', (
    tester,
  ) async {
    final cases = [
      ('EQ', 'EQ', 60.0, '60'),
      ('LT', 'LT', 5.0, '<5'),
      ('LTE', 'LTE', 5.0, '≤5'),
      ('GT', 'GT', 60.0, '> 60'),
      ('GTE', 'GTE', 60.0, '≥60'),
    ];

    for (final item in cases) {
      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
      await _pumpBiomarkerDetails(
        tester,
        biomarkerCode: item.$1,
        report: _completedReport(
          reportId: 'rep-${item.$1}',
          biomarkers: [
            _biomarker(
              code: item.$1,
              displayName: item.$1,
              value: item.$3,
              comparator: item.$2,
            ),
          ],
        ),
      );

      final value = tester.widget<Text>(
        find.byKey(const ValueKey('biomarker-details-value')),
      );
      expect(value.data, item.$4);
    }
  });

  testWidgets(
    'Biomarker Details renders large range indicator for exact range',
    (tester) async {
      await _pumpBiomarkerDetails(tester, report: _completedReport());

      expect(
        find.byKey(const ValueKey('biomarker-detail-range-indicator')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('biomarker-current-value-bubble')),
        findsOneWidget,
      );
      expect(find.text('Low'), findsOneWidget);
      expect(find.text('Normal'), findsWidgets);
      expect(find.text('High'), findsOneWidget);
    },
  );

  testWidgets(
    'Biomarker Details keeps value without reference and omits range marker',
    (tester) async {
      await _pumpBiomarkerDetails(
        tester,
        biomarkerCode: 'MCH',
        report: _completedReport(
          biomarkers: [
            _biomarker(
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

      expect(find.text('Mean Corpuscular Hemoglobin'), findsOneWidget);
      expect(find.text('30'), findsOneWidget);
      expect(find.text('pg'), findsOneWidget);
      expect(find.text('Reference not available'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('biomarker-detail-range-indicator')),
        findsNothing,
      );
    },
  );

  testWidgets(
    'Biomarker Details shows matching abnormal finding message only',
    (tester) async {
      await _pumpBiomarkerDetails(
        tester,
        report: _completedReport(),
        insightResult: _insight(
          findings: [
            {
              'biomarkerCode': 'HGB',
              'displayName': 'Hemoglobin',
              'flag': 'HIGH',
              'message': 'Backend biomarker-specific message.',
            },
          ],
        ),
      );

      expect(find.text('Backend biomarker-specific message.'), findsOneWidget);
      expect(find.text('Backend summary.'), findsNothing);
    },
  );

  testWidgets('Biomarker Details shows unavailable why message without match', (
    tester,
  ) async {
    await _pumpBiomarkerDetails(
      tester,
      report: _completedReport(),
      insightResult: _insight(),
    );

    expect(
      find.text(
        'No additional information is available for this biomarker right now.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('Biomarker Details renders normally when insight unavailable', (
    tester,
  ) async {
    await _pumpBiomarkerDetails(
      tester,
      report: _completedReport(),
      insightResult: const ReportInsightUnavailableException(),
    );

    expect(find.text('Hemoglobin'), findsOneWidget);
    expect(find.text('14.2'), findsOneWidget);
    expect(
      find.text(
        'No additional information is available for this biomarker right now.',
      ),
      findsOneWidget,
    );
  });

  testWidgets(
    'Biomarker Details Last Test remains unavailable without history',
    (tester) async {
      await _pumpBiomarkerDetails(tester, report: _completedReport());

      expect(find.text('LAST TEST'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('biomarker-last-test-value')),
        findsOneWidget,
      );
      expect(find.text('Not available'), findsWidgets);
      expect(find.textContaining('%'), findsNothing);
    },
  );

  testWidgets(
    'Ask about this carries the selected insight and report into chat',
    (tester) async {
      ChatLaunchIntent? launched;
      final report = _completedReport();
      final router = GoRouter(
        initialLocation: AppRoutes.reportBiomarkerDetails(
          report.reportId,
          'HGB',
        ),
        routes: [
          GoRoute(
            path: AppRoutes.reportBiomarkerDetailsPath,
            builder: (_, state) => BiomarkerDetailsPage(
              reportId: state.pathParameters['reportId']!,
              biomarkerCode: state.pathParameters['biomarkerCode']!,
            ),
          ),
          GoRoute(
            path: AppRoutes.aiChat,
            builder: (_, state) {
              launched = state.extra as ChatLaunchIntent;
              return const Scaffold(body: Text('Chat destination'));
            },
          ),
        ],
      );
      await tester.pumpWidget(
        _app(
          repository: _WidgetReportsRepository(
            report: report,
            insightResult: _insight(
              findings: [
                {
                  'biomarkerCode': 'HGB',
                  'displayName': 'Hemoglobin',
                  'flag': 'HIGH',
                  'message': 'Hemoglobin is above the reference range.',
                },
              ],
            ),
          ),
          router: router,
        ),
      );
      await tester.pumpAndSettle();
      final button = find.byKey(const ValueKey('ask-about-this-button'));
      await tester.scrollUntilVisible(button, 300);
      await tester.drag(find.byType(ListView), const Offset(0, -220));
      await tester.pumpAndSettle();
      await tester.tap(button);
      await tester.pumpAndSettle();
      expect(find.text('Chat destination'), findsOneWidget);
      expect(launched!.reportId, report.reportId);
      expect(launched!.biomarkerCode, 'HGB');
      expect(launched!.contextType, 'REPORT_INSIGHT');
      expect(launched!.contextId, report.reportId);
      expect(launched!.insightText, 'Hemoglobin is above the reference range.');
      expect(
        launched!.question,
        contains('Hemoglobin is above the reference range.'),
      );
    },
  );

  testWidgets('unknown biomarker code shows clean error state', (tester) async {
    await _pumpBiomarkerDetails(
      tester,
      biomarkerCode: 'UNKNOWN',
      report: _completedReport(),
    );

    expect(find.text('Biomarker not found'), findsOneWidget);
  });

  testWidgets('comparator formatting renders bounded values', (tester) async {
    await _pumpDetails(
      tester,
      report: _completedReport(
        biomarkers: [
          _biomarker(
            code: 'GT',
            displayName: 'GT',
            value: 60,
            comparator: 'GT',
          ),
          _biomarker(
            code: 'GTE',
            displayName: 'GTE',
            value: 60,
            comparator: 'GTE',
          ),
          _biomarker(code: 'LT', displayName: 'LT', value: 5, comparator: 'LT'),
          _biomarker(
            code: 'LTE',
            displayName: 'LTE',
            value: 5,
            comparator: 'LTE',
          ),
        ],
      ),
    );

    expect(find.text('> 60'), findsOneWidget);
    expect(find.text('≥60'), findsOneWidget);
    expect(find.text('<5'), findsOneWidget);
    expect(find.text('≤5'), findsOneWidget);
  });

  testWidgets(
    'biomarker presentation filters empty placeholders and orders value-only results last',
    (tester) async {
      await _pumpDetails(
        tester,
        report: _completedReport(
          biomarkers: [
            _biomarker(
              code: 'MCH',
              displayName: 'Mean Corpuscular Hemoglobin',
              value: 30,
              unit: 'pg',
              referenceMin: null,
              referenceMax: null,
              referenceRule: 'NONE',
              flag: null,
              order: 1,
            ),
            _biomarker(
              code: 'HGB',
              displayName: 'Hemoglobin',
              value: 10.9,
              referenceMin: 13,
              referenceMax: 17,
              flag: 'LOW',
              order: 2,
            ),
            _biomarker(
              code: 'RBC',
              displayName: 'Red Blood Cell Count',
              value: 3.6,
              referenceMin: 4.5,
              referenceMax: 5.5,
              flag: 'LOW',
              order: 3,
            ),
            _biomarker(
              code: 'RDW_SD',
              displayName: 'Red Cell Distribution Width - SD',
              value: null,
              comparator: null,
              referenceMin: null,
              referenceMax: null,
              referenceRule: 'NONE',
              flag: null,
              order: 4,
            ),
            _biomarker(
              code: 'MCHC',
              displayName: 'Mean Corpuscular Hemoglobin Concentration',
              value: 34,
              unit: 'g/dL',
              referenceMin: null,
              referenceMax: null,
              referenceRule: 'NONE',
              flag: null,
              order: 5,
            ),
            _biomarker(
              code: 'WBC',
              displayName: 'White Blood Cell Count',
              value: 6,
              referenceMin: 4,
              referenceMax: 11,
              flag: null,
              order: 6,
            ),
          ],
        ),
      );

      expect(find.byKey(const ValueKey('biomarker-card-HGB')), findsOneWidget);
      expect(find.byKey(const ValueKey('biomarker-card-RBC')), findsOneWidget);
      expect(find.byKey(const ValueKey('biomarker-card-WBC')), findsOneWidget);
      expect(find.byKey(const ValueKey('biomarker-card-MCH')), findsOneWidget);
      expect(find.byKey(const ValueKey('biomarker-card-MCHC')), findsOneWidget);
      expect(find.byKey(const ValueKey('biomarker-card-RDW_SD')), findsNothing);
      expect(find.text('Red Cell Distribution Width - SD'), findsNothing);
      expect(
        find.text('Reference range: Reference not available'),
        findsNWidgets(2),
      );

      expect(_cardTop(tester, 'HGB'), lessThan(_cardTop(tester, 'RBC')));
      expect(_cardTop(tester, 'RBC'), lessThan(_cardTop(tester, 'WBC')));
      expect(_cardTop(tester, 'WBC'), lessThan(_cardTop(tester, 'MCH')));
      expect(_cardTop(tester, 'MCH'), lessThan(_cardTop(tester, 'MCHC')));
      expect(
        find.byKey(const ValueKey('biomarker-range-indicator')),
        findsNWidgets(3),
      );
    },
  );

  testWidgets('range indicator uses CustomPaint with a bounded size', (
    tester,
  ) async {
    await _pumpDetails(tester, report: _completedReport());

    final indicator = find.byKey(const ValueKey('biomarker-range-indicator'));
    final customPaint = find.descendant(
      of: indicator,
      matching: find.byKey(const ValueKey('biomarker-range-custom-paint')),
    );

    expect(indicator, findsOneWidget);
    expect(customPaint, findsOneWidget);
    expect(
      find.descendant(of: indicator, matching: find.byType(CustomPaint)),
      findsOneWidget,
    );

    final customPaintWidget = tester.widget<CustomPaint>(customPaint);
    expect(customPaintWidget.painter, isA<BiomarkerRangeIndicatorPainter>());

    final paintSize = tester.getSize(customPaint);
    expect(paintSize.width, greaterThan(0));
    expect(paintSize.height, greaterThan(0));
    expect(
      find.descendant(of: indicator, matching: find.byType(Row)),
      findsNothing,
    );
    expect(
      find.descendant(of: indicator, matching: find.byType(Expanded)),
      findsNothing,
    );

    expect(find.byIcon(Icons.arrow_drop_down), findsNothing);
    expect(find.byIcon(Icons.arrow_upward_rounded), findsNothing);
  });

  testWidgets('range marker moves for different numeric values', (
    tester,
  ) async {
    await _pumpIndicator(tester, value: 10);
    final lowMarkerCenter = _markerCenterX(tester);

    await _pumpIndicator(tester, value: 15);
    final middleMarkerCenter = _markerCenterX(tester);

    await _pumpIndicator(tester, value: 20);
    final highMarkerCenter = _markerCenterX(tester);

    expect(middleMarkerCenter, greaterThan(lowMarkerCenter));
    expect(highMarkerCenter, greaterThan(middleMarkerCenter));
  });

  testWidgets('range marker keeps low-to-high direction in RTL', (
    tester,
  ) async {
    await _pumpIndicator(tester, value: 10, textDirection: TextDirection.rtl);
    final lowMarkerCenter = _markerCenterX(tester);

    await _pumpIndicator(tester, value: 20, textDirection: TextDirection.rtl);
    final highMarkerCenter = _markerCenterX(tester);

    expect(highMarkerCenter, greaterThan(lowMarkerCenter));
  });

  testWidgets('range marker clamps safely', (tester) async {
    await _pumpIndicator(tester, value: -100);

    expect(
      _markerCenterX(tester),
      BiomarkerRangeIndicatorPainter.markerDiameter / 2,
    );

    await _pumpIndicator(tester, value: 1000);

    final paintWidth = _paintSize(tester).width;

    expect(
      _markerCenterX(tester),
      paintWidth - (BiomarkerRangeIndicatorPainter.markerDiameter / 2),
    );
  });

  testWidgets('missing reference does not show misleading indicator', (
    tester,
  ) async {
    await _pumpDetails(
      tester,
      report: _completedReport(
        biomarkers: [
          _biomarker(
            referenceMin: null,
            referenceMax: null,
            referenceRule: 'NONE',
          ),
        ],
      ),
    );

    expect(
      find.byKey(const ValueKey('biomarker-range-indicator')),
      findsNothing,
    );
  });

  testWidgets('processing UI renders', (tester) async {
    await _pumpDetails(
      tester,
      report: _completedReport(status: 'PROCESSING', biomarkers: const []),
    );

    expect(find.text('Processing your report'), findsOneWidget);
    expect(find.byKey(const ValueKey('biomarker-card-HGB')), findsNothing);
  });

  testWidgets('failed UI renders', (tester) async {
    await _pumpDetails(
      tester,
      report: _completedReport(status: 'FAILED', biomarkers: const []),
    );

    expect(find.text('Report processing failed'), findsWidgets);
    expect(find.byKey(const ValueKey('retry-report-button')), findsOneWidget);
    expect(find.byKey(const ValueKey('biomarker-card-HGB')), findsNothing);
  });

  testWidgets('retry action only appears for failed reports', (tester) async {
    for (final status in ['PROCESSING', 'COMPLETED', 'UNSUPPORTED']) {
      await _pumpDetails(
        tester,
        report: _completedReport(status: status, biomarkers: const []),
      );

      expect(
        find.byKey(const ValueKey('retry-report-button')),
        findsNothing,
        reason: 'Retry must not appear for $status',
      );
    }
  });

  testWidgets('successful retry switches failed report to processing', (
    tester,
  ) async {
    final repository = _WidgetReportsRepository(
      report: _completedReport(status: 'FAILED', biomarkers: const []),
      reportAfterRetry: _completedReport(
        status: 'PROCESSING',
        biomarkers: const [],
      ),
    );
    await tester.pumpWidget(
      _app(
        repository: repository,
        child: const ReportDetailsPage(reportId: 'rep-1'),
      ),
    );
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('retry-report-button')),
      200,
    );
    await tester.drag(find.byType(ListView), const Offset(0, -180));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('retry-report-button')));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    expect(repository.retryCallCount, 1);
    expect(find.text('Processing your report'), findsOneWidget);
  });

  testWidgets('unsupported UI renders', (tester) async {
    await _pumpDetails(
      tester,
      report: _completedReport(status: 'UNSUPPORTED', biomarkers: const []),
    );

    expect(
      find.text(
        'This report does not contain a currently supported laboratory panel.',
      ),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('biomarker-card-HGB')), findsNothing);
  });

  testWidgets('delete confirmation cancel does not delete', (tester) async {
    final repository = _WidgetReportsRepository(report: _completedReport());
    await _pumpDetails(
      tester,
      report: _completedReport(),
      repository: repository,
    );

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('delete-report-button')),
      300,
    );
    await tester.tap(find.byKey(const ValueKey('delete-report-button')));
    await tester.pumpAndSettle();

    expect(find.text('Delete report?'), findsOneWidget);

    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();

    expect(repository.deleteCallCount, 0);
  });

  testWidgets('delete confirmation confirm deletes and leaves details', (
    tester,
  ) async {
    final repository = _WidgetReportsRepository(report: _completedReport());
    final router = GoRouter(
      initialLocation: AppRoutes.reportDetails('rep-1'),
      routes: [
        GoRoute(
          path: AppRoutes.reports,
          builder: (_, _) => const Scaffold(body: Text('History')),
        ),
        GoRoute(
          path: AppRoutes.reportDetailsPath,
          builder: (_, state) => ReportDetailsPage(
            reportId: state.pathParameters['reportId'] ?? '',
          ),
        ),
      ],
    );

    await tester.pumpWidget(_app(repository: repository, router: router));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('delete-report-button')),
      300,
    );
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

  testWidgets('view original report opens file route', (tester) async {
    final repository = _WidgetReportsRepository(report: _completedReport());
    final router = GoRouter(
      initialLocation: AppRoutes.reportDetails('rep-1'),
      routes: [
        GoRoute(
          path: AppRoutes.reportDetailsPath,
          builder: (_, state) => ReportDetailsPage(
            reportId: state.pathParameters['reportId'] ?? '',
          ),
        ),
        GoRoute(
          path: AppRoutes.reportFilePath,
          builder: (_, _) => const Text('Original file viewer'),
        ),
      ],
    );

    await tester.pumpWidget(_app(repository: repository, router: router));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('view-original-report-button')),
      300,
    );
    await tester.tap(find.byKey(const ValueKey('view-original-report-button')));
    await tester.pumpAndSettle();

    expect(find.text('Original file viewer'), findsOneWidget);
  });

  testWidgets('insight unavailable placeholder displays on 404', (
    tester,
  ) async {
    await _pumpDetails(
      tester,
      report: _completedReport(),
      insightResult: const ReportInsightUnavailableException(),
    );

    expect(find.text('Insights are not available yet.'), findsOneWidget);
    expect(find.text('Hemoglobin'), findsOneWidget);
  });

  testWidgets('matching abnormal finding message displays beneath biomarker', (
    tester,
  ) async {
    await _pumpDetails(
      tester,
      report: _completedReport(),
      insightResult: _insight(
        findings: [
          {
            'biomarkerCode': 'HGB',
            'displayName': 'Hemoglobin',
            'flag': 'HIGH',
            'message': 'Hemoglobin is above the reference range.',
          },
        ],
      ),
    );

    expect(
      find.text('Hemoglobin is above the reference range.'),
      findsOneWidget,
    );
  });

  testWidgets('Ask RepoCare AI opens report-context chat', (tester) async {
    ChatLaunchIntent? launched;
    final report = _completedReport();
    final router = GoRouter(
      initialLocation: AppRoutes.reportDetails(report.reportId),
      routes: [
        GoRoute(
          path: AppRoutes.reportDetailsPath,
          builder: (_, state) =>
              ReportDetailsPage(reportId: state.pathParameters['reportId']!),
        ),
        GoRoute(
          path: AppRoutes.aiChat,
          builder: (_, state) {
            launched = state.extra as ChatLaunchIntent;
            return const Scaffold(body: Text('Chat destination'));
          },
        ),
      ],
    );
    await tester.pumpWidget(
      _app(
        repository: _WidgetReportsRepository(
          report: report,
          insightResult: _insight(),
        ),
        router: router,
      ),
    );
    await tester.pumpAndSettle();
    final button = find.byKey(const ValueKey('ask-repocare-ai-button'));
    await tester.scrollUntilVisible(button, 300);
    await tester.drag(find.byType(ListView), const Offset(0, -220));
    await tester.pumpAndSettle();
    await tester.tap(button);
    await tester.pumpAndSettle();
    expect(find.text('Chat destination'), findsOneWidget);
    expect(launched!.contextType, 'MEDICAL_REPORT');
    expect(launched!.contextId, report.reportId);
  });
}

Future<void> _pumpIndicator(
  WidgetTester tester, {
  required double value,
  double referenceMin = 10,
  double referenceMax = 20,
  TextDirection textDirection = TextDirection.ltr,
}) async {
  await tester.pumpWidget(
    MaterialApp(
      home: Directionality(
        textDirection: textDirection,
        child: Center(
          child: BiomarkerRangeIndicator(
            value: value,
            referenceMin: referenceMin,
            referenceMax: referenceMax,
          ),
        ),
      ),
    ),
  );
}

double _markerCenterX(WidgetTester tester) {
  return _indicatorPainter(tester).markerCenterX(_paintSize(tester));
}

Size _paintSize(WidgetTester tester) {
  return tester.getSize(
    find.byKey(const ValueKey('biomarker-range-custom-paint')),
  );
}

BiomarkerRangeIndicatorPainter _indicatorPainter(WidgetTester tester) {
  final customPaint = tester.widget<CustomPaint>(
    find.byKey(const ValueKey('biomarker-range-custom-paint')),
  );
  return customPaint.painter! as BiomarkerRangeIndicatorPainter;
}

double _cardTop(WidgetTester tester, String code) {
  return tester.getTopLeft(find.byKey(ValueKey('biomarker-card-$code'))).dy;
}

Future<void> _pumpDetails(
  WidgetTester tester, {
  required GetMedicalReportResponse report,
  Object? insightResult,
  ReportsRepository? repository,
}) async {
  await tester.pumpWidget(
    _app(
      repository:
          repository ??
          _WidgetReportsRepository(
            report: report,
            insightResult: insightResult,
          ),
      child: ReportDetailsPage(reportId: report.reportId),
    ),
  );
  await tester.pumpAndSettle();
}

Future<void> _pumpBiomarkerDetails(
  WidgetTester tester, {
  required GetMedicalReportResponse report,
  String biomarkerCode = 'HGB',
  Object? insightResult,
  ReportsRepository? repository,
}) async {
  await tester.pumpWidget(
    _app(
      repository:
          repository ??
          _WidgetReportsRepository(
            report: report,
            insightResult: insightResult,
          ),
      child: BiomarkerDetailsPage(
        reportId: report.reportId,
        biomarkerCode: biomarkerCode,
      ),
    ),
  );
  await tester.pumpAndSettle();
}

Widget _app({
  required ReportsRepository repository,
  GoRouter? router,
  Widget? child,
}) {
  return ProviderScope(
    overrides: [
      reportsRepositoryProvider.overrideWith((ref) => repository),
      reportPollingSchedulerProvider.overrideWith(
        (ref) => const _NoopPollingScheduler(),
      ),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: router == null
        ? MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: child,
          )
        : MaterialApp.router(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            routerConfig: router,
          ),
  );
}

class _NoopPollingScheduler implements ReportPollingScheduler {
  const _NoopPollingScheduler();

  @override
  ReportPollingHandle start(Duration interval, Future<void> Function() onTick) {
    return const _NoopPollingHandle();
  }
}

class _NoopPollingHandle implements ReportPollingHandle {
  const _NoopPollingHandle();

  @override
  void cancel() {}
}

GetMedicalReportResponse _completedReport({
  String reportId = 'rep-1',
  String status = 'COMPLETED',
  String reportType = 'CBC',
  List<String> detectedReportTypes = const ['CBC'],
  List<Map<String, dynamic>>? biomarkers,
}) {
  return GetMedicalReportResponse.fromJson({
    'reportId': reportId,
    'reportName': 'Annual Lab Report',
    'reportType': reportType,
    'detectedReportTypes': detectedReportTypes,
    'status': status,
    'reportDate': '2026-09-16',
    'uploadedAt': '2026-09-16T12:00:00Z',
    'processedAt': status == 'COMPLETED' ? '2026-09-16T12:01:00Z' : null,
    'biomarkers': biomarkers ?? [_biomarker()],
  });
}

Map<String, dynamic> _biomarker({
  String code = 'HGB',
  String displayName = 'Hemoglobin',
  String panelType = 'CBC',
  double? value = 14.2,
  String? comparator = 'EQ',
  String unit = 'g/dL',
  double? referenceMin = 13,
  double? referenceMax = 17,
  String referenceRule = 'RANGE',
  String? flag = 'NORMAL',
  int order = 1,
}) {
  return {
    'code': code,
    'displayName': displayName,
    'panelType': panelType,
    'value': value,
    'valueComparator': comparator,
    'unit': unit,
    'referenceMin': referenceMin,
    'referenceMax': referenceMax,
    'referenceRule': referenceRule,
    'flag': flag,
    'order': order,
  };
}

ReportInsightResponse _insight({
  List<Map<String, dynamic>> findings = const [],
}) {
  return ReportInsightResponse.fromJson({
    'insightId': 'insight-1',
    'reportId': 'rep-1',
    'summary': 'Backend summary.',
    'abnormalFindings': findings,
    'recommendedFollowUp': 'Backend recommended follow-up.',
    'riskLevel': 'MEDIUM',
    'generatedAt': '2026-09-16T12:02:00Z',
    'updatedAt': '2026-09-16T12:02:00Z',
  });
}

class _WidgetReportsRepository implements ReportsRepository {
  _WidgetReportsRepository({
    required this.report,
    this.reportAfterRetry,
    this.insightResult,
  });

  final GetMedicalReportResponse report;
  final GetMedicalReportResponse? reportAfterRetry;
  final Object? insightResult;
  String? lastReportId;
  int retryCallCount = 0;
  int deleteCallCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    return GetMedicalReportsResponse(
      reports: [
        MedicalReportSummary(
          reportId: report.reportId,
          reportName: report.reportName,
          reportType: report.reportType,
          detectedReportTypes: report.detectedReportTypes,
          status: report.status,
          reportDate: report.reportDate,
          uploadedAt: report.uploadedAt,
        ),
      ],
    );
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) async {
    lastReportId = reportId;
    if (retryCallCount > 0 && reportAfterRetry != null) {
      return reportAfterRetry!;
    }

    return report;
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) async {
    final result = insightResult;
    if (result is Exception) {
      throw result;
    }
    if (result is ReportInsightResponse) {
      return result;
    }

    throw const ReportInsightUnavailableException();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) async {
    retryCallCount += 1;
    return RetryMedicalReportResponse(reportId: reportId, status: 'PROCESSING');
  }

  @override
  Future<void> deleteReport(String reportId) async {
    deleteCallCount += 1;
  }

  @override
  Future<ReportFileResponse> getReportFile(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) {
    throw UnimplementedError();
  }
}
