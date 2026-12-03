import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_request_model.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_response_model.dart';
import 'package:mobile/features/authentication/data/models/current_user_model.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/pages/profile_page.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('Profile page shows loaded user profile data', (tester) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(_profileApp(profile: _profile()));
    await tester.pumpAndSettle();

    expect(find.text('Ahmed'), findsOneWidget);
    expect(find.text('ahmed@example.com'), findsOneWidget);
    expect(find.text('32 years old'), findsWidgets);
    expect(find.text('Male'), findsOneWidget);
    expect(find.text('174 cm'), findsOneWidget);
    expect(find.text('68 kg'), findsOneWidget);
    expect(find.text('Hypertension'), findsOneWidget);
    expect(find.text('Monitor Vital Signs'), findsOneWidget);
    expect(find.text('Penicillin'), findsOneWidget);
    expect(find.text('Amlodipine 5 mg daily'), findsOneWidget);
  });

  testWidgets('Profile page shows empty allergy and medication text', (
    tester,
  ) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(
      _profileApp(
        profile: _profile(allergies: const [], medications: const []),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('No allergies added'), findsOneWidget);
    expect(find.text('No medications added'), findsOneWidget);
  });

  testWidgets(
    'Profile page shows complete profile hint when optional details are missing',
    (tester) async {
      await _setProfileSurface(tester);
      await tester.pumpWidget(
        _profileApp(
          profile: _profile(
            allergies: const [],
            medications: const ['Vitamin D'],
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('Complete your health profile'), findsOneWidget);
      expect(
        find.text('Add allergies and medications when available.'),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('profile-optional-details-badge')),
        findsOneWidget,
      );
    },
  );

  testWidgets('Profile badge appears when allergies are empty', (tester) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(
      _profileApp(
        profile: _profile(
          allergies: const [],
          medications: const ['Vitamin D'],
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsOneWidget,
    );
  });

  testWidgets('Profile badge appears when medications are empty', (
    tester,
  ) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(
      _profileApp(
        profile: _profile(allergies: const ['Pollen'], medications: const []),
      ),
    );
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsOneWidget,
    );
  });

  testWidgets('Profile badge does not appear when optional details exist', (
    tester,
  ) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(_profileApp(profile: _profile()));
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsNothing,
    );
  });

  testWidgets('Missing allergies text uses warning styling', (tester) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(
      _profileApp(
        profile: _profile(
          allergies: const [],
          medications: const ['Vitamin D'],
        ),
      ),
    );
    await tester.pumpAndSettle();

    final warningText = tester.widget<Text>(
      find.descendant(
        of: find.byKey(const ValueKey('missing-allergies-warning')),
        matching: find.text('No allergies added'),
      ),
    );

    expect(warningText.style?.color, AppColors.error);
    expect(warningText.style?.fontWeight, FontWeight.w700);
  });

  testWidgets('Missing medications text uses warning styling', (tester) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(
      _profileApp(
        profile: _profile(allergies: const ['Pollen'], medications: const []),
      ),
    );
    await tester.pumpAndSettle();

    final warningText = tester.widget<Text>(
      find.descendant(
        of: find.byKey(const ValueKey('missing-medications-warning')),
        matching: find.text('No medications added'),
      ),
    );

    expect(warningText.style?.color, AppColors.error);
    expect(warningText.style?.fontWeight, FontWeight.w700);
  });

  testWidgets('Sign out calls auth repository and navigates to Splash', (
    tester,
  ) async {
    await _setProfileSurface(tester);
    final authRepository = _FakeAuthRepository();

    await tester.pumpWidget(
      _profileApp(profile: _profile(), authRepository: authRepository),
    );
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('profile-sign-out-button')),
      300,
    );
    await tester.tap(find.byKey(const ValueKey('profile-sign-out-button')));
    await tester.pumpAndSettle();

    expect(authRepository.signOutCallCount, 1);
    expect(find.text('Splash destination'), findsOneWidget);
  });

  testWidgets('Profile edit icon navigates to edit profile', (tester) async {
    await _setProfileSurface(tester);
    await tester.pumpWidget(_profileApp(profile: _profile()));
    await tester.pumpAndSettle();

    await tester.tap(find.byTooltip('Edit profile'));
    await tester.pumpAndSettle();

    expect(find.text('Edit profile destination'), findsOneWidget);
  });

  testWidgets('Bottom navigation renders with Profile active', (tester) async {
    await tester.pumpWidget(
      const ProviderScope(
        child: MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: Scaffold(
            body: DashboardBottomNavigation(
              activeTab: DashboardBottomNavTab.profile,
              showProfileBadge: false,
            ),
          ),
        ),
      ),
    );

    expect(find.text('Home'), findsOneWidget);
    expect(find.text('Reports'), findsOneWidget);
    // Ask is the raised centre button: no visible label, semantics only.
    expect(find.byKey(const ValueKey('bottom-nav-ask-false')), findsOneWidget);
    expect(find.text('Devices'), findsOneWidget);
    expect(find.text('Profile'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('bottom-nav-profile-true')),
      findsOneWidget,
    );
  });

  testWidgets('Debug builds show the Design System row in Settings', (
    tester,
  ) async {
    // flutter test runs in debug mode, so kDebugMode is true here; the row is
    // compiled out of release builds.
    await _setProfileSurface(tester);
    await tester.pumpWidget(_profileApp(profile: _profile()));
    await tester.pumpAndSettle();

    final row = find.byKey(const ValueKey('profile-design-system-dev'));
    await tester.scrollUntilVisible(row, 200);
    expect(row, findsOneWidget);
    expect(find.text('Design System (dev)'), findsOneWidget);

    await tester.tap(row);
    await tester.pumpAndSettle();

    expect(find.text('Design system destination'), findsOneWidget);
  });
}

Future<void> _setProfileSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _profileApp({
  required ProfileModel profile,
  AuthRepository? authRepository,
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.profile,
    routes: [
      GoRoute(
        path: AppRoutes.splash,
        builder: (_, _) => const Text('Splash destination'),
      ),
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => const Text('Dashboard destination'),
      ),
      GoRoute(
        path: AppRoutes.reports,
        builder: (_, _) => const Text('Reports destination'),
      ),
      GoRoute(
        path: AppRoutes.profileEdit,
        builder: (_, _) => const Text('Edit profile destination'),
      ),
      GoRoute(path: AppRoutes.profile, builder: (_, _) => const ProfilePage()),
      GoRoute(
        path: AppRoutes.devDesignSystem,
        builder: (_, _) => const Text('Design system destination'),
      ),
    ],
  );

  return ProviderScope(
    overrides: [
      profileRepositoryProvider.overrideWith(
        (ref) => _FakeProfileRepository(profile: profile),
      ),
      profileAuthRepositoryProvider.overrideWith(
        (ref) => authRepository ?? _FakeAuthRepository(),
      ),
    ],
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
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

class _FakeProfileRepository implements ProfileRepository {
  const _FakeProfileRepository({required this.profile});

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
  int signOutCallCount = 0;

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
    return const FirebaseAuthSession(
      email: 'ahmed@example.com',
      displayName: 'Ahmed',
    );
  }

  @override
  User? getCurrentFirebaseUser() {
    return null;
  }

  @override
  Future<CurrentUserModel> getCurrentUser() async {
    return const CurrentUserModel(
      uid: 'uid-1',
      email: 'ahmed@example.com',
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
  Future<void> signOut() async {
    signOutCallCount += 1;
  }
}
