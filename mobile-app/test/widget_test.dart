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

    expect(find.byKey(const ValueKey('heart-score-card')), findsOneWidget);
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
    expect(find.byKey(const ValueKey('heart-score-card')), findsOneWidget);
    expect(authRepository.completeRegistrationRequest?.fullName, 'Test User');
    expect(authRepository.completeRegistrationRequest?.age, 35);
    expect(authRepository.completeRegistrationRequest?.gender, 'FEMALE');
    expect(authRepository.completeRegistrationRequest?.heightCm, 172.5);
    expect(authRepository.completeRegistrationRequest?.weightKg, 70.5);
  });

  // Regression: a signed-in user with an incomplete profile and no Firebase
  // display name used to get no onboarding draft, so every step was silently
  // discarded and Consent failed with "Some registration details are missing".
  testWidgets('Login without a display name asks for the name and completes '
      'registration through consent', (tester) async {
    final authRepository = _FakeAuthRepository(
      firebaseSession: const FirebaseAuthSession(email: 'second@example.com'),
      backendUser: const CurrentUserModel(
        uid: 'second-uid',
        email: 'second@example.com',
        displayName: '',
        profileCompleted: false,
      ),
    );

    await tester.pumpWidget(_buildAuthTestApp(authRepository));
    await tester.pumpAndSettle();

    expect(find.text('STEP 2 OF 3'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('register-personal-full-name')),
      findsOneWidget,
    );

    await tester.enterText(find.byType(TextField).at(0), 'Second Tester');
    await tester.enterText(find.byType(TextField).at(1), '29');
    await tester.enterText(find.byType(TextField).at(2), '180');
    await tester.enterText(find.byType(TextField).at(3), '75');
    await _tapVisibleText(tester, 'Continue');
    expect(find.text('STEP 3 OF 3'), findsOneWidget);

    await _tapVisibleText(tester, 'Continue');
    expect(find.text('Your data, your control'), findsOneWidget);

    // Privacy consent is still required to finish.
    expect(authRepository.completeRegistrationRequest, isNull);
    await _tapVisibleText(tester, 'I agree, continue');

    expect(find.byKey(const ValueKey('heart-score-card')), findsOneWidget);
    final request = authRepository.completeRegistrationRequest!;
    expect(request.fullName, 'Second Tester');
    expect(request.age, 29);
    expect(request.heightCm, 180);
    expect(request.weightKg, 75);
  });

  testWidgets('a missing name is required on Personal Info', (tester) async {
    await tester.pumpWidget(
      _buildAuthTestApp(
        _FakeAuthRepository(
          firebaseSession: const FirebaseAuthSession(
            email: 'second@example.com',
          ),
          backendUser: const CurrentUserModel(
            uid: 'second-uid',
            email: 'second@example.com',
            displayName: '',
            profileCompleted: false,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField).at(1), '29');
    await tester.enterText(find.byType(TextField).at(2), '180');
    await tester.enterText(find.byType(TextField).at(3), '75');
    await _tapVisibleText(tester, 'Continue');

    expect(find.text('Please enter your full name.'), findsOneWidget);
    expect(find.text('STEP 2 OF 3'), findsOneWidget);
  });

  testWidgets('login with a display name resumes onboarding without asking '
      'for the name again', (tester) async {
    final authRepository = _FakeAuthRepository(
      firebaseSession: const FirebaseAuthSession(
        email: 'test@example.com',
        displayName: 'Test User',
      ),
    );

    await tester.pumpWidget(_buildAuthTestApp(authRepository));
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('register-personal-full-name')),
      findsNothing,
    );
    await tester.enterText(find.byType(TextField).at(0), '35');
    await tester.enterText(find.byType(TextField).at(1), '172');
    await tester.enterText(find.byType(TextField).at(2), '70');
    await _tapVisibleText(tester, 'Continue');
    await _tapVisibleText(tester, 'Continue');
    await _tapVisibleText(tester, 'I agree, continue');

    expect(authRepository.completeRegistrationRequest?.fullName, 'Test User');
  });

  testWidgets('normal sign-up keeps the name from step 1 and does not show '
      'the name field', (tester) async {
    await tester.pumpWidget(_buildAuthTestApp(_FakeAuthRepository()));
    await tester.pumpAndSettle();

    await _tapVisibleText(tester, 'Get started');
    await tester.enterText(find.byType(TextField).at(0), 'Test User');
    await tester.enterText(find.byType(TextField).at(1), 'test@example.com');
    await tester.enterText(find.byType(TextField).at(2), 'password123');
    await tester.enterText(find.byType(TextField).at(3), 'password123');
    await _tapVisibleText(tester, 'Continue');

    expect(find.text('STEP 2 OF 3'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('register-personal-full-name')),
      findsNothing,
    );
  });

  testWidgets('Consent with missing details returns to Personal Info instead '
      'of submitting', (tester) async {
    final authRepository = _FakeAuthRepository();

    await tester.pumpWidget(
      _buildAuthTestApp(authRepository, initialLocation: AppRoutes.consent),
    );
    await tester.pumpAndSettle();
    await _tapVisibleText(tester, 'I agree, continue');

    expect(authRepository.completeRegistrationRequest, isNull);
    expect(find.text('STEP 2 OF 3'), findsOneWidget);
    expect(
      find.text(
        'Some registration details are missing. Please review the previous '
        'steps.',
      ),
      findsOneWidget,
    );
  });

  group('onboarding draft', () {
    test('saving without a started draft keeps the data (no silent loss)', () {
      final container = ProviderContainer();
      addTearDown(container.dispose);
      final notifier = container.read(authOnboardingDraftProvider.notifier);

      notifier.savePersonalInfo(
        age: 29,
        gender: 'MALE',
        heightCm: 180,
        weightKg: 75,
      );
      notifier.saveHealthInfo(chronicConditions: ['Asthma'], healthGoals: []);

      final draft = container.read(authOnboardingDraftProvider)!;
      expect(draft.age, 29);
      expect(draft.chronicConditions, ['Asthma']);
      // Still incomplete without a name: consent cannot be submitted.
      expect(draft.hasFullName, isFalse);
      expect(draft.isComplete, isFalse);

      notifier.savePersonalInfo(
        fullName: '  Second Tester ',
        age: 29,
        gender: 'MALE',
        heightCm: 180,
        weightKg: 75,
      );
      expect(container.read(authOnboardingDraftProvider)!.isComplete, isTrue);
      expect(
        container
            .read(authOnboardingDraftProvider)!
            .toCompleteRegistrationRequest()!
            .fullName,
        'Second Tester',
      );
    });

    test('start keeps data already entered for the same account', () {
      final container = ProviderContainer();
      addTearDown(container.dispose);
      final notifier = container.read(authOnboardingDraftProvider.notifier);

      notifier.start(email: 'second@example.com');
      notifier.savePersonalInfo(
        age: 29,
        gender: 'MALE',
        heightCm: 180,
        weightKg: 75,
      );
      notifier.start(fullName: 'Second Tester', email: 'second@example.com');

      final draft = container.read(authOnboardingDraftProvider)!;
      expect(draft.fullName, 'Second Tester');
      expect(draft.age, 29);

      // A different account starts fresh.
      notifier.start(email: 'other@example.com');
      expect(container.read(authOnboardingDraftProvider)!.age, isNull);
    });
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

Future<void> _tapVisibleText(WidgetTester tester, String text) async {
  final finder = find.text(text);
  await tester.ensureVisible(finder);
  await tester.tap(finder);
  await tester.pumpAndSettle();
}

Widget _buildAuthTestApp(
  _FakeAuthRepository authRepository, {
  String initialLocation = AppRoutes.splash,
}) {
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
        initialLocation: initialLocation,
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
