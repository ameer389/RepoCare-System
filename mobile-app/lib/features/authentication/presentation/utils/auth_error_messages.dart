import 'package:firebase_auth/firebase_auth.dart';

import '../../../../l10n/app_localizations.dart';

// Converts Firebase Auth errors into friendly localized messages.
String authErrorMessage(Object error, AppLocalizations l10n) {
  if (error is! FirebaseAuthException) {
    return l10n.authErrorDefault;
  }

  return switch (error.code) {
    'invalid-email' => l10n.authErrorInvalidEmail,
    'user-not-found' => l10n.authErrorUserNotFound,
    'wrong-password' => l10n.authErrorWrongPassword,
    'invalid-credential' => l10n.authErrorInvalidCredentials,
    'email-already-in-use' => l10n.authErrorEmailAlreadyInUse,
    'weak-password' => l10n.authErrorWeakPassword,
    'network-request-failed' => l10n.authErrorNetworkRequestFailed,
    'too-many-requests' => l10n.authErrorTooManyRequests,
    _ => l10n.authErrorDefault,
  };
}
