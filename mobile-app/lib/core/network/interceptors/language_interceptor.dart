import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';

/// The locale is read for each request so a later app locale change is used.
class LanguageInterceptor extends Interceptor {
  LanguageInterceptor(this.effectiveLocale);

  final Locale Function() effectiveLocale;

  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    // A caller's explicit language choice takes precedence for that request.
    if (!options.headers.keys.any(
      (key) => key.toLowerCase() == 'accept-language',
    )) {
      options.headers['Accept-Language'] =
          effectiveLocale().languageCode.toLowerCase() == 'ar' ? 'ar' : 'en';
    }
    handler.next(options);
  }
}
