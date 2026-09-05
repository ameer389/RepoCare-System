import 'package:firebase_auth/firebase_auth.dart';

// Wraps Firebase Authentication so repositories do not call the SDK directly.
class FirebaseAuthDatasource {
  const FirebaseAuthDatasource(this._firebaseAuth);

  final FirebaseAuth _firebaseAuth;

  // Emits the current Firebase user whenever sign-in state changes.
  Stream<User?> authStateChanges() {
    return _firebaseAuth.authStateChanges();
  }

  // Returns the currently signed-in Firebase user, if there is one.
  User? getCurrentUser() {
    return _firebaseAuth.currentUser;
  }

  // Signs in with Firebase Email/Password authentication.
  Future<UserCredential> signInWithEmailAndPassword({
    required String email,
    required String password,
  }) {
    return _firebaseAuth.signInWithEmailAndPassword(
      email: email,
      password: password,
    );
  }

  // Creates a Firebase Email/Password account.
  Future<UserCredential> createUserWithEmailAndPassword({
    required String email,
    required String password,
  }) {
    return _firebaseAuth.createUserWithEmailAndPassword(
      email: email,
      password: password,
    );
  }

  // Sends Firebase's password reset email for an existing account.
  Future<void> sendPasswordResetEmail({required String email}) {
    return _firebaseAuth.sendPasswordResetEmail(email: email);
  }

  // Signs the current Firebase user out of the app.
  Future<void> signOut() {
    return _firebaseAuth.signOut();
  }

  // Updates the Firebase profile name after account creation.
  Future<void> updateCurrentUserDisplayName(String displayName) async {
    final user = _firebaseAuth.currentUser;
    if (user == null) {
      return;
    }

    await user.updateDisplayName(displayName);
  }

  // Gets the Firebase ID token that the backend verifies with Firebase Admin.
  Future<String?> getIdToken({bool forceRefresh = false}) async {
    final user = _firebaseAuth.currentUser;
    if (user == null) {
      return null;
    }

    return user.getIdToken(forceRefresh);
  }
}
