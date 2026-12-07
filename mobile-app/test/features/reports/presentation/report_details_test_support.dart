import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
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
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/reports/presentation/services/report_polling_scheduler.dart';
import 'package:mobile/l10n/app_localizations.dart';

/// Removes bidi isolate / embedding marks (U+2066…U+2069) from [text].
String stripBidi(String text) =>
    text.replaceAll(RegExp('[\u2066\u2067\u2068\u2069]'), '');

/// Finds a [Text] (plain or rich) whose text, without bidi marks, is [text].
Finder findPlainText(String text) => find.byWidgetPredicate((widget) {
  if (widget is! Text) return false;
  final value = widget.data ?? widget.textSpan?.toPlainText();
  return value != null && stripBidi(value) == text;
}, description: 'text "$text" (ignoring bidi marks)');

/// The raw string (with bidi marks) of the [Text] found by [finder].
String rawText(WidgetTester tester, Finder finder) {
  final widget = tester.widget(finder);
  if (widget is BidiText) return widget.plainText;
  final text = widget as Text;
  return text.data ?? text.textSpan!.toPlainText();
}

/// A tall surface so a whole report fits without scrolling.
Future<void> useTallSurface(
  WidgetTester tester, {
  Size size = const Size(400, 2600),
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

/// Pumps the report screen. With [settle] false only a few frames are
/// pumped (needed while a skeleton or progress indicator animates).
Future<void> pumpReportDetails(
  WidgetTester tester, {
  required GetMedicalReportResponse report,
  Object? insightResult,
  ReportsRepository? repository,
  Locale? locale,
  bool settle = true,
}) async {
  // A fresh ProviderScope each time: no cached report from a previous pump.
  await tester.pumpWidget(const SizedBox.shrink());
  await tester.pumpWidget(
    reportsTestApp(
      repository:
          repository ??
          FakeReportsRepository(report: report, insightResult: insightResult),
      child: ReportDetailsPage(reportId: report.reportId),
      locale: locale,
    ),
  );
  await settleOrPump(tester, settle);
}

/// Pumps the biomarker screen for [biomarkerCode].
Future<void> pumpBiomarkerDetails(
  WidgetTester tester, {
  required GetMedicalReportResponse report,
  String biomarkerCode = 'HGB',
  Object? insightResult,
  ReportsRepository? repository,
  Locale? locale,
  bool settle = true,
}) async {
  await tester.pumpWidget(const SizedBox.shrink());
  await tester.pumpWidget(
    reportsTestApp(
      repository:
          repository ??
          FakeReportsRepository(report: report, insightResult: insightResult),
      child: BiomarkerDetailsPage(
        reportId: report.reportId,
        biomarkerCode: biomarkerCode,
      ),
      locale: locale,
    ),
  );
  await settleOrPump(tester, settle);
}

Future<void> settleOrPump(WidgetTester tester, bool settle) async {
  if (settle) {
    await tester.pumpAndSettle();
  } else {
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
    await tester.pump(const Duration(milliseconds: 50));
  }
}

/// Router with the report screens, the file viewer, the reports list and a
/// chat destination that records the launch intent in [onChat].
GoRouter reportsTestRouter({
  required String initialLocation,
  void Function(ChatLaunchIntent intent)? onChat,
}) {
  return GoRouter(
    initialLocation: initialLocation,
    routes: [
      GoRoute(
        path: AppRoutes.reports,
        builder: (_, _) => const Scaffold(body: Text('History')),
      ),
      GoRoute(
        path: AppRoutes.reportDetailsPath,
        builder: (_, state) =>
            ReportDetailsPage(reportId: state.pathParameters['reportId']!),
      ),
      GoRoute(
        path: AppRoutes.reportBiomarkerDetailsPath,
        builder: (_, state) => BiomarkerDetailsPage(
          reportId: state.pathParameters['reportId']!,
          biomarkerCode: state.pathParameters['biomarkerCode']!,
        ),
      ),
      GoRoute(
        path: AppRoutes.reportFilePath,
        builder: (_, _) => const Scaffold(body: Text('Original file viewer')),
      ),
      GoRoute(
        path: AppRoutes.aiChat,
        builder: (_, state) {
          onChat?.call(state.extra! as ChatLaunchIntent);
          return const Scaffold(body: Text('Chat destination'));
        },
      ),
    ],
  );
}

Widget reportsTestApp({
  required ReportsRepository repository,
  GoRouter? router,
  Widget? child,
  Locale? locale,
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
            locale: locale,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: child,
          )
        : MaterialApp.router(
            locale: locale,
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

GetMedicalReportResponse completedReport({
  String reportId = 'rep-1',
  String reportName = 'Annual Lab Report',
  String status = 'COMPLETED',
  String reportType = 'CBC',
  List<String> detectedReportTypes = const ['CBC'],
  List<Map<String, dynamic>>? biomarkers,
}) {
  return GetMedicalReportResponse.fromJson({
    'reportId': reportId,
    'reportName': reportName,
    'reportType': reportType,
    'detectedReportTypes': detectedReportTypes,
    'status': status,
    'reportDate': '2026-09-16',
    'uploadedAt': '2026-09-16T12:00:00Z',
    'processedAt': status == 'COMPLETED' ? '2026-09-16T12:01:00Z' : null,
    'biomarkers': biomarkers ?? [biomarkerJson()],
  });
}

Map<String, dynamic> biomarkerJson({
  String code = 'HGB',
  String displayName = 'Hemoglobin',
  String panelType = 'CBC',
  double? value = 14.2,
  String? comparator = 'EQ',
  String? unit = 'g/dL',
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

ReportInsightResponse insightResponse({
  List<Map<String, dynamic>> findings = const [],
  List<Map<String, dynamic>> explanations = const [],
  String language = 'en',
  String summary = 'Backend summary.',
  String sourceAttribution = 'Source: MedlinePlus.',
  String? recommendedFollowUp = 'Backend recommended follow-up.',
}) {
  return ReportInsightResponse.fromJson({
    'insightId': 'insight-1',
    'reportId': 'rep-1',
    'language': language,
    'summary': summary,
    'biomarkerExplanations': explanations,
    'abnormalFindings': findings,
    'recommendedFollowUp': recommendedFollowUp,
    'sourceAttribution': sourceAttribution,
    'knowledgeVersion': 'RC_INSIGHTS_V1',
    'generatedAt': '2026-09-16T12:02:00Z',
    'updatedAt': '2026-09-16T12:02:00Z',
  });
}

Map<String, dynamic> explanationJson(
  String code, {
  String? flag,
  String about = '',
  String meaning = '',
}) {
  return {
    'code': code,
    'displayName': 'Backend name differs',
    'flag': flag,
    'about': about,
    'meaning': meaning,
  };
}

Map<String, dynamic> findingJson(
  String code,
  String message, {
  String flag = 'HIGH',
}) {
  return {
    'biomarkerCode': code,
    'displayName': 'Backend name differs',
    'flag': flag,
    'message': message,
  };
}

/// In-memory repository. [insightResult] may be a [ReportInsightResponse],
/// an [Exception] to throw, or a [Completer] whose future is returned (to
/// hold the insight in its loading state).
class FakeReportsRepository implements ReportsRepository {
  FakeReportsRepository({
    required this.report,
    this.reportAfterRetry,
    this.insightResult,
    this.failReports = false,
    this.reportCompleter,
  });

  final GetMedicalReportResponse report;
  final GetMedicalReportResponse? reportAfterRetry;
  final Object? insightResult;

  /// While true, report requests throw.
  bool failReports;

  /// When set, report requests wait for it (page loading state).
  final Completer<GetMedicalReportResponse>? reportCompleter;

  String? lastReportId;
  int reportCallCount = 0;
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
    reportCallCount += 1;
    if (reportCompleter != null) return reportCompleter!.future;
    if (failReports) {
      throw Exception('network');
    }
    if (retryCallCount > 0 && reportAfterRetry != null) {
      return reportAfterRetry!;
    }

    return report;
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) async {
    final result = insightResult;
    if (result is Completer<ReportInsightResponse>) {
      return result.future;
    }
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
