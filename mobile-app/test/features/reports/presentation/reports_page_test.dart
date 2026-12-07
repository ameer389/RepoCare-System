import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/report_file_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/data/models/retry_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_request.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/pages/reports_page.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/reports/presentation/report_formatting.dart';
import 'package:mobile/features/reports/presentation/report_presentation.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../../../core/widgets/widget_test_harness.dart';
import 'report_details_test_support.dart' show findPlainText, rawText;

const _en = Locale('en');
const _ar = Locale('ar');

void main() {
  group('header and upload action', () {
    for (final locale in [_en, _ar]) {
      testWidgets('large title, subtitle, no back (${locale.languageCode})', (
        tester,
      ) async {
        await _pumpReports(tester, _Repo(_completedReports()), locale: locale);

        final ar = locale == _ar;
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('reports-header')),
            matching: find.text(ar ? 'التقارير' : 'Reports'),
          ),
          findsOneWidget,
        );
        expect(
          find.text(
            ar
                ? 'تقاريرك المخبرية في مكان واحد'
                : 'All your lab reports in one place',
          ),
          findsOneWidget,
        );
        expect(find.byKey(const ValueKey('reports-header')), findsOneWidget);
        expect(
          find.byKey(const ValueKey('app-page-header-back')),
          findsNothing,
        );
        expect(
          tester
              .widget<DashboardBottomNavigation>(
                find.byType(DashboardBottomNavigation),
              )
              .activeTab,
          DashboardBottomNavTab.reports,
        );

        final upload = find.byKey(const ValueKey('reports-upload-button'));
        expect(upload, findsOneWidget);
        expect(
          find.descendant(
            of: upload,
            matching: find.text(ar ? 'ارفع تقريرًا' : 'Upload a report'),
          ),
          findsOneWidget,
        );
        expect(
          find.descendant(
            of: upload,
            matching: find.text(ar ? 'PDF أو صورة' : 'PDF or photo'),
          ),
          findsOneWidget,
        );
      });
    }

    testWidgets('upload card opens the upload route', (tester) async {
      await _pumpRouter(tester, _Repo(_completedReports()));

      await tester.tap(find.byKey(const ValueKey('reports-upload-button')));
      await tester.pumpAndSettle();

      expect(find.text('Upload destination'), findsOneWidget);
    });

    testWidgets('list clears the floating navigation', (tester) async {
      await _pumpReports(tester, _Repo(_completedReports()));

      final list = tester.widget<ListView>(
        find.byKey(const ValueKey('reports-list')),
      );
      final context = tester.element(
        find.byKey(const ValueKey('reports-list')),
      );
      expect(
        (list.padding! as EdgeInsets).bottom,
        DashboardBottomNavigation.scrollClearance(context),
      );
    });
  });

  group('month grouping', () {
    testWidgets('month headings newest first, rows newest first', (
      tester,
    ) async {
      await _pumpReports(
        tester,
        _Repo([
          _report('sep', name: 'September CBC', date: '2026-09-20'),
          _report('nov-early', name: 'Early November', date: '2026-11-02'),
          _report('oct', name: 'October CBC', date: '2026-10-14'),
          _report('nov-late', name: 'Late November', date: '2026-11-20'),
        ]),
      );

      final nov = find.byKey(const ValueKey('reports-month-2026-11'));
      final oct = find.byKey(const ValueKey('reports-month-2026-10'));
      final sep = find.byKey(const ValueKey('reports-month-2026-09'));
      expect(rawText(tester, nov), contains('November 2026'));
      expect(rawText(tester, oct), contains('October 2026'));

      double top(Finder finder) => tester.getTopLeft(finder).dy;
      double card(String id) => top(find.byKey(ValueKey('report-card-$id')));

      expect(top(nov), lessThan(card('nov-late')));
      expect(card('nov-late'), lessThan(card('nov-early')));
      expect(card('nov-early'), lessThan(top(oct)));
      expect(top(oct), lessThan(card('oct')));
      expect(card('oct'), lessThan(top(sep)));
      expect(top(sep), lessThan(card('sep')));
    });

    testWidgets('Arabic month heading is localized', (tester) async {
      await _pumpReports(
        tester,
        _Repo([_report('a', name: 'CBC', date: '2026-11-20')]),
        locale: _ar,
      );

      expect(
        findPlainText(formatReportMonth(DateTime(2026, 11), 'ar')),
        findsOneWidget,
      );
      expect(
        rawText(tester, find.byKey(const ValueKey('reports-month-2026-11'))),
        contains('نوفمبر'),
      );
    });
  });

  group('panel filter', () {
    testWidgets('hidden when the list has a single panel type', (tester) async {
      await _pumpReports(
        tester,
        _Repo([
          _report('a', name: 'CBC one', type: 'CBC'),
          _report('b', name: 'CBC two', type: 'CBC', detected: ['CBC']),
        ]),
      );

      expect(find.byKey(const ValueKey('reports-panel-filter')), findsNothing);
    });

    testWidgets('All + one chip per panel; filters client-side', (
      tester,
    ) async {
      final repository = _Repo(_completedReports());
      await _pumpReports(tester, repository);

      expect(
        find.byKey(const ValueKey('reports-panel-filter')),
        findsOneWidget,
      );
      for (final key in [
        'reports-filter-all',
        'reports-filter-LIPID_PROFILE',
        'reports-filter-LFT',
        'reports-filter-KFT',
        'reports-filter-BLOOD_GLUCOSE',
        'reports-filter-CBC',
      ]) {
        expect(find.byKey(ValueKey(key)), findsOneWidget, reason: key);
      }
      expect(_chip(tester, 'reports-filter-all').selected, isTrue);

      // A panel chip carries the panel's icon in its colour.
      final kftIcon = tester.widget<Icon>(
        find.descendant(
          of: find.byKey(const ValueKey('reports-filter-KFT')),
          matching: find.byType(Icon),
        ),
      );
      expect(kftIcon.icon, reportPanelIdentity('KFT').icon);
      expect(kftIcon.color, reportPanelIdentity('KFT').color);

      await tester.ensureVisible(
        find.byKey(const ValueKey('reports-filter-KFT')),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('reports-filter-KFT')));
      await tester.pumpAndSettle();

      expect(_chip(tester, 'reports-filter-KFT').selected, isTrue);
      expect(_chip(tester, 'reports-filter-all').selected, isFalse);
      // Matches the detected panels of the mixed report and the KFT report.
      expect(find.byKey(const ValueKey('report-card-rep-mixed')), findsOne);
      expect(find.byKey(const ValueKey('report-card-rep-kft')), findsOne);
      expect(find.byKey(const ValueKey('report-card-rep-lipid')), findsNothing);
      expect(find.byKey(const ValueKey('report-card-rep-cbc')), findsNothing);
      expect(repository.callCount, 1, reason: 'filtering is local');

      await tester.ensureVisible(
        find.byKey(const ValueKey('reports-filter-all')),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('reports-filter-all')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('report-card-rep-lipid')), findsOne);
      expect(find.byKey(const ValueKey('report-card-rep-cbc')), findsOne);
    });
  });

  group('report rows', () {
    testWidgets('name, date, panels, panel tile and no chip when completed', (
      tester,
    ) async {
      await _pumpReports(tester, _Repo(_completedReports()));

      final lipid = find.byKey(const ValueKey('report-card-rep-lipid'));
      expect(
        find.descendant(of: lipid, matching: find.text('Lipid panel')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: lipid, matching: findPlainText('Oct 14, 2026')),
        findsOneWidget,
      );
      // The name does not say the panel, so the panel line shows it.
      expect(
        find.descendant(of: lipid, matching: findPlainText('Lipid Profile')),
        findsOneWidget,
      );
      final tile = tester.widget<AppIconTile>(
        find.byKey(const ValueKey('report-panel-icon-rep-lipid')),
      );
      expect(tile.icon, reportPanelIdentity('LIPID_PROFILE').icon);
      expect(tile.tint, AppColors.lowTint);
      expect(tile.size, 44);

      // Completed reports have no status chip.
      expect(
        find.byKey(const ValueKey('report-status-COMPLETED')),
        findsNothing,
      );
      expect(find.byType(AppStatusChip), findsNothing);

      // Mixed report: panels joined with " · ", neutral layers tile.
      expect(
        findPlainText('Liver Function · Kidney Function · Blood Glucose'),
        findsOneWidget,
      );
      expect(
        tester
            .widget<AppIconTile>(
              find.byKey(const ValueKey('report-panel-icon-rep-mixed')),
            )
            .icon,
        Icons.layers_outlined,
      );

      // "CBC report" already says CBC: no panel line.
      expect(find.byKey(const ValueKey('report-panels-rep-cbc')), findsNothing);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('report-card-rep-cbc')),
          matching: find.byIcon(Icons.chevron_right_rounded),
        ),
        findsOneWidget,
      );
    });

    testWidgets('processing chip spins; failed and unsupported are visible', (
      tester,
    ) async {
      await _pumpReports(
        tester,
        _Repo([
          _report('rep-processing', name: 'New', status: 'PROCESSING'),
          _report('rep-failed', name: 'Broken', status: 'FAILED'),
          _report('rep-unsupported', name: 'Visit', status: 'UNSUPPORTED'),
        ]),
        settle: false,
      );

      final processing = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('report-status-PROCESSING')),
      );
      expect(processing.tone, AppStatusTone.info);
      expect(processing.busy, isTrue);
      expect(find.text('Processing'), findsOneWidget);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('report-status-PROCESSING')),
          matching: find.byKey(AppStatusChip.busyIndicatorKey),
        ),
        findsOneWidget,
      );

      final failed = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('report-status-FAILED')),
      );
      expect(failed.tone, AppStatusTone.high);
      expect(failed.busy, isFalse);
      expect(find.text('Failed'), findsOneWidget);

      expect(
        tester
            .widget<AppStatusChip>(
              find.byKey(const ValueKey('report-status-UNSUPPORTED')),
            )
            .tone,
        AppStatusTone.low,
      );
      expect(find.text('Unsupported'), findsOneWidget);
      // No panel line for an unsupported report.
      expect(
        find.byKey(const ValueKey('report-panels-rep-unsupported')),
        findsNothing,
      );
    });

    testWidgets('tapping a row opens the report details', (tester) async {
      await _pumpRouter(tester, _Repo(_completedReports()));

      await tester.tap(find.byKey(const ValueKey('report-card-rep-mixed')));
      await tester.pumpAndSettle();

      expect(find.text('Details rep-mixed'), findsOneWidget);
    });

    for (final ar in [false, true]) {
      testWidgets('older reports without detected panels show the report '
          'type (${ar ? 'ar' : 'en'})', (tester) async {
        await _pumpReports(
          tester,
          _Repo([
            _report('rep-cbc4', name: 'cbc4', date: '2026-10-14'),
            _report('rep-cbc3', name: 'cbc3', date: '2026-10-02'),
            _report('rep-named', name: 'CBC report', date: '2026-09-20'),
          ]),
          locale: Locale(ar ? 'ar' : 'en'),
        );

        final label = ar ? 'تعداد الدم الكامل' : 'Complete Blood Count';
        for (final id in ['rep-cbc4', 'rep-cbc3']) {
          final line = find.byKey(ValueKey('report-panels-$id'));
          expect(line, findsOneWidget, reason: id);
          expect(rawText(tester, line), bidiIsolate(label));
        }
        expect(
          find.byKey(const ValueKey('report-panels-rep-named')),
          findsNothing,
        );
      });
    }

    testWidgets('empty name falls back to the panel label', (tester) async {
      await _pumpReports(
        tester,
        _Repo([_report('rep-x', name: '', type: 'KFT')]),
      );

      expect(
        find.descendant(
          of: find.byKey(const ValueKey('report-name-rep-x')),
          matching: find.text('Kidney Function'),
        ),
        findsOneWidget,
      );
    });

    for (final direction in bothDirections) {
      testWidgets('row layout follows ${direction.name}', (tester) async {
        final ar = direction == TextDirection.rtl;
        await _pumpReports(
          tester,
          _Repo([
            _report('rep-1', name: 'Annual Lab Report', status: 'FAILED'),
          ]),
          locale: ar ? _ar : _en,
        );

        final card = tester.getRect(
          find.byKey(const ValueKey('report-card-rep-1')),
        );
        final tile = tester.getRect(
          find.byKey(const ValueKey('report-panel-icon-rep-1')),
        );
        final chevronFinder = find.descendant(
          of: find.byKey(const ValueKey('report-card-rep-1')),
          matching: find.byIcon(Icons.chevron_right_rounded),
        );
        final chevron = tester.getRect(chevronFinder);
        final chip = tester.getRect(
          find.byKey(const ValueKey('report-status-FAILED')),
        );

        if (ar) {
          expect(tile.center.dx, greaterThan(card.center.dx));
          expect(chevron.center.dx, lessThan(card.center.dx));
          expect(chip.center.dx, greaterThan(chevron.center.dx));
        } else {
          expect(tile.center.dx, lessThan(card.center.dx));
          expect(chevron.center.dx, greaterThan(card.center.dx));
          expect(chip.center.dx, lessThan(chevron.center.dx));
        }
        // The chevron mirrors itself (matchTextDirection), never manually.
        expect(isIconMirrored(tester, chevronFinder), ar);

        // An English name in Arabic keeps its own direction.
        final name = tester.widget<Text>(
          find.descendant(
            of: find.byKey(const ValueKey('report-name-rep-1')),
            matching: find.byType(Text),
          ),
        );
        expect(name.textDirection, TextDirection.ltr);
        expect(
          rawText(tester, find.byKey(const ValueKey('report-date-rep-1'))),
          startsWith(kFirstStrongIsolate),
        );
      });
    }
  });

  group('states', () {
    testWidgets('loading shows skeleton rows under the header', (tester) async {
      final completer = Completer<GetMedicalReportsResponse>();
      await _pumpReports(
        tester,
        _Repo(const [], pending: completer),
        settle: false,
      );

      expect(find.byKey(const ValueKey('reports-header')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('reports-upload-button')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('reports-loading-skeleton')),
        findsOneWidget,
      );
      expect(find.byType(CircularProgressIndicator), findsNothing);

      completer.complete(
        GetMedicalReportsResponse(reports: [_completedReports().first]),
      );
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('reports-loading-skeleton')),
        findsNothing,
      );
      expect(find.text('Lipid panel'), findsOneWidget);
    });

    testWidgets('error shows the error state and retry reloads', (
      tester,
    ) async {
      final repository = _Repo([_completedReports().first], failFirst: true);
      await _pumpReports(tester, repository);

      expect(find.text('Unable to load reports.'), findsOneWidget);
      expect(find.text('Try again.'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('reports-retry-button')));
      await tester.pumpAndSettle();

      expect(repository.callCount, 2);
      expect(find.text('Lipid panel'), findsOneWidget);
      expect(find.text('Unable to load reports.'), findsNothing);
    });

    testWidgets('empty state with its texts and the upload action', (
      tester,
    ) async {
      await _pumpReports(tester, _Repo(const []));

      expect(find.byKey(const ValueKey('reports-empty-state')), findsOneWidget);
      expect(find.text('No reports yet'), findsOneWidget);
      expect(
        find.text('Upload a medical report to see it here.'),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('reports-upload-button')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('reports-panel-filter')), findsNothing);
    });

    testWidgets('pull to refresh refetches', (tester) async {
      final repository = _Repo(_completedReports());
      await _pumpReports(tester, repository);

      await tester.fling(
        find.byKey(const ValueKey('reports-list')),
        const Offset(0, 400),
        1000,
      );
      await tester.pumpAndSettle();

      expect(repository.callCount, 2);
    });

    testWidgets('route return and app resume silently refresh reports', (
      tester,
    ) async {
      await _useSurface(tester);
      final repository = _Repo(_completedReports());
      final router = GoRouter(
        initialLocation: AppRoutes.reports,
        observers: [appRouteObserver],
        routes: [
          GoRoute(
            path: AppRoutes.reports,
            builder: (_, _) => const ReportsPage(),
          ),
          GoRoute(
            path: '/covered',
            builder: (_, _) => const Scaffold(body: Text('covered')),
          ),
        ],
      );
      addTearDown(router.dispose);

      await tester.pumpWidget(_app(repository, router: router));
      await tester.pumpAndSettle();
      expect(repository.callCount, 1);

      router.push('/covered');
      await tester.pumpAndSettle();
      expect(repository.callCount, 1);
      router.pop();
      await tester.pumpAndSettle();
      expect(repository.callCount, 2);
      expect(find.text('Lipid panel'), findsOneWidget);

      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
      await tester.pump();
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
      await tester.pumpAndSettle();
      expect(repository.callCount, 3);
    });
  });

  testWidgets('header uses the shared page header component', (tester) async {
    await _pumpReports(tester, _Repo(_completedReports()));
    final header = tester.widget<AppPageHeader>(
      find.byKey(const ValueKey('reports-header')),
    );
    expect(header.showBack, isFalse);
    expect(header.title, isNull);
  });
}

AppChoiceChip _chip(WidgetTester tester, String key) =>
    tester.widget<AppChoiceChip>(find.byKey(ValueKey(key)));

Future<void> _useSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Future<void> _pumpReports(
  WidgetTester tester,
  ReportsRepository repository, {
  Locale locale = _en,
  bool settle = true,
}) async {
  await _useSurface(tester);
  await tester.pumpWidget(_app(repository, locale: locale));
  if (settle) {
    await tester.pumpAndSettle();
  } else {
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
  }
}

Future<void> _pumpRouter(WidgetTester tester, ReportsRepository repo) async {
  await _useSurface(tester);
  final router = GoRouter(
    initialLocation: AppRoutes.reports,
    routes: [
      GoRoute(path: AppRoutes.reports, builder: (_, _) => const ReportsPage()),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) => const Scaffold(body: Text('Upload destination')),
      ),
      GoRoute(
        path: AppRoutes.reportDetailsPath,
        builder: (_, state) =>
            Scaffold(body: Text('Details ${state.pathParameters['reportId']}')),
      ),
    ],
  );
  addTearDown(router.dispose);
  await tester.pumpWidget(_app(repo, router: router));
  await tester.pumpAndSettle();
}

Widget _app(
  ReportsRepository repository, {
  GoRouter? router,
  Locale locale = _en,
}) {
  return ProviderScope(
    overrides: [
      reportsRepositoryProvider.overrideWith((ref) => repository),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: router == null
        ? MaterialApp(
            locale: locale,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: const ReportsPage(),
          )
        : MaterialApp.router(
            locale: locale,
            routerConfig: router,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
          ),
  );
}

/// Completed reports covering five panel types (no animated chip, so the
/// tests can settle).
List<MedicalReportSummary> _completedReports() {
  return [
    _report(
      'rep-lipid',
      name: 'Lipid panel',
      type: 'LIPID_PROFILE',
      detected: ['LIPID_PROFILE'],
      date: '2026-10-14',
    ),
    _report(
      'rep-mixed',
      name: 'Annual Lab Report',
      type: 'MIXED',
      detected: ['LFT', 'KFT', 'BLOOD_GLUCOSE'],
      date: '2026-10-02',
    ),
    _report(
      'rep-cbc',
      name: 'CBC report',
      type: 'CBC',
      detected: ['CBC'],
      date: '2026-09-28',
    ),
    _report('rep-kft', name: 'Kidney panel', type: 'KFT', date: '2026-09-20'),
  ];
}

MedicalReportSummary _report(
  String id, {
  required String name,
  String type = 'CBC',
  List<String> detected = const [],
  String status = 'COMPLETED',
  String date = '2026-10-14',
}) {
  return MedicalReportSummary(
    reportId: id,
    reportName: name,
    reportType: type,
    detectedReportTypes: detected,
    status: status,
    reportDate: date,
    uploadedAt: '${date}T12:00:00Z',
  );
}

/// Counts list requests; can hold the first request open or fail it.
class _Repo implements ReportsRepository {
  _Repo(this.reports, {this.pending, this.failFirst = false});

  final List<MedicalReportSummary> reports;
  final Completer<GetMedicalReportsResponse>? pending;
  final bool failFirst;
  int callCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    callCount += 1;
    if (callCount == 1 && pending != null) return pending!.future;
    if (callCount == 1 && failFirst) throw Exception('reports failed');
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) =>
      throw UnimplementedError();

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) =>
      throw UnimplementedError();

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) =>
      throw UnimplementedError();

  @override
  Future<void> deleteReport(String reportId) => throw UnimplementedError();

  @override
  Future<ReportFileResponse> getReportFile(String reportId) =>
      throw UnimplementedError();

  @override
  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) => throw UnimplementedError();
}
