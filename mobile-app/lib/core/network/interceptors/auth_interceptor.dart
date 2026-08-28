import 'package:dio/dio.dart';

/// Placeholder for attaching authentication credentials to future requests.
class AuthInterceptor extends Interceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}
