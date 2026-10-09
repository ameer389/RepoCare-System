import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/core/routing/app_router.dart';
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
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets(
    'reports appear as cards with names, dates, detected types, pills, and active nav',
    (tester) async {
      await _setReportsSurface(tester);

      await tester.pumpWidget(_reportsApp(_FakeReportsRepository(_reports())));
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('report-card-rep-lipid')),
        findsOneWidget,
      );
      expect(find.text('Lipid panel'), findsOneWidget);
      expect(find.text('Oct 14, 2026'), findsOneWidget);
      expect(find.text('Lipid Profile'), findsOneWidget);

      expect(find.text('Annual Lab Report'), findsOneWidget);
      expect(find.text('Oct 2, 2026'), findsOneWidget);
      expect(find.text('LFT • KFT • Blood Glucose'), findsOneWidget);

      expect(find.text('Complete Blood Count'), findsOneWidget);
      expect(find.text('Kidney Function'), findsOneWidget);
      expect(find.text('Completed'), findsWidgets);
      expect(find.text('Processing'), findsOneWidget);
      expect(find.text('Failed'), findsOneWidget);
      expect(find.text('Unsupported'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('bottom-nav-reports-true')),
        findsOneWidget,
      );
    },
  );

  testWidgets('empty state works', (tester) async {
    await _setReportsSurface(tester);

    await tester.pumpWidget(_reportsApp(_FakeReportsRepository(const [])));
    await tester.pumpAndSettle();

    expect(find.text('No reports yet'), findsOneWidget);
    expect(
      find.text('Upload a medical report to see it here.'),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('reports-upload-button')), findsOneWidget);
  });

  testWidgets('loading state works', (tester) async {
    await _setReportsSurface(tester);
    final completer = Completer<GetMedicalReportsResponse>();

    await tester.pumpWidget(
      _reportsApp(_CompleterReportsRepository(completer)),
    );
    await tester.pump();

    expect(find.text('Reports'), findsWidgets);
    expect(find.byKey(const ValueKey('reports-upload-button')), findsOneWidget);
    expect(find.byType(CircularProgressIndicator), findsOneWidget);

    completer.complete(GetMedicalReportsResponse(reports: [_reports().first]));
  });

  testWidgets('error and retry work', (tester) async {
    await _setReportsSurface(tester);
    final repository = _RetryReportsRepository(_reports().first);

    await tester.pumpWidget(_reportsApp(repository));
    await tester.pump();
    repository.failFirstRequest();
    await tester.pumpAndSettle();

    expect(find.text('Unable to load reports.'), findsOneWidget);
    expect(find.text('Try again.'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(repository.callCount, 2);
    expect(find.text('Lipid panel'), findsOneWidget);
    expect(find.text('Unable to load reports.'), findsNothing);
  });

  testWidgets('route return and app resume silently refresh reports', (
    tester,
  ) async {
    await _setReportsSurface(tester);
    final repository = _CountingReportsRepository(_reports());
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

    await tester.pumpWidget(_reportsRouterApp(repository, router));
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
}

Future<void> _setReportsSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _reportsApp(ReportsRepository reportsRepository) {
  return ProviderScope(
    overrides: [
      reportsRepositoryProvider.overrideWith((ref) => reportsRepository),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: const MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: ReportsPage(),
    ),
  );
}

Widget _reportsRouterApp(ReportsRepository reportsRepository, GoRouter router) {
  return ProviderScope(
    overrides: [
      reportsRepositoryProvider.overrideWith((ref) => reportsRepository),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

List<MedicalReportSummary> _reports() {
  return [
    _report(
      reportId: 'rep-lipid',
      reportName: 'Lipid panel',
      reportType: 'LIPID_PROFILE',
      detectedReportTypes: const ['LIPID_PROFILE'],
      status: 'COMPLETED',
      reportDate: '2026-10-14',
    ),
    _report(
      reportId: 'rep-mixed',
      reportName: 'Annual Lab Report',
      reportType: 'MIXED',
      detectedReportTypes: const ['LFT', 'KFT', 'BLOOD_GLUCOSE'],
      status: 'COMPLETED',
      reportDate: '2026-10-02',
    ),
    _report(
      reportId: 'rep-cbc',
      reportName: 'CBC report',
      reportType: 'CBC',
      detectedReportTypes: const ['CBC'],
      status: 'PROCESSING',
      reportDate: '2026-09-28',
    ),
    _report(
      reportId: 'rep-kft',
      reportName: 'KFT report',
      reportType: 'KFT',
      detectedReportTypes: const [],
      status: 'FAILED',
      reportDate: '2026-09-20',
    ),
    _report(
      reportId: 'rep-unsupported',
      reportName: 'Clinic visit summary',
      reportType: 'MIXED',
      detectedReportTypes: const [],
      status: 'UNSUPPORTED',
      reportDate: '2026-08-10',
    ),
  ];
}

MedicalReportSummary _report({
  required String reportId,
  required String reportName,
  required String reportType,
  required List<String> detectedReportTypes,
  required String status,
  required String reportDate,
}) {
  return MedicalReportSummary(
    reportId: reportId,
    reportName: reportName,
    reportType: reportType,
    detectedReportTypes: detectedReportTypes,
    status: status,
    reportDate: reportDate,
    uploadedAt: '${reportDate}T12:00:00Z',
  );
}

class _FakeReportsRepository implements ReportsRepository {
  const _FakeReportsRepository(this.reports);

  final List<MedicalReportSummary> reports;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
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

class _CountingReportsRepository implements ReportsRepository {
  _CountingReportsRepository(this.reports);

  final List<MedicalReportSummary> reports;
  int callCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    callCount += 1;
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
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

class _CompleterReportsRepository implements ReportsRepository {
  const _CompleterReportsRepository(this.completer);

  final Completer<GetMedicalReportsResponse> completer;

  @override
  Future<GetMedicalReportsResponse> getReports() {
    return completer.future;
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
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

class _RetryReportsRepository implements ReportsRepository {
  _RetryReportsRepository(this.retryReportSummary);

  final MedicalReportSummary retryReportSummary;
  final Completer<GetMedicalReportsResponse> firstRequest = Completer();
  int callCount = 0;

  void failFirstRequest() {
    firstRequest.completeError(Exception('reports failed'));
  }

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    callCount += 1;

    if (callCount == 1) {
      return firstRequest.future;
    }

    return GetMedicalReportsResponse(reports: [retryReportSummary]);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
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
