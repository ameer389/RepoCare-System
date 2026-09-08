import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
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

  CompleteRegistrationRequestModel? toCompleteRegistrationRequest() {
    final age = this.age;
    final gender = this.gender;
    final heightCm = this.heightCm;
    final weightKg = this.weightKg;

    if (fullName.trim().isEmpty ||
        age == null ||
        gender == null ||
        heightCm == null ||
        weightKg == null) {
      return null;
    }

    return CompleteRegistrationRequestModel(
      fullName: fullName.trim(),
      age: age,
      gender: gender,
      heightCm: heightCm,
      weightKg: weightKg,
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

  void savePersonalInfo({
    required int age,
    required String gender,
    required double heightCm,
    required double weightKg,
  }) {
    final draft = state;
    if (draft == null) {
      return;
    }

    state = draft.copyWith(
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
    final draft = state;
    if (draft == null) {
      return;
    }

    state = draft.copyWith(
      chronicConditions: chronicConditions,
      healthGoals: healthGoals,
    );
  }

  void clear() {
    state = null;
  }
}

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
