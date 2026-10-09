import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:pretty_dio_logger/pretty_dio_logger.dart';

import '../config/app_config.dart';
import 'interceptors/auth_interceptor.dart';

// Creates the Dio client used to call RepoCare backend APIs.
// The mobile app consumes backend endpoints and does not access Firestore directly.
class DioClient {
  DioClient({AuthInterceptor? authInterceptor})
    : dio = Dio(
        BaseOptions(
          baseUrl: AppConfig.baseUrl,
          connectTimeout: AppConfig.connectTimeout,
          receiveTimeout: AppConfig.receiveTimeout,
          headers: const {'Accept': 'application/json'},
        ),
      ) {
    // Adds authentication headers before protected API requests are sent.
    dio.interceptors.add(authInterceptor ?? AuthInterceptor());

    if (kDebugMode) {
      // Logs network traffic during development only.
      dio.interceptors.add(
        PrettyDioLogger(
          requestHeader: false,
          requestBody: false,
          responseHeader: false,
          responseBody: false,
        ),
      );
    }
  }

  final Dio dio;
}
