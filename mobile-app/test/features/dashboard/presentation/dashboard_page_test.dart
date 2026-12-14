import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_error_state.dart';
import 'package:mobile/core/widgets/app_range_bar.dart';
import 'package:mobile/core/widgets/app_skeleton.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/features/alerts/presentation/providers/alerts_providers.dart';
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
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../../devices/google_health_fakes.dart';
import '../../devices/nightscout_fakes.dart';
import 'dashboard_test_support.dart';

const _sectionKeys = [
  'dashboard-header',
  'heart-score-card',
  'dashboard-readings-card',
  'dashboard-attention-section',
  'dashboard-quick-actions',
];

void main() {
  void expectAllSections() {
    for (final key in _sectionKeys) {
      expect(find.byKey(ValueKey(key)), findsOneWidget, reason: key);
    }
    expect(find.byKey(const ValueKey('dashboard-error')), findsNothing);
  }

  testWidgets('first load shows a layout skeleton, not a spinner', (
    tester,
  ) async {
    await _setSurface(tester);
    final pending = Completer<HealthSummaryModel>();
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(summaryFuture: pending.future)),
    );
    await tester.pump();

    expect(
      find.byKey(const ValueKey('dashboard-loading-skeleton')),
      findsOneWidget,
    );
    expect(find.byType(CircularProgressIndicator), findsNothing);
    final hero = tester.widget<AppSkeleton>(
      find.byKey(const ValueKey('dashboard-skeleton-hero')),
    );
    expect(hero.color, AppColors.navy);

    pending.complete(dashboardSummary());
    await tester.pumpAndSettle();
    expect(
      find.byKey(const ValueKey('dashboard-loading-skeleton')),
      findsNothing,
    );
    expectAllSections();
  });

  testWidgets('full error state only when the health summary fails', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeDashboardRepository(failSummary: true);
    await tester.pumpWidget(_dashboardApp(repository));
    await tester.pumpAndSettle();

    expect(find.byType(AppErrorState), findsOneWidget);
    expect(find.text('Unable to load dashboard'), findsOneWidget);
    expect(find.byKey(const ValueKey('heart-score-card')), findsNothing);

    repository.failSummary = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expectAllSections();
  });

  testWidgets('failing readings keep every other section', (tester) async {
    await _setSurface(tester);
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(failReadings: true)),
    );
    await tester.pumpAndSettle();

    expectAllSections();
    expect(
      find.byKey(const ValueKey('dashboard-readings-error')),
      findsOneWidget,
    );
  });

  testWidgets('failing report details and trends never take the page down', (
    tester,
  ) async {
    await _setSurface(tester);
    final trends = _FakeTrendsRepository(_trends(), failFirst: true);
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(summary: _summaryWithAttention()),
        reportsRepository: FakeReportsRepository(failReport: true),
        trendsRepository: trends,
      ),
    );
    await tester.pumpAndSettle();

    expectAllSections();
    expect(
      find.byKey(const ValueKey('dashboard-attention-item-TG')),
      findsOneWidget,
    );
    expect(find.byType(AppRangeBar), findsNothing);
    expect(find.byType(AppSparkline), findsNothing);
  });

  testWidgets('real heart-rate trend and report range render on the page', (
    tester,
  ) async {
    await _setSurface(tester);
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(summary: _summaryWithAttention()),
        reportsRepository: FakeReportsRepository(
          biomarkers: [reportBiomarker('TG')],
        ),
        trendsRepository: _FakeTrendsRepository(_trends()),
      ),
    );
    await tester.pumpAndSettle();

    expect(
      tester.widget<AppSparkline>(find.byType(AppSparkline)).values,
      const [70, 74, 72],
    );
    expect(find.byType(AppRangeBar), findsOneWidget);
    // The old sections are gone.
    expect(find.text('Health Trends'), findsNothing);
    expect(find.text('Quick actions'), findsNothing);
    expect(find.text('Ask RepoCare'), findsNothing);
  });

  testWidgets(
    'resume refreshes trends and report ranges without dropping them',
    (tester) async {
      await _setSurface(tester);
      final next = Completer<GetTrendsResponse>();
      final trends = _FakeTrendsRepository(
        _trends(),
        secondResponse: next.future,
      );
      final reports = FakeReportsRepository(
        biomarkers: [reportBiomarker('TG')],
      );
      await tester.pumpWidget(
        _dashboardApp(
          _FakeDashboardRepository(summary: _summaryWithAttention()),
          reportsRepository: reports,
          trendsRepository: trends,
        ),
      );
      await tester.pumpAndSettle();
      expect(trends.calls, 1);
      expect(reports.reportCalls, 1);

      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
      await tester.pump();
      expect(trends.calls, 2);
      expect(find.byType(AppSparkline), findsOneWidget);

      next.completeError(Exception('offline'));
      await tester.pumpAndSettle();
      expect(reports.reportCalls, 2);
      expect(find.byType(AppSparkline), findsOneWidget);
      expect(find.byType(AppRangeBar), findsOneWidget);
      expect(find.byKey(const ValueKey('dashboard-error')), findsNothing);
    },
  );

  testWidgets('pull-to-refresh reloads summary, trends and report ranges', (
    tester,
  ) async {
    await _setSurface(tester);
    final dashboard = _FakeDashboardRepository(
      summary: _summaryWithAttention(),
    );
    final trends = _FakeTrendsRepository(_trends());
    final reports = FakeReportsRepository(biomarkers: [reportBiomarker('TG')]);
    await tester.pumpWidget(
      _dashboardApp(
        dashboard,
        reportsRepository: reports,
        trendsRepository: trends,
      ),
    );
    await tester.pumpAndSettle();
    final summaryCalls = dashboard.summaryCalls;

    await tester.drag(find.byType(ListView), const Offset(0, 500));
    await tester.pumpAndSettle();
    expect(dashboard.summaryCalls, summaryCalls + 1);
    expect(trends.calls, 2);
    expect(reports.reportCalls, 2);
  });

  testWidgets('pull-to-refresh shows a glucose reading that arrived later', (
    tester,
  ) async {
    await _setSurface(tester);
    final nightscout = FakeNightscoutRepository();
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(), nightscout: nightscout),
    );
    await tester.pumpAndSettle();
    expect(
      find.byKey(const ValueKey('dashboard-metric-glucose')),
      findsNothing,
    );

    // Synthetic reading, two minutes old by the real clock the card uses.
    nightscout.statusJson = nightscoutStatus(
      readingAt: DateTime.now()
          .toUtc()
          .subtract(const Duration(minutes: 2))
          .toIso8601String(),
      readingValue: 131,
    );
    await tester.drag(find.byType(ListView), const Offset(0, 500));
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('dashboard-metric-glucose')),
      findsOneWidget,
    );
    expect(find.text('Glucose'), findsOneWidget);
    expect(nightscout.calls, ['status', 'status']);
  });

  testWidgets('Google Health and Nightscout failures keep the dashboard', (
    tester,
  ) async {
    await _setSurface(tester);
    final nightscout = FakeNightscoutRepository()
      ..statusError = const NightscoutException(NightscoutErrorKind.network);
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(),
        nightscout: nightscout,
        googleHealth: FakeGoogleHealthRepository(
          statusJson: const {
            'status': 'CONNECTED',
            'metrics': [
              {'metric': 'spo2', 'availability': 'HAS_DATA'},
            ],
          },
          failingDaily: {'spo2'},
        ),
      ),
    );
    await tester.pumpAndSettle();
    expectAllSections();
    expect(find.byKey(const ValueKey('dashboard-metric-spo2')), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('previous account heart-rate trend is hidden immediately', (
    tester,
  ) async {
    await _setSurface(tester);
    final uid = NotifierProvider<_TestUid, String>(_TestUid.new);
    final next = Completer<GetTrendsResponse>();
    final trends = _FakeTrendsRepository(
      _trends(),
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
    expect(find.byType(AppSparkline), findsOneWidget);

    ProviderScope.containerOf(
      tester.element(find.byType(DashboardPage)),
    ).read(uid.notifier).set('account-b');
    await tester.pump();
    expect(find.byType(AppSparkline), findsNothing);

    next.complete(_trends(values: const [60, 62, 64, 66]));
    await tester.pumpAndSettle();
    expect(
      tester.widget<AppSparkline>(find.byType(AppSparkline)).values,
      const [60, 62, 64, 66],
    );
    expect(trends.calls, 2);
  });

  testWidgets('score hero opens details and back returns Home', (tester) async {
    await _setSurface(tester);
    await tester.pumpWidget(_dashboardRouterApp(_FakeDashboardRepository()));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('heart-score-card')));
    await tester.pumpAndSettle();
    expect(find.text('Heart details route'), findsOneWidget);
    GoRouter.of(tester.element(find.text('Heart details route'))).pop();
    await tester.pumpAndSettle();
    expect(find.byType(DashboardPage), findsOneWidget);
  });

  testWidgets('header shows the Firebase first name', (tester) async {
    await _setSurface(tester);
    await tester.pumpWidget(_dashboardApp(_FakeDashboardRepository()));
    await tester.pumpAndSettle();
    expect(find.text('Ahmed'), findsOneWidget);
  });

  testWidgets('bottom navigation renders with the profile badge', (
    tester,
  ) async {
    await _setSurface(tester);
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(),
        profileRepository: _FakeProfileRepository(
          profile: _profile(allergies: const []),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Home'), findsOneWidget);
    expect(find.text('Reports'), findsOneWidget);
    expect(find.byKey(const ValueKey('bottom-nav-ask-false')), findsOneWidget);
    expect(find.text('Devices'), findsOneWidget);
    expect(find.text('Profile'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsOneWidget,
    );
  });

  testWidgets('Arabic page renders every section without overflow', (
    tester,
  ) async {
    await _setSurface(tester, const Size(360, 2000));
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(summary: _summaryWithAttention()),
        locale: const Locale('ar'),
      ),
    );
    await tester.pumpAndSettle();

    expectAllSections();
    expect(find.text('صحة قلبك'), findsOneWidget);
    expect(find.text('من تقاريرك · يحتاج انتباهك'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}

HealthSummaryModel _summaryWithAttention() => dashboardSummary(
  latestBiomarkers: [
    highlight('TG', 'HIGH', value: '1315', displayName: 'Triglycerides'),
  ],
  connectedDevices: [device()],
);

Future<void> _setSurface(
  WidgetTester tester, [
  Size size = const Size(430, 2000),
]) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

List<Override> _baseOverrides(
  DashboardRepository dashboardRepository, {
  ProfileRepository? profileRepository,
  ReportsRepository? reportsRepository,
  FakeGoogleHealthRepository? googleHealth,
  FakeNightscoutRepository? nightscout,
}) {
  return [
    // Google Health and Nightscout are not linked unless a test says so.
    googleHealthRepositoryProvider.overrideWithValue(
      googleHealth ?? FakeGoogleHealthRepository(),
    ),
    nightscoutRepositoryProvider.overrideWithValue(
      nightscout ?? FakeNightscoutRepository(),
    ),
    authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
    dashboardRepositoryProvider.overrideWith((ref) => dashboardRepository),
    reportsRepositoryProvider.overrideWith(
      (ref) => reportsRepository ?? FakeReportsRepository(),
    ),
    profileRepositoryProvider.overrideWith(
      (ref) => profileRepository ?? _FakeProfileRepository(),
    ),
    alertsRepositoryProvider.overrideWith((ref) => FakeAlertsRepository()),
    mealUserIdProvider.overrideWith((ref) => null),
  ];
}

Widget _dashboardApp(
  DashboardRepository dashboardRepository, {
  ProfileRepository? profileRepository,
  ReportsRepository? reportsRepository,
  TrendsRepository? trendsRepository,
  NotifierProvider<_TestUid, String>? uidProvider,
  Locale locale = const Locale('en'),
  FakeGoogleHealthRepository? googleHealth,
  FakeNightscoutRepository? nightscout,
}) {
  return ProviderScope(
    overrides: [
      ..._baseOverrides(
        dashboardRepository,
        profileRepository: profileRepository,
        reportsRepository: reportsRepository,
        googleHealth: googleHealth,
        nightscout: nightscout,
      ),
      if (trendsRepository != null) ...[
        trendsUserIdProvider.overrideWith(
          (ref) => uidProvider == null ? 'test-user' : ref.watch(uidProvider),
        ),
        trendsRepositoryProvider.overrideWithValue(trendsRepository),
      ],
    ],
    child: MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: const DashboardPage(),
    ),
  );
}

Widget _dashboardRouterApp(DashboardRepository dashboardRepository) {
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
    ],
  );
  return ProviderScope(
    overrides: _baseOverrides(dashboardRepository),
    child: MaterialApp.router(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      routerConfig: router,
    ),
  );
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

GetTrendsResponse _trends({List<double> values = const [70, 74, 72]}) {
  return GetTrendsResponse(
    biomarkerTrends: const [],
    sensorTrends: [
      Trend(
        trendId: 'sensor:heartRate',
        category: 'SENSOR',
        name: 'Heart rate',
        code: 'heartRate',
        unit: 'bpm',
        direction: TrendDirection.unknown,
        points: [
          for (var i = 0; i < values.length; i++)
            TrendPoint(
              value: values[i],
              unit: 'bpm',
              recordedDate: DateTime(2026, 11, 10 + i),
              sourceType: 'SENSOR_READING',
              sourceId: null,
              flag: null,
              quality: null,
            ),
        ],
        summary: const TrendSummary(title: 'Heart rate', message: 'Message.'),
      ),
    ],
    healthScoreTrend: null,
    generatedAt: DateTime(2026, 11, 20),
  );
}

class _FakeDashboardRepository implements DashboardRepository {
  _FakeDashboardRepository({
    HealthSummaryModel? summary,
    this.summaryFuture,
    this.failReadings = false,
    this.failSummary = false,
  }) : summary = summary ?? dashboardSummary(connectedDevices: [device()]);

  final HealthSummaryModel summary;
  final Future<HealthSummaryModel>? summaryFuture;
  final bool failReadings;
  bool failSummary;
  int summaryCalls = 0;

  @override
  Future<HealthSummaryModel> getHealthSummary() async {
    summaryCalls++;
    if (summaryCalls == 1 && summaryFuture != null) return summaryFuture!;
    if (failSummary) throw Exception('offline');
    return summary;
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async {
    if (failReadings) throw Exception('readings failed');
    return GetLatestSensorReadingsResponse(
      latestReadings: [reading('heartRate', 74, 'bpm')],
    );
  }
}

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository({ProfileModel? profile})
    : profile = profile ?? _profile();

  final ProfileModel profile;

  @override
  Future<ProfileModel> getProfile() async => profile;

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) {
    throw UnimplementedError();
  }
}

class _FakeAuthRepository implements AuthRepository {
  @override
  Stream<User?> authStateChanges() => const Stream.empty();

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
    return const FirebaseAuthSession(displayName: 'Ahmed Ali');
  }

  @override
  User? getCurrentFirebaseUser() => null;

  @override
  Future<CurrentUserModel> getCurrentUser() async {
    return const CurrentUserModel(
      uid: 'test-uid',
      email: 'test@example.com',
      displayName: 'Ahmed Ali',
      profileCompleted: true,
    );
  }

  @override
  Future<String?> getIdToken({bool forceRefresh = false}) async => 'test-token';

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
