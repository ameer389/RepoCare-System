import 'package:dio/dio.dart';
import 'package:firebase_auth/firebase_auth.dart';

// Adds the Firebase ID token to protected backend API requests when signed in.
class AuthInterceptor extends Interceptor {
  AuthInterceptor();

  @override
  void onRequest(
    RequestOptions options,
    RequestInterceptorHandler handler,
  ) async {
    String? token;

    // Reads the token from Firebase Auth, but keeps the request working if none exists.
    try {
      token = await FirebaseAuth.instance.currentUser?.getIdToken();
    } on Object {
      token = null;
    }

    if (token != null && token.isNotEmpty) {
      options.headers['Authorization'] = 'Bearer $token';
    }

    handler.next(options);
  }
}
