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
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/pages/edit_profile_page.dart';
import 'package:mobile/features/profile/presentation/pages/profile_page.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('Edit Profile page pre-fills profile values', (tester) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    expect(find.text('Edit profile'), findsOneWidget);
    expect(find.text('Ahmed'), findsWidgets);
    expect(find.text('ahmed@example.com'), findsOneWidget);
    expect(find.text('32'), findsOneWidget);
    expect(find.text('174'), findsOneWidget);
    expect(find.text('68'), findsOneWidget);
    expect(find.text('Hypertension'), findsOneWidget);
  });

  testWidgets('Email is shown but read-only', (tester) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    final emailField = tester.widget<TextField>(
      find.descendant(
        of: find.byKey(const ValueKey('edit-email-field')),
        matching: find.byType(TextField),
      ),
    );

    expect(emailField.enabled, isFalse);
    expect(emailField.readOnly, isTrue);
  });

  testWidgets('User can add and remove chronic conditions', (tester) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    await _addValue(tester, 'chronic', 'Asthma');
    expect(find.text('Asthma'), findsOneWidget);

    await tester.tap(_removeChip('chronic', 'Asthma'));
    await tester.pumpAndSettle();

    expect(find.text('Asthma'), findsNothing);
  });

  testWidgets('User can add and remove health goals', (tester) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    await _addValue(tester, 'goals', 'Sleep better');
    expect(find.text('Sleep better'), findsOneWidget);

    await tester.tap(_removeChip('goals', 'Sleep better'));
    await tester.pumpAndSettle();

    expect(find.text('Sleep better'), findsNothing);
  });

  testWidgets('User can add and remove allergies', (tester) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    await _addValue(tester, 'allergies', 'Dust');
    expect(find.text('Dust'), findsOneWidget);

    await tester.tap(_removeChip('allergies', 'Dust'));
    await tester.pumpAndSettle();

    expect(find.text('Dust'), findsNothing);
  });

  testWidgets('User can add and remove medications', (tester) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    await _addValue(tester, 'medications', 'Vitamin D');
    expect(find.text('Vitamin D'), findsOneWidget);

    await tester.tap(_removeChip('medications', 'Vitamin D'));
    await tester.pumpAndSettle();

    expect(find.text('Vitamin D'), findsNothing);
  });

  testWidgets('Save button shows validation messages when invalid', (
    tester,
  ) async {
    await _setEditSurface(tester);
    await tester.pumpWidget(_editProfileApp(_FakeProfileRepository()));
    await tester.pumpAndSettle();

    await tester.enterText(_field('edit-full-name-field'), '');
    await tester.enterText(_field('edit-age-field'), '0');
    await tester.enterText(_field('edit-height-field'), '');
    await tester.enterText(_field('edit-weight-field'), '0');
    await tester.tap(find.byKey(const ValueKey('edit-save-button')));
    await tester.pumpAndSettle();

    expect(find.text('Full name is required'), findsOneWidget);
    expect(find.text('Enter an age from 1 to 120.'), findsOneWidget);
    expect(find.text('Enter a height from 50 to 250 cm.'), findsOneWidget);
    expect(find.text('Enter a weight from 2 to 400 kg.'), findsOneWidget);
  });

  testWidgets('Save button submits when valid', (tester) async {
    await _setEditSurface(tester);
    final repository = _FakeProfileRepository(
      profile: _profile(allergies: const [], medications: const []),
    );

    await tester.pumpWidget(_editProfileApp(repository));
    await tester.pumpAndSettle();

    await _addValue(tester, 'allergies', 'Pollen');
    await _addValue(tester, 'medications', 'Vitamin D');
    await tester.tap(find.byKey(const ValueKey('edit-save-button')));
    await tester.pumpAndSettle();

    expect(repository.lastRequest?.allergies, ['Pollen']);
    expect(repository.lastRequest?.medications, ['Vitamin D']);
    expect(find.text('Profile'), findsWidgets);
  });

  testWidgets('Successful save refreshes Profile and removes optional badge', (
    tester,
  ) async {
    await _setEditSurface(tester);
    final repository = _FakeProfileRepository(
      profile: _profile(allergies: const [], medications: const []),
    );

    await tester.pumpWidget(_editProfileApp(repository));
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsNothing,
    );

    await _addValue(tester, 'allergies', 'Pollen');
    await _addValue(tester, 'medications', 'Vitamin D');
    await tester.tap(find.byKey(const ValueKey('edit-save-button')));
    await tester.pumpAndSettle();

    expect(find.text('Complete your health profile'), findsNothing);
    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsNothing,
    );
  });
}

Future<void> _setEditSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Finder _field(String key) {
  return find.descendant(
    of: find.byKey(ValueKey(key)),
    matching: find.byType(TextField),
  );
}

Future<void> _addValue(
  WidgetTester tester,
  String listKey,
  String value,
) async {
  final addFinder = _addChip(listKey);
  await tester.scrollUntilVisible(
    addFinder,
    250,
    scrollable: find.byType(Scrollable).first,
  );
  await tester.drag(find.byType(Scrollable).first, const Offset(0, -180));
  await tester.pumpAndSettle();
  await tester.tap(addFinder);
  await tester.pumpAndSettle();
  await tester.enterText(
    find.byKey(const ValueKey('edit-add-value-field')),
    value,
  );
  await tester.tap(find.byKey(const ValueKey('edit-add-value-confirm')));
  await tester.pumpAndSettle();
}

Finder _addChip(String listKey) {
  return find.byKey(ValueKey('edit-add-$listKey'));
}

Finder _removeChip(String listKey, String value) {
  return find.byKey(ValueKey('edit-remove-$listKey-$value'));
}

Widget _editProfileApp(_FakeProfileRepository repository) {
  final router = GoRouter(
    initialLocation: AppRoutes.profileEdit,
    routes: [
      GoRoute(path: AppRoutes.profile, builder: (_, _) => const ProfilePage()),
      GoRoute(
        path: AppRoutes.profileEdit,
        builder: (_, _) => const EditProfilePage(),
      ),
    ],
  );

  return ProviderScope(
    overrides: [
      profileRepositoryProvider.overrideWith((ref) => repository),
      profileAuthRepositoryProvider.overrideWith(
        (ref) => _FakeAuthRepository(),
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
  List<String> allergies = const ['Pollen'],
  List<String> medications = const ['Amlodipine'],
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
  _FakeProfileRepository({ProfileModel? profile})
    : profile = profile ?? _profile();

  ProfileModel profile;
  UpdateProfileRequestModel? lastRequest;

  @override
  Future<ProfileModel> getProfile() async {
    return profile;
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) async {
    lastRequest = request;
    profile = ProfileModel(
      uid: profile.uid,
      email: profile.email,
      fullName: request.fullName,
      age: request.age,
      gender: request.gender,
      heightCm: request.heightCm,
      weightKg: request.weightKg,
      chronicConditions: request.chronicConditions,
      healthGoals: request.healthGoals,
      allergies: request.allergies,
      medications: request.medications,
    );
    return const UpdateProfileResponseModel(
      success: true,
      message: 'Updated',
      updatedAt: '2026-09-13T12:00:00Z',
    );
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
  Future<void> signOut() async {}
}
