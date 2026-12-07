import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/alerts/data/models/get_alerts_response.dart';
import 'package:mobile/features/alerts/data/repositories/alerts_repository.dart';
import 'package:mobile/features/alerts/presentation/providers/alerts_providers.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/data/repositories/meal_analysis_repository.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/reports/data/models/biomarker_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

/// Records where the dashboard navigated and with which `extra`.
class NavLog {
  final List<String> locations = [];
  Object? lastExtra;

  String? get last => locations.isEmpty ? null : locations.last;
}

/// Pumps [child] at `/dashboard` inside a router whose other routes are
/// stubs that log their location (and `extra`) into [log].
Future<NavLog> pumpDashboardSection(
  WidgetTester tester,
  Widget child, {
  Locale locale = const Locale('en'),
  List<Override> overrides = const [],
  ReportsRepository? reportsRepository,
  String? mealUserId,
  Size surface = const Size(400, 1400),
}) async {
  tester.view.physicalSize = surface;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final log = NavLog();
  Widget stub(GoRouterState state) {
    log.locations.add(state.uri.toString());
    log.lastExtra = state.extra;
    return Scaffold(body: Text('route:${state.uri}'));
  }

  final router = GoRouter(
    initialLocation: AppRoutes.dashboard,
    routes: [
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => Scaffold(
          body: SingleChildScrollView(
            padding: const EdgeInsets.all(18),
            child: child,
          ),
        ),
      ),
      for (final path in [
        AppRoutes.healthScoreDetails,
        AppRoutes.aiChat,
        AppRoutes.trends,
        AppRoutes.devices,
        AppRoutes.reportsUpload,
        AppRoutes.meals,
        AppRoutes.alerts,
        AppRoutes.profile,
        AppRoutes.profileEdit,
        AppRoutes.reportBiomarkerDetailsPath,
        AppRoutes.reportDetailsPath,
      ])
        GoRoute(path: path, builder: (_, state) => stub(state)),
    ],
  );
  addTearDown(router.dispose);

  await tester.pumpWidget(
    ProviderScope(
      // Fresh scope per pump: overrides may differ between pumps.
      key: UniqueKey(),
      overrides: [
        reportsRepositoryProvider.overrideWith(
          (ref) => reportsRepository ?? FakeReportsRepository(),
        ),
        alertsRepositoryProvider.overrideWith((ref) => FakeAlertsRepository()),
        mealUserIdProvider.overrideWith((ref) => mealUserId),
        ...overrides,
      ],
      child: MaterialApp.router(
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        routerConfig: router,
      ),
    ),
  );
  await tester.pumpAndSettle();
  return log;
}

/// BMI 100 · LIPIDS 20 · GLUCOSE 100 → score 73 (backend values).
const defaultScoreBasis = [
  ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 100),
  ScoreBasisItemModel(component: 'LIPIDS', status: 'USED', points: 20),
  ScoreBasisItemModel(component: 'GLUCOSE', status: 'USED', points: 100),
];

HealthSummaryModel dashboardSummary({
  int? healthScore = 73,
  String overallStatus = 'ATTENTION',
  List<ScoreBasisItemModel> scoreBasis = defaultScoreBasis,
  String? latestReportId = 'rep-1',
  String? latestReportDate = '2026-11-20',
  List<BiomarkerHighlightModel> latestBiomarkers = const [],
  List<ConnectedDeviceSummaryModel> connectedDevices = const [],
  String? lastSensorSync,
}) {
  return HealthSummaryModel(
    healthScore: healthScore,
    overallStatus: overallStatus,
    latestSummary: 'Backend summary.',
    scoreBasis: scoreBasis,
    latestReportId: latestReportId,
    latestReportDate: latestReportDate,
    latestBiomarkers: latestBiomarkers,
    connectedDevices: connectedDevices,
    lastSensorSync: lastSensorSync,
  );
}

BiomarkerHighlightModel highlight(
  String code,
  String flag, {
  String value = '10',
  String comparator = '',
  String unit = 'mg/dL',
  String? displayName,
  String reportId = 'rep-1',
  String reportDate = '2026-11-20',
}) {
  return BiomarkerHighlightModel(
    code: code,
    displayName: displayName ?? 'Name $code',
    value: value,
    valueComparator: comparator,
    unit: unit,
    flag: flag,
    sourceReportId: reportId,
    reportDate: reportDate,
  );
}

ConnectedDeviceSummaryModel device({
  String status = 'CONNECTED',
  String lastSyncAt = '',
}) {
  return ConnectedDeviceSummaryModel(
    deviceId: 'device-1',
    deviceName: 'RepoCare Band',
    lastSyncAt: lastSyncAt,
    status: status,
  );
}

SensorReadingModel reading(
  String type,
  Object? value,
  String unit, {
  String quality = 'VALID',
}) {
  return SensorReadingModel(
    readingId: 'reading-$type',
    deviceId: 'device-1',
    deviceName: 'RepoCare Band',
    readingType: type,
    value: value,
    unit: unit,
    quality: quality,
    source: 'device',
    recordedAt: '2026-11-20T08:00:00Z',
    receivedAt: '2026-11-20T08:01:00Z',
    syncBatchId: 'batch-1',
  );
}

BiomarkerResponse reportBiomarker(
  String code, {
  double? value = 1315,
  double? referenceMin = 0,
  double? referenceMax = 150,
  String referenceRule = 'RANGE',
  String? comparator,
  String panelType = 'LIPID_PROFILE',
  String flag = 'HIGH',
}) {
  return BiomarkerResponse(
    code: code,
    displayName: 'Name $code',
    panelType: panelType,
    referenceRule: referenceRule,
    order: 0,
    value: value,
    valueComparator: comparator,
    unit: 'mg/dL',
    referenceMin: referenceMin,
    referenceMax: referenceMax,
    flag: flag,
  );
}

/// Reports fake: list + one report's details (or a failure).
class FakeReportsRepository implements ReportsRepository {
  FakeReportsRepository({
    this.reports = const [],
    this.biomarkers = const [],
    this.failReport = false,
  });

  final List<MedicalReportSummary> reports;
  final List<BiomarkerResponse> biomarkers;
  final bool failReport;
  int reportCalls = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) async {
    reportCalls++;
    if (failReport) throw Exception('report details failed');
    return GetMedicalReportResponse(
      reportId: reportId,
      reportName: 'Lipid panel',
      reportType: 'LIPID_PROFILE',
      detectedReportTypes: const ['LIPID_PROFILE'],
      status: 'COMPLETED',
      reportDate: '2026-11-20',
      uploadedAt: '2026-11-20T10:00:00Z',
      biomarkers: biomarkers,
    );
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class FakeAlertsRepository implements AlertsRepository {
  @override
  Future<GetAlertsResponse> getAlerts() async =>
      const GetAlertsResponse(alerts: []);

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class FakeMealRepository implements MealAnalysisRepository {
  FakeMealRepository(this.meals, {this.fail = false});

  final List<MealAnalysis> meals;
  final bool fail;

  @override
  Future<List<MealAnalysis>> list() async {
    if (fail) throw Exception('meals failed');
    return meals;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

MealAnalysis meal(String id, DateTime createdAt, {int? calories}) {
  return MealAnalysis(
    mealId: id,
    status: 'COMPLETED',
    detectedFoods: const [],
    createdAt: createdAt,
    updatedAt: createdAt,
    estimatedCalories: calories,
    riskLevel: 'LOW',
  );
}
