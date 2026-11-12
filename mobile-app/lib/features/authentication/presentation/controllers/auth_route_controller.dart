import '../../data/models/current_user_model.dart';
import '../../data/repositories/auth_repository.dart';
import '../providers/auth_providers.dart';

enum AuthRouteDestination { splash, login, dashboard, onboarding }

// Decides which auth route the app should show for the current Firebase user.
class AuthRouteController {
  const AuthRouteController({
    required this.authRepository,
    required this.onboardingDraft,
  });

  final AuthRepository authRepository;
  final AuthOnboardingDraftNotifier onboardingDraft;

  Future<AuthRouteDestination> resolveStartupDestination() async {
    final firebaseSession = authRepository.getCurrentFirebaseSession();
    if (firebaseSession == null) {
      return AuthRouteDestination.splash;
    }

    final backendUser = await authRepository.getCurrentUser();
    return _destinationForSignedInUser(firebaseSession, backendUser);
  }

  Future<AuthRouteDestination> resolveSignedInDestination() async {
    final firebaseSession = authRepository.getCurrentFirebaseSession();
    if (firebaseSession == null) {
      return AuthRouteDestination.login;
    }

    final backendUser = await authRepository.getCurrentUser();
    return _destinationForSignedInUser(firebaseSession, backendUser);
  }

  AuthRouteDestination _destinationForSignedInUser(
    FirebaseAuthSession? firebaseSession,
    CurrentUserModel backendUser,
  ) {
    if (backendUser.profileCompleted) {
      onboardingDraft.clear();
      return AuthRouteDestination.dashboard;
    }

    final fullName = _firstFilled(
      firebaseSession?.displayName,
      backendUser.displayName,
    );
    final email = _firstFilled(firebaseSession?.email, backendUser.email);

    // Always start onboarding, even without a display name: Personal Info
    // asks for the name when it is unknown. (Previously no draft was created
    // and every later step was silently discarded.)
    onboardingDraft.start(fullName: fullName, email: email);

    return AuthRouteDestination.onboarding;
  }

  String? _firstFilled(String? first, String? second) {
    final firstValue = first?.trim();
    if (firstValue != null && firstValue.isNotEmpty) {
      return firstValue;
    }

    final secondValue = second?.trim();
    if (secondValue != null && secondValue.isNotEmpty) {
      return secondValue;
    }

    return null;
  }
}
