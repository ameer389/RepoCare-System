import 'package:firebase_auth/firebase_auth.dart';

import '../datasources/auth_remote_datasource.dart';
import '../datasources/firebase_auth_datasource.dart';
import '../models/complete_registration_request_model.dart';
import '../models/complete_registration_response_model.dart';
import '../models/current_user_model.dart';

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

  Future<UserCredential> signInWithEmailAndPassword({
    required String email,
    required String password,
  }) {
    return _firebaseAuthDatasource.signInWithEmailAndPassword(
      email: email,
      password: password,
    );
  }

  Future<UserCredential> createUserWithEmailAndPassword({
    required String email,
    required String password,
  }) {
    return _firebaseAuthDatasource.createUserWithEmailAndPassword(
      email: email,
      password: password,
    );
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
