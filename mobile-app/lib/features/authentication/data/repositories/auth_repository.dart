import 'package:firebase_auth/firebase_auth.dart';

import '../datasources/auth_remote_datasource.dart';
import '../datasources/firebase_auth_datasource.dart';
import '../models/complete_registration_request_model.dart';
import '../models/complete_registration_response_model.dart';
import '../models/current_user_model.dart';

class FirebaseAuthSession {
  const FirebaseAuthSession({this.email, this.displayName});

  final String? email;
  final String? displayName;
}

// Separates authentication UI code from Firebase Auth and backend API details.
class AuthRepository {
  const AuthRepository(this._remoteDatasource, this._firebaseAuthDatasource);

  final AuthRemoteDatasource _remoteDatasource;
  final FirebaseAuthDatasource _firebaseAuthDatasource;

  Stream<User?> authStateChanges() {
    return _firebaseAuthDatasource.authStateChanges();
  }

  User? getCurrentFirebaseUser() {
    return _firebaseAuthDatasource.getCurrentUser();
  }

  FirebaseAuthSession? getCurrentFirebaseSession() {
    final user = _firebaseAuthDatasource.getCurrentUser();
    if (user == null) {
      return null;
    }

    return FirebaseAuthSession(
      email: user.email,
      displayName: user.displayName,
    );
  }

  Future<void> signInWithEmailAndPassword({
    required String email,
    required String password,
  }) async {
    await _firebaseAuthDatasource.signInWithEmailAndPassword(
      email: email,
      password: password,
    );
  }

  Future<void> createUserWithEmailAndPassword({
    required String email,
    required String password,
    String? displayName,
  }) async {
    await _firebaseAuthDatasource.createUserWithEmailAndPassword(
      email: email,
      password: password,
    );

    if (displayName != null && displayName.trim().isNotEmpty) {
      await _firebaseAuthDatasource.updateCurrentUserDisplayName(
        displayName.trim(),
      );
    }
  }

  Future<void> sendPasswordResetEmail({required String email}) {
    return _firebaseAuthDatasource.sendPasswordResetEmail(email: email);
  }

  Future<void> signOut() {
    return _firebaseAuthDatasource.signOut();
  }

  Future<String?> getIdToken({bool forceRefresh = false}) {
    return _firebaseAuthDatasource.getIdToken(forceRefresh: forceRefresh);
  }

  Future<CurrentUserModel> getCurrentUser() {
    return _remoteDatasource.getCurrentUser();
  }

  Future<CompleteRegistrationResponseModel> completeRegistration(
    CompleteRegistrationRequestModel request,
  ) {
    return _remoteDatasource.completeRegistration(request);
  }
}
