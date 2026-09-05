import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/auth_remote_datasource.dart';
import '../../data/datasources/firebase_auth_datasource.dart';
import '../../data/repositories/auth_repository.dart';

// Temporary data kept while the user moves through onboarding screens.
class AuthOnboardingDraft {
  const AuthOnboardingDraft({required this.fullName, required this.email});

  final String fullName;
  final String email;
}

class AuthOnboardingDraftNotifier extends Notifier<AuthOnboardingDraft?> {
  @override
  AuthOnboardingDraft? build() {
    return null;
  }

  void save({required String fullName, required String email}) {
    state = AuthOnboardingDraft(fullName: fullName, email: email);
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
