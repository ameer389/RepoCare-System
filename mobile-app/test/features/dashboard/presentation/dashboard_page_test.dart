import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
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
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('Dashboard shows incomplete state when healthScore is null', (
    tester,
  ) async {
    await tester.pumpWidget(
      _dashboardApp(
        _FakeDashboardRepository(summary: _summary(healthScore: null)),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Not enough data yet'), findsOneWidget);
    expect(
      find.text(
        'Upload a report or connect a device to build your health summary.',
      ),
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
    expect(find.text('Ask'), findsOneWidget);
    expect(find.text('Devices'), findsOneWidget);
    expect(find.text('Profile'), findsOneWidget);
  });

  testWidgets('Dashboard shows readings section error without blanking page', (
    tester,
  ) async {
    await tester.pumpWidget(
      _dashboardApp(_FakeDashboardRepository(failReadings: true)),
    );
    await tester.pumpAndSettle();

    expect(find.text('Health score'), findsOneWidget);
    expect(find.text('Unable to load latest readings'), findsOneWidget);
    expect(find.text('Unable to load dashboard'), findsNothing);
  });
}

// Dashboard widget tests use fake data to cover rendering states only.
Widget _dashboardApp(DashboardRepository dashboardRepository) {
  return ProviderScope(
    overrides: [
      authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
      dashboardRepositoryProvider.overrideWith((ref) => dashboardRepository),
    ],
    child: const MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: DashboardPage(),
    ),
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
