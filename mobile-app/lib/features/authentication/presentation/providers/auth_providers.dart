import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../../data/datasources/auth_remote_datasource.dart';
import '../../data/datasources/firebase_auth_datasource.dart';
import '../../data/models/complete_registration_request_model.dart';
import '../../data/repositories/auth_repository.dart';
import '../controllers/auth_route_controller.dart';

// Temporary data kept while the user moves through onboarding screens.
class AuthOnboardingDraft {
  const AuthOnboardingDraft({
    required this.fullName,
    required this.email,
    this.age,
    this.gender,
    this.heightCm,
    this.weightKg,
    this.chronicConditions = const [],
    this.healthGoals = const [],
  });

  final String fullName;
  final String email;
  final int? age;
  final String? gender;
  final double? heightCm;
  final double? weightKg;
  final List<String> chronicConditions;
  final List<String> healthGoals;

  AuthOnboardingDraft copyWith({
    String? fullName,
    String? email,
    int? age,
    String? gender,
    double? heightCm,
    double? weightKg,
    List<String>? chronicConditions,
    List<String>? healthGoals,
  }) {
    return AuthOnboardingDraft(
      fullName: fullName ?? this.fullName,
      email: email ?? this.email,
      age: age ?? this.age,
      gender: gender ?? this.gender,
      heightCm: heightCm ?? this.heightCm,
      weightKg: weightKg ?? this.weightKg,
      chronicConditions: chronicConditions ?? this.chronicConditions,
      healthGoals: healthGoals ?? this.healthGoals,
    );
  }

  // Required for registration; the full name may be missing when the Firebase
  // account has no display name (e.g. sign-up interrupted before it was set).
  bool get hasFullName => fullName.trim().isNotEmpty;

  bool get isComplete => toCompleteRegistrationRequest() != null;

  CompleteRegistrationRequestModel? toCompleteRegistrationRequest() {
    final age = this.age;
    final gender = this.gender;
    final heightCm = this.heightCm;
    final weightKg = this.weightKg;

    if (!ProfileContractValidation.name(fullName) ||
        !ProfileContractValidation.age(age) ||
        (gender != 'MALE' && gender != 'FEMALE') ||
        !ProfileContractValidation.height(heightCm) ||
        !ProfileContractValidation.weight(weightKg) ||
        !ProfileContractValidation.list(chronicConditions) ||
        !ProfileContractValidation.list(healthGoals)) {
      return null;
    }

    return CompleteRegistrationRequestModel(
      fullName: fullName.trim(),
      age: age!,
      gender: gender!,
      heightCm: heightCm!,
      weightKg: weightKg!,
      chronicConditions: chronicConditions,
      healthGoals: healthGoals,
    );
  }
}

class AuthOnboardingDraftNotifier extends Notifier<AuthOnboardingDraft?> {
  @override
  AuthOnboardingDraft? build() {
    return null;
  }

  void saveAccount({required String fullName, required String email}) {
    state = AuthOnboardingDraft(fullName: fullName, email: email);
  }

  // Starts (or resumes) onboarding for a signed-in user whose profile is not
  // complete. The name may be unknown: Personal Info then asks for it. Data
  // already entered for the same account is kept.
  void start({String? fullName, String? email}) {
    final name = fullName?.trim() ?? '';
    final address = email?.trim() ?? '';
    final draft = state;
    if (draft != null && draft.email == address) {
      if (!draft.hasFullName && name.isNotEmpty) {
        state = draft.copyWith(fullName: name);
      }
      return;
    }
    state = AuthOnboardingDraft(fullName: name, email: address);
  }

  // Never discards input: a missing draft is created instead of ignored.
  void savePersonalInfo({
    String? fullName,
    required int age,
    required String gender,
    required double heightCm,
    required double weightKg,
  }) {
    final name = fullName?.trim();
    state = _current.copyWith(
      fullName: name == null || name.isEmpty ? null : name,
      age: age,
      gender: gender,
      heightCm: heightCm,
      weightKg: weightKg,
    );
  }

  void saveHealthInfo({
    required List<String> chronicConditions,
    required List<String> healthGoals,
  }) {
    state = _current.copyWith(
      chronicConditions: chronicConditions,
      healthGoals: healthGoals,
    );
  }

  AuthOnboardingDraft get _current =>
      state ?? const AuthOnboardingDraft(fullName: '', email: '');

  void clear() {
    state = null;
  }
}

class AuthOnboardingErrors extends Notifier<Map<String, int?>> {
  @override
  Map<String, int?> build() => const {};

  void setFields(Map<String, int?> fields) => state = fields;
  void clear() => state = const {};
}

final authOnboardingErrorsProvider =
    NotifierProvider<AuthOnboardingErrors, Map<String, int?>>(
      AuthOnboardingErrors.new,
    );

// Provides the Firebase Auth SDK instance used by the auth datasource.
final firebaseAuthProvider = Provider<FirebaseAuth>((ref) {
  return FirebaseAuth.instance;
});

// Provides Firebase Auth operations without exposing SDK calls to screens.
final firebaseAuthDatasourceProvider = Provider<FirebaseAuthDatasource>((ref) {
  return FirebaseAuthDatasource(ref.watch(firebaseAuthProvider));
});

// Provides the auth datasource dependency to the presentation layer.
final authRemoteDatasourceProvider = Provider<AuthRemoteDatasource>((ref) {
  return AuthRemoteDatasource(ref.watch(dioClientProvider));
});

// Provides the auth repository so screens do not create API classes directly.
final authRepositoryProvider = Provider<AuthRepository>((ref) {
  return AuthRepository(
    ref.watch(authRemoteDatasourceProvider),
    ref.watch(firebaseAuthDatasourceProvider),
  );
});

// Exposes Firebase sign-in state for future auth-aware screens.
final authStateChangesProvider = StreamProvider<User?>((ref) {
  return ref.watch(authRepositoryProvider).authStateChanges();
});

// Keeps basic account data available for later onboarding steps.
final authOnboardingDraftProvider =
    NotifierProvider<AuthOnboardingDraftNotifier, AuthOnboardingDraft?>(
      AuthOnboardingDraftNotifier.new,
    );

// Provides the startup route decision flow for Splash and Login.
final authRouteControllerProvider = Provider<AuthRouteController>((ref) {
  return AuthRouteController(
    authRepository: ref.watch(authRepositoryProvider),
    onboardingDraft: ref.watch(authOnboardingDraftProvider.notifier),
  );
});
