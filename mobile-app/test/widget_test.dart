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
import 'package:mobile/features/authentication/presentation/pages/consent_page.dart';
import 'package:mobile/features/authentication/presentation/pages/login_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_account_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_health_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_personal_page.dart';
import 'package:mobile/features/authentication/presentation/pages/splash_page.dart';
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
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('Splash is the initial screen', (tester) async {
    await tester.pumpWidget(_buildAuthTestApp(_FakeAuthRepository()));

    expect(
      find.textContaining('Your health', findRichText: true),
      findsOneWidget,
    );

    await tester.pumpAndSettle();
  });

  testWidgets('No Firebase user stays on Splash', (tester) async {
    await tester.pumpWidget(_buildAuthTestApp(_FakeAuthRepository()));
    await tester.pumpAndSettle();

    expect(
      find.textContaining('Your health', findRichText: true),
      findsOneWidget,
    );
    expect(find.text('Get started'), findsOneWidget);
    expect(find.text('I already have an account'), findsOneWidget);
    expect(find.text('Welcome back'), findsNothing);
  });

  testWidgets('Completed profile startup routes to dashboard', (tester) async {
    await tester.pumpWidget(
      _buildAuthTestApp(
        _FakeAuthRepository(
          firebaseSession: const FirebaseAuthSession(
            email: 'test@example.com',
            displayName: 'Test User',
          ),
          backendUser: const CurrentUserModel(
            uid: 'test-uid',
            email: 'test@example.com',
            displayName: 'Test User',
            profileCompleted: true,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Health Score'), findsOneWidget);
  });

  testWidgets('Incomplete profile startup routes to onboarding', (
    tester,
  ) async {
    await tester.pumpWidget(
      _buildAuthTestApp(
        _FakeAuthRepository(
          firebaseSession: const FirebaseAuthSession(
            email: 'test@example.com',
            displayName: 'Test User',
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('STEP 2 OF 3'), findsOneWidget);
  });

  testWidgets('Startup backend failure shows retry', (tester) async {
    await tester.pumpWidget(
      _buildAuthTestApp(
        _FakeAuthRepository(
          firebaseSession: const FirebaseAuthSession(
            email: 'test@example.com',
            displayName: 'Test User',
          ),
          failCurrentUser: true,
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(
      find.text('We are preparing your account. Please try again.'),
      findsOneWidget,
    );
    expect(find.text('Retry'), findsOneWidget);
  });

  testWidgets('Auth onboarding navigation reaches dashboard', (tester) async {
    final authRepository = _FakeAuthRepository();

    await tester.pumpWidget(_buildAuthTestApp(authRepository));
    await tester.pumpAndSettle();

    Future<void> tapVisibleText(String text) async {
      final finder = find.text(text);
      await tester.ensureVisible(finder);
      await tester.tap(finder);
      await tester.pumpAndSettle();
    }

    expect(
      find.textContaining('Your health', findRichText: true),
      findsOneWidget,
    );

    await tapVisibleText('Get started');
    expect(find.text('STEP 1 OF 3'), findsOneWidget);

    await tester.enterText(find.byType(TextField).at(0), 'Test User');
    await tester.enterText(find.byType(TextField).at(1), 'test@example.com');
    await tester.enterText(find.byType(TextField).at(2), 'password123');
    await tester.enterText(find.byType(TextField).at(3), 'password123');

    await tapVisibleText('Continue');
    expect(find.text('STEP 2 OF 3'), findsOneWidget);

    await tester.enterText(find.byType(TextField).at(0), '35');
    await tester.enterText(find.byType(TextField).at(1), '172.5');
    await tester.enterText(find.byType(TextField).at(2), '70.5');

    await tapVisibleText('Continue');
    expect(find.text('STEP 3 OF 3'), findsOneWidget);

    await tapVisibleText('Continue');
    expect(find.text('Your data, your control'), findsOneWidget);

    await tapVisibleText('I agree, continue');
    expect(find.text('Health Score'), findsOneWidget);
    expect(authRepository.completeRegistrationRequest?.fullName, 'Test User');
    expect(authRepository.completeRegistrationRequest?.age, 35);
    expect(authRepository.completeRegistrationRequest?.gender, 'FEMALE');
    expect(authRepository.completeRegistrationRequest?.heightCm, 172.5);
    expect(authRepository.completeRegistrationRequest?.weightKg, 70.5);
  });

  testWidgets('Login validation shows inline errors', (tester) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
        ],
        child: const MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: LoginPage(),
        ),
      ),
    );

    await tester.ensureVisible(find.text('Log in'));
    await tester.tap(find.text('Log in'));
    await tester.pump();

    expect(find.text('Please enter your email.'), findsOneWidget);
    expect(find.text('Please enter your password.'), findsOneWidget);
    expect(find.byType(SnackBar), findsNothing);
  });

  testWidgets('Password visibility toggles in auth forms', (tester) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
        ],
        child: const MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: LoginPage(),
        ),
      ),
    );

    TextField loginPasswordField() {
      return tester.widget<TextField>(find.byType(TextField).at(1));
    }

    expect(loginPasswordField().obscureText, isTrue);

    final loginToggle = find.byTooltip('Show password');
    await tester.ensureVisible(loginToggle);
    await tester.tap(loginToggle);
    await tester.pump();

    expect(loginPasswordField().obscureText, isFalse);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
        ],
        child: const MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: RegisterAccountPage(),
        ),
      ),
    );

    TextField registerPasswordField() {
      return tester.widget<TextField>(find.byType(TextField).at(2));
    }

    TextField registerConfirmPasswordField() {
      return tester.widget<TextField>(find.byType(TextField).at(3));
    }

    expect(registerPasswordField().obscureText, isTrue);
    expect(registerConfirmPasswordField().obscureText, isTrue);

    final registerToggle = find.byTooltip('Show password').first;
    await tester.ensureVisible(registerToggle);
    await tester.tap(registerToggle);
    await tester.pump();

    expect(registerPasswordField().obscureText, isFalse);
    expect(registerConfirmPasswordField().obscureText, isTrue);
  });

  testWidgets('Register password mismatch shows inline error', (tester) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
        ],
        child: const MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: RegisterAccountPage(),
        ),
      ),
    );

    await tester.enterText(find.byType(TextField).at(0), 'Test User');
    await tester.enterText(find.byType(TextField).at(1), 'test@example.com');
    await tester.enterText(find.byType(TextField).at(2), 'password123');
    await tester.enterText(find.byType(TextField).at(3), 'password456');

    await tester.ensureVisible(find.text('Continue'));
    await tester.tap(find.text('Continue'));
    await tester.pump();

    expect(find.text('Passwords do not match.'), findsOneWidget);
    expect(find.byType(SnackBar), findsNothing);
  });
}

Widget _buildAuthTestApp(_FakeAuthRepository authRepository) {
  return ProviderScope(
    overrides: [
      authRepositoryProvider.overrideWith((ref) => authRepository),
      dashboardRepositoryProvider.overrideWith(
        (ref) => _FakeDashboardRepository(),
      ),
      profileRepositoryProvider.overrideWith((ref) => _FakeProfileRepository()),
    ],
    child: MaterialApp.router(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      routerConfig: GoRouter(
        initialLocation: AppRoutes.splash,
        routes: [
          GoRoute(
            path: AppRoutes.splash,
            builder: (_, _) => const SplashPage(),
          ),
          GoRoute(path: AppRoutes.login, builder: (_, _) => const LoginPage()),
          GoRoute(
            path: AppRoutes.registerAccount,
            builder: (_, _) => const RegisterAccountPage(),
          ),
          GoRoute(
            path: AppRoutes.registerPersonal,
            builder: (_, _) => const RegisterPersonalPage(),
          ),
          GoRoute(
            path: AppRoutes.registerHealth,
            builder: (_, _) => const RegisterHealthPage(),
          ),
          GoRoute(
            path: AppRoutes.consent,
            builder: (_, _) => const ConsentPage(),
          ),
          GoRoute(
            path: AppRoutes.dashboard,
            builder: (_, _) => const DashboardPage(),
          ),
        ],
      ),
    ),
  );
}

class _FakeProfileRepository implements ProfileRepository {
  @override
  Future<ProfileModel> getProfile() async {
    return const ProfileModel(
      uid: 'test-uid',
      email: 'test@example.com',
      fullName: 'Test User',
      age: 35,
      gender: 'FEMALE',
      heightCm: 172.5,
      weightKg: 70.5,
      chronicConditions: [],
      healthGoals: [],
      allergies: ['Pollen'],
      medications: ['Vitamin D'],
    );
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) {
    throw UnimplementedError();
  }
}

class _FakeDashboardRepository implements DashboardRepository {
  @override
  Future<HealthSummaryModel> getHealthSummary() async {
    return const HealthSummaryModel(
      healthScore: 82,
      overallStatus: 'LOOKING_GOOD',
      latestSummary: 'Your latest summary is ready.',
      latestReportId: 'report-1',
      latestReportDate: '2026-09-08T12:00:00Z',
    );
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async {
    return const GetLatestSensorReadingsResponse(
      latestReadings: [
        SensorReadingModel(
          readingId: 'reading-1',
          deviceId: 'device-1',
          deviceName: 'Watch',
          readingType: 'heartRate',
          value: 74,
          unit: 'bpm',
          quality: 'Normal',
          source: 'device',
          recordedAt: '2026-09-08T12:00:00Z',
          receivedAt: '2026-09-08T12:01:00Z',
          syncBatchId: 'batch-1',
        ),
      ],
    );
  }
}

class _FakeAuthRepository implements AuthRepository {
  _FakeAuthRepository({
    this.firebaseSession,
    CurrentUserModel? backendUser,
    this.failCurrentUser = false,
  }) : backendUser =
           backendUser ??
           const CurrentUserModel(
             uid: 'test-uid',
             email: 'test@example.com',
             displayName: 'Test User',
             profileCompleted: false,
           );

  FirebaseAuthSession? firebaseSession;
  CurrentUserModel backendUser;
  final bool failCurrentUser;
  CompleteRegistrationRequestModel? completeRegistrationRequest;

  @override
  Stream<User?> authStateChanges() {
    return const Stream.empty();
  }

  @override
  Future<CompleteRegistrationResponseModel> completeRegistration(
    CompleteRegistrationRequestModel request,
  ) async {
    completeRegistrationRequest = request;
    return const CompleteRegistrationResponseModel(profileCompleted: true);
  }

  @override
  Future<void> createUserWithEmailAndPassword({
    required String email,
    required String password,
    String? displayName,
  }) async {
    firebaseSession = FirebaseAuthSession(
      email: email,
      displayName: displayName,
    );
    backendUser = CurrentUserModel(
      uid: 'test-uid',
      email: email,
      displayName: displayName ?? '',
      profileCompleted: false,
    );
  }

  @override
  FirebaseAuthSession? getCurrentFirebaseSession() {
    return firebaseSession;
  }

  @override
  User? getCurrentFirebaseUser() {
    return null;
  }

  @override
  Future<CurrentUserModel> getCurrentUser() async {
    if (failCurrentUser) {
      throw Exception('temporary backend failure');
    }

    return backendUser;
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
  }) async {
    firebaseSession = FirebaseAuthSession(
      email: email,
      displayName: backendUser.displayName,
    );
  }

  @override
  Future<void> signOut() async {}
}
