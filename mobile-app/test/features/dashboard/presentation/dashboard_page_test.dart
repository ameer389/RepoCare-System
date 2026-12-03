import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_request_model.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_response_model.dart';
import 'package:mobile/features/authentication/data/models/current_user_model.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/data/repositories/dashboard_repository.dart';
import 'package:mobile/features/dashboard/presentation/pages/dashboard_page.dart';
import 'package:mobile/features/dashboard/presentation/providers/dashboard_providers.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('Health Score card opens details and back returns Home', (
    tester,
  ) async {
    await tester.pumpWidget(
      _dashboardRouterApp(
        _FakeDashboardRepository(summary: _summary(healthScore: null)),
        reportsRepository: const _FakeReportsRepository([]),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('heart-score-card')));
    await tester.pumpAndSettle();
    expect(find.text('Heart details route'), findsOneWidget);
    final router = GoRouter.of(
      tester.element(find.text('Heart details route')),
    );
    router.pop();
    await tester.pumpAndSettle();
    expect(find.byType(DashboardPage), findsOneWidget);
  });

  testWidgets('Dashboard shows incomplete state when healthScore is null', (
    tester,
  ) async {
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(summary: _summary(healthScore: null)),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Score unavailable'), findsOneWidget);
    expect(
      find.text('Overall status: Insufficient status data'),
      findsOneWidget,
    );
    expect(find.text('0'), findsNothing);
  });

  testWidgets('Dashboard shows only available reading cards', (tester) async {
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(
          readings: [
            _reading('heartRate', 74, 'bpm'),
            _reading('glucose', 112, 'mg/dL'),
          ],
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('HEART RATE'), findsOneWidget);
    expect(find.text('GLUCOSE'), findsOneWidget);
    expect(find.text('SPO₂'), findsNothing);
    expect(find.text('STRESS'), findsNothing);
  });

  testWidgets('Dashboard does not show fake empty cards for missing types', (
    tester,
  ) async {
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(readings: [_reading('heartRate', 74, 'bpm')]),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('HEART RATE'), findsOneWidget);
    expect(find.text('Connect more devices'), findsOneWidget);
    expect(find.text('GLUCOSE'), findsNothing);
    expect(find.text('SPO₂'), findsNothing);
  });

  testWidgets('Dashboard shows no readings empty state', (tester) async {
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(readings: const [])),
    );
    await tester.pumpAndSettle();

    expect(find.text('No connected readings yet'), findsOneWidget);
    expect(
      find.text('Connect a device to see your latest vitals here.'),
      findsOneWidget,
    );
  });

  testWidgets('Quick action cards render', (tester) async {
    await tester.pumpWidget(_dashboardApp(_FakeDashboardRepository()));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.text('Upload report'), 300);

    expect(find.text('Upload report'), findsOneWidget);
    expect(find.text('Ask repoCare'), findsOneWidget);
    expect(find.text('Meal analysis'), findsOneWidget);
  });

  testWidgets('Bottom navigation renders', (tester) async {
    await tester.pumpWidget(_dashboardApp(_FakeDashboardRepository()));
    await tester.pumpAndSettle();

    expect(find.text('Home'), findsOneWidget);
    expect(find.text('Reports'), findsOneWidget);
    // Ask is the raised centre button: no visible label, semantics only.
    expect(find.byKey(const ValueKey('bottom-nav-ask-false')), findsOneWidget);
    expect(find.text('Devices'), findsOneWidget);
    expect(find.text('Profile'), findsOneWidget);
  });

  testWidgets(
    'Dashboard bottom navigation shows Profile badge when optional details are missing',
    (tester) async {
      await tester.pumpWidget(
        _dashboardApp(
          _FakeDashboardRepository(),
          profileRepository: _FakeProfileRepository(
            profile: _profile(
              allergies: const [],
              medications: const ['Vitamin D'],
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('profile-optional-details-badge')),
        findsOneWidget,
      );
    },
  );

  testWidgets('Dashboard shows readings section error without blanking page', (
    tester,
  ) async {
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(failReadings: true)),
    );
    await tester.pumpAndSettle();

    expect(find.text('Health Score'), findsOneWidget);
    expect(find.text('Unable to load latest readings'), findsOneWidget);
    expect(find.text('Unable to load dashboard'), findsNothing);
  });

  testWidgets('Latest Report keeps empty state when reports are empty', (
    tester,
  ) async {
    await _setDashboardSurface(tester);
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(),
        reportsRepository: const _FakeReportsRepository([]),
      ),
    );
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.text('No reports yet'), 300);

    expect(find.text('No reports yet'), findsOneWidget);
    expect(
      find.text('Upload a medical report to see insights here.'),
      findsOneWidget,
    );
  });

  testWidgets('Latest Report shows latest report and opens details route', (
    tester,
  ) async {
    await _setDashboardSurface(tester);
    await tester.pumpWidget(
      _dashboardRouterApp(
        _FakeDashboardRepository(),
        reportsRepository: _FakeReportsRepository([
          _report(
            reportId: 'rep-latest',
            reportName: 'Latest lipid panel',
            reportType: 'LIPID_PROFILE',
            detectedReportTypes: const ['LIPID_PROFILE'],
            status: 'COMPLETED',
            reportDate: '2026-09-14',
          ),
          _report(
            reportId: 'rep-older',
            reportName: 'Older CBC report',
            reportType: 'CBC',
            detectedReportTypes: const ['CBC'],
            status: 'FAILED',
            reportDate: '2026-09-02',
          ),
        ]),
      ),
    );
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.text('Latest lipid panel'), 300);

    expect(find.text('Latest lipid panel'), findsOneWidget);
    expect(
      find.text('Lipid Profile • Sep 14, 2026 • Completed'),
      findsOneWidget,
    );
    expect(find.text('Older CBC report'), findsNothing);

    final card = find.byKey(const ValueKey('latest-report-card-rep-latest'));
    await tester.tap(find.descendant(of: card, matching: find.byType(InkWell)));
    await tester.pumpAndSettle();

    expect(find.text('Details rep-latest'), findsOneWidget);
  });

  testWidgets('Dashboard replaces the old entries with real Health Trends', (
    tester,
  ) async {
    await _setDashboardSurface(tester);
    final trends = _FakeTrendsRepository(_previewResponse());
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(), trendsRepository: trends),
    );
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Health Trends'), 300);

    expect(find.text('Top insights'), findsNothing);
    expect(find.text('View Trends'), findsNothing);
    expect(find.text('Health Trends'), findsOneWidget);
    expect(find.text('37.5 g/dL'), findsOneWidget);
    expect(find.text('Backend summary.'), findsOneWidget);
    expect(find.text('Health Score'), findsOneWidget);
    expect(trends.calls, 1);
  });

  testWidgets(
    'Trends error stays within Dashboard and retry restores preview',
    (tester) async {
      await _setDashboardSurface(tester);
      final trends = _FakeTrendsRepository(_previewResponse(), failFirst: true);
      await tester.pumpWidget(
        _dashboardApp(_FakeDashboardRepository(), trendsRepository: trends),
      );
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('Health Trends'), 300);

      expect(find.text('Unable to load trends'), findsOneWidget);
      expect(find.text('Health Score'), findsOneWidget);
      expect(find.text('Unable to load dashboard'), findsNothing);
      await tester.tap(find.text('Retry'));
      await tester.pumpAndSettle();
      expect(find.text('37.5 g/dL'), findsOneWidget);
      expect(trends.calls, 2);
    },
  );

  testWidgets('Dashboard refreshes Trends on resume without dropping cards', (
    tester,
  ) async {
    await _setDashboardSurface(tester);
    final next = Completer<GetTrendsResponse>();
    final trends = _FakeTrendsRepository(
      _previewResponse(),
      secondResponse: next.future,
    );
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(), trendsRepository: trends),
    );
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Health Trends'), 300);
    expect(trends.calls, 1);

    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pump();
    expect(trends.calls, 2);
    expect(find.text('37.5 g/dL'), findsOneWidget);
    next.completeError(Exception('offline'));
    await tester.pumpAndSettle();
    expect(find.text('37.5 g/dL'), findsOneWidget);
    expect(find.text('Unable to load dashboard'), findsNothing);
  });

  testWidgets('manual Dashboard refresh reuses the Trends controller', (
    tester,
  ) async {
    await _setDashboardSurface(tester);
    final trends = _FakeTrendsRepository(_previewResponse());
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(), trendsRepository: trends),
    );
    await tester.pumpAndSettle();
    expect(trends.calls, 1);

    await tester.drag(find.byType(ListView), const Offset(0, 500));
    await tester.pumpAndSettle();
    expect(trends.calls, 2);
  });

  testWidgets('Dashboard hides previous account Trends immediately', (
    tester,
  ) async {
    await _setDashboardSurface(tester);
    final uid = NotifierProvider<_TestUid, String>(_TestUid.new);
    final next = Completer<GetTrendsResponse>();
    final trends = _FakeTrendsRepository(
      _previewResponse(),
      secondResponse: next.future,
    );
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(),
        trendsRepository: trends,
        uidProvider: uid,
      ),
    );
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Health Trends'), 300);
    expect(find.text('37.5 g/dL'), findsOneWidget);

    ProviderScope.containerOf(
      tester.element(find.byType(DashboardPage)),
    ).read(uid.notifier).set('account-b');
    await tester.pump();
    expect(find.text('37.5 g/dL'), findsNothing);
    next.complete(_previewResponse(id: 'biomarker:new', value: 15));
    await tester.pumpAndSettle();
    expect(find.text('15 g/dL'), findsOneWidget);
    expect(find.text('37.5 g/dL'), findsNothing);
    expect(trends.calls, 2);
  });
}

// Dashboard widget tests use fake data to cover rendering states only.
Widget _dashboardApp(
  DashboardRepository dashboardRepository, {
  ProfileRepository? profileRepository,
  ReportsRepository? reportsRepository,
  TrendsRepository? trendsRepository,
  NotifierProvider<_TestUid, String>? uidProvider,
}) {
  return ProviderScope(
    overrides: [
      authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
      dashboardRepositoryProvider.overrideWith((ref) => dashboardRepository),
      reportsRepositoryProvider.overrideWith(
        (ref) => reportsRepository ?? const _FakeReportsRepository([]),
      ),
      profileRepositoryProvider.overrideWith(
        (ref) => profileRepository ?? _FakeProfileRepository(),
      ),
      if (trendsRepository != null) ...[
        trendsUserIdProvider.overrideWith(
          (ref) => uidProvider == null ? 'test-user' : ref.watch(uidProvider),
        ),
        trendsRepositoryProvider.overrideWithValue(trendsRepository),
      ],
    ],
    child: const MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: DashboardPage(),
    ),
  );
}

Widget _dashboardRouterApp(
  DashboardRepository dashboardRepository, {
  ReportsRepository? reportsRepository,
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.dashboard,
    routes: [
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => const DashboardPage(),
      ),
      GoRoute(
        path: AppRoutes.healthScoreDetails,
        builder: (_, _) => const Text('Heart details route'),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) => const Text('Upload route'),
      ),
      GoRoute(
        path: AppRoutes.reportDetailsPath,
        builder: (_, state) =>
            Text('Details ${state.pathParameters['reportId']}'),
      ),
      GoRoute(
        path: AppRoutes.reports,
        builder: (_, _) => const Text('Reports route'),
      ),
    ],
  );
  return ProviderScope(
    overrides: [
      authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
      dashboardRepositoryProvider.overrideWith((ref) => dashboardRepository),
      reportsRepositoryProvider.overrideWith(
        (ref) => reportsRepository ?? const _FakeReportsRepository([]),
      ),
      profileRepositoryProvider.overrideWith((ref) => _FakeProfileRepository()),
    ],
    child: MaterialApp.router(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      routerConfig: router,
    ),
  );
}

Future<void> _setDashboardSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

ProfileModel _profile({
  List<String> allergies = const ['Penicillin'],
  List<String> medications = const ['Amlodipine 5 mg daily'],
}) {
  return ProfileModel(
    uid: 'uid-1',
    email: 'ahmed@example.com',
    fullName: 'Ahmed',
    age: 32,
    gender: 'MALE',
    heightCm: 174,
    weightKg: 68,
    chronicConditions: const ['Hypertension'],
    healthGoals: const ['Monitor Vital Signs'],
    allergies: allergies,
    medications: medications,
  );
}

HealthSummaryModel _summary({int? healthScore = 82}) {
  return HealthSummaryModel(
    healthScore: healthScore,
    overallStatus: healthScore == null ? 'INCOMPLETE' : 'LOOKING_GOOD',
    latestSummary: 'Backend summary.',
    latestReportId: 'report-1',
    latestReportDate: '2026-09-08T12:00:00Z',
  );
}

SensorReadingModel _reading(String type, Object value, String unit) {
  return SensorReadingModel(
    readingId: 'reading-$type',
    deviceId: 'device-1',
    deviceName: 'Watch',
    readingType: type,
    value: value,
    unit: unit,
    quality: 'good',
    source: 'device',
    recordedAt: '2026-09-08T12:00:00Z',
    receivedAt: '2026-09-08T12:01:00Z',
    syncBatchId: 'batch-1',
  );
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

class _FakeDashboardRepository implements DashboardRepository {
  _FakeDashboardRepository({
    HealthSummaryModel? summary,
    List<SensorReadingModel>? readings,
    this.failReadings = false,
  }) : summary = summary ?? _summary(),
       readings = readings ?? [_reading('heartRate', 74, 'bpm')];

  final HealthSummaryModel summary;
  final List<SensorReadingModel> readings;
  final bool failReadings;

  @override
  Future<HealthSummaryModel> getHealthSummary() async {
    return summary;
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async {
    if (failReadings) {
      throw Exception('readings failed');
    }
    return GetLatestSensorReadingsResponse(latestReadings: readings);
  }
}

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository({ProfileModel? profile})
    : profile = profile ?? _profile();

  final ProfileModel profile;

  @override
  Future<ProfileModel> getProfile() async {
    return profile;
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) {
    throw UnimplementedError();
  }
}

class _FakeAuthRepository implements AuthRepository {
  @override
  Stream<User?> authStateChanges() {
    return const Stream.empty();
  }

  @override
  Future<CompleteRegistrationResponseModel> completeRegistration(
    CompleteRegistrationRequestModel request,
  ) async {
    return const CompleteRegistrationResponseModel(profileCompleted: true);
  }

  @override
  Future<void> createUserWithEmailAndPassword({
    required String email,
    required String password,
    String? displayName,
  }) async {}

  @override
  FirebaseAuthSession? getCurrentFirebaseSession() {
    return const FirebaseAuthSession(displayName: 'Ahmed');
  }

  @override
  User? getCurrentFirebaseUser() {
    return null;
  }

  @override
  Future<CurrentUserModel> getCurrentUser() async {
    return const CurrentUserModel(
      uid: 'test-uid',
      email: 'test@example.com',
      displayName: 'Ahmed',
      profileCompleted: true,
    );
  }

  @override
  Future<String?> getIdToken({bool forceRefresh = false}) async {
    return 'test-token';
  }

  @override
  Future<void> sendPasswordResetEmail({required String email}) async {}

  @override
  Future<void> signInWithEmailAndPassword({
    required String email,
    required String password,
  }) async {}

  @override
  Future<void> signOut() async {}
}

class _FakeReportsRepository implements ReportsRepository {
  const _FakeReportsRepository(this.reports);

  final List<MedicalReportSummary> reports;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  dynamic noSuchMethod(Invocation invocation) {
    return super.noSuchMethod(invocation);
  }
}

GetTrendsResponse _previewResponse({
  String id = 'biomarker:LDL',
  double value = 37.5,
}) => GetTrendsResponse(
  biomarkerTrends: [
    Trend(
      trendId: id,
      category: 'BIOMARKER',
      name: 'LDL',
      code: 'LDL',
      unit: 'g/dL',
      direction: TrendDirection.unknown,
      points: [
        TrendPoint(
          value: 36,
          unit: 'g/dL',
          recordedDate: DateTime(2026, 10, 1),
          sourceType: 'MEDICAL_REPORT',
          sourceId: 'report-1',
          flag: null,
          quality: null,
        ),
        TrendPoint(
          value: value,
          unit: 'g/dL',
          recordedDate: DateTime(2026, 10, 20),
          sourceType: 'MEDICAL_REPORT',
          sourceId: 'report-2',
          flag: null,
          quality: null,
        ),
      ],
      summary: const TrendSummary(
        title: 'LDL history',
        message: 'Backend trend message.',
      ),
    ),
  ],
  sensorTrends: const [],
  healthScoreTrend: null,
  generatedAt: DateTime(2026, 10, 20),
);

class _FakeTrendsRepository implements TrendsRepository {
  _FakeTrendsRepository(
    this.response, {
    this.failFirst = false,
    this.secondResponse,
  });
  final GetTrendsResponse response;
  final bool failFirst;
  final Future<GetTrendsResponse>? secondResponse;
  int calls = 0;

  @override
  Future<GetTrendsResponse> getTrends() async {
    calls++;
    if (failFirst && calls == 1) throw Exception('offline');
    if (calls == 2 && secondResponse != null) return secondResponse!;
    return response;
  }
}

class _TestUid extends Notifier<String> {
  @override
  String build() => 'account-a';

  void set(String value) => state = value;
}
