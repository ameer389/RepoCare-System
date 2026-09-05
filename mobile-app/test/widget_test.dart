import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_request_model.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_response_model.dart';
import 'package:mobile/features/authentication/data/models/current_user_model.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/authentication/presentation/pages/login_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_account_page.dart';
import 'package:mobile/features/authentication/presentation/pages/splash_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/main.dart' show RepoCareApp;

void main() {
  testWidgets('Splash page shows onboarding title', (tester) async {
    await tester.pumpWidget(
      const MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: SplashPage(),
      ),
    );

    expect(
      find.textContaining('Your health', findRichText: true),
      findsOneWidget,
    );
  });

  testWidgets('Auth onboarding navigation reaches dashboard', (tester) async {
    final authRepository = _FakeAuthRepository();

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authRepositoryProvider.overrideWith((ref) => authRepository),
        ],
        child: const RepoCareApp(),
      ),
    );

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

    await tapVisibleText('I already have an account');
    expect(find.text('Welcome back'), findsOneWidget);

    await tapVisibleText('Create account');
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
    expect(find.text('Dashboard'), findsOneWidget);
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

class _FakeAuthRepository implements AuthRepository {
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
  }) async {}

  @override
  User? getCurrentFirebaseUser() {
    return null;
  }

  @override
  Future<CurrentUserModel> getCurrentUser() {
    throw UnimplementedError();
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
