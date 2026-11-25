import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';

class _TestAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    options.headers['Authorization'] = 'Bearer test-token';
    handler.next(options);
  }
}

void main() {
  test(
    'language follows effective locale on each authenticated request',
    () async {
      var locale = const Locale('ar');
      final client = DioClient(
        authInterceptor: _TestAuthInterceptor(),
        effectiveLocale: () => locale,
      );
      final requests = <RequestOptions>[];
      client.dio.interceptors.add(
        InterceptorsWrapper(
          onRequest: (options, handler) {
            requests.add(options);
            handler.resolve(Response(requestOptions: options, statusCode: 200));
          },
        ),
      );

      await client.dio.get<void>(
        '/reports/rep/insight',
        options: Options(headers: {'X-Custom': 'kept'}, extra: {'marker': 7}),
      );
      locale = const Locale('en');
      await client.dio.get<void>('/reports/rep/insight');
      locale = const Locale('fr');
      await client.dio.get<void>('/reports/rep/insight');
      await client.dio.get<void>(
        '/reports/rep/insight',
        options: Options(
          headers: {'Accept-Language': 'ar', 'X-Custom': 'again'},
        ),
      );

      expect(requests.map((r) => r.headers['Accept-Language']), [
        'ar',
        'en',
        'en',
        'ar',
      ]);
      expect(
        requests.every(
          (r) => r.headers['Authorization'] == 'Bearer test-token',
        ),
        isTrue,
      );
      expect(requests.first.headers['X-Custom'], 'kept');
      expect(requests.first.extra['marker'], 7);
      expect(requests.last.headers['X-Custom'], 'again');
      expect(requests.first.path, '/reports/rep/insight');
    },
  );
}
