import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/devices/data/datasources/medtronic_remote_datasource.dart';
import 'package:mobile/features/devices/data/medtronic_account_binding.dart';
import 'package:mobile/features/devices/data/medtronic_exception.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';
import 'package:mobile/features/devices/data/repositories/medtronic_repository.dart';
import 'package:mobile/features/devices/presentation/controllers/medtronic_controller.dart';
import 'package:mobile/features/devices/presentation/providers/medtronic_providers.dart';

import '../medtronic_fakes.dart';

// A Firebase-shaped ID token for [uid] (unsigned: the client only decodes it).
String jwtFor(String uid, {String? userId}) {
  String part(Object json) =>
      base64Url.encode(utf8.encode(jsonEncode(json))).replaceAll('=', '');
  return '${part({'alg': 'RS256'})}.${part({'sub': uid, 'user_id': userId ?? uid})}.signature';
}

void main() {
  group('MedtronicAccountBindingInterceptor', () {
    late _Server server;
    setUp(() => server = _Server());

    Future<MedtronicErrorKind?> statusWith(
      String? token, {
      String uid = 'uid-a',
    }) async {
      final datasource = _datasource(server, _FixedToken(token));
      try {
        await datasource.getStatus(uid);
        return null;
      } on MedtronicException catch (error) {
        return error.kind;
      }
    }

    test('a token for the expected account is sent, with the header', () async {
      expect(await statusWith(jwtFor('uid-a')), isNull);
      expect(
        server.requests.single.headers[medtronicExpectedUidHeader],
        'uid-a',
      );
    });

    test(
      "another account's token is refused before anything is sent",
      () async {
        expect(
          await statusWith(jwtFor('uid-b')),
          MedtronicErrorKind.accountMismatch,
        );
        expect(server.requests, isEmpty);
      },
    );

    test('a missing, malformed or inconsistent token is refused', () async {
      for (final token in [
        null,
        'not-a-jwt',
        'a.b',
        'a.!!!.c',
        jwtFor('uid-a', userId: 'uid-b'),
        '${base64Url.encode(utf8.encode('{}'))}.${base64Url.encode(utf8.encode('[]'))}.s',
      ]) {
        expect(
          await statusWith(token),
          MedtronicErrorKind.accountMismatch,
          reason: '$token',
        );
      }
      expect(server.requests, isEmpty);
    });

    test(
      'a Medtronic request without an expected account is refused',
      () async {
        final client = _client(server, _FixedToken(jwtFor('uid-a')));
        await expectLater(
          client.dio.get<Map<String, dynamic>>('/devices/medtronic/status'),
          throwsA(
            isA<DioException>().having(
              (e) => e.error,
              'error',
              isA<MedtronicAccountMismatchError>(),
            ),
          ),
        );
        expect(server.requests, isEmpty);
      },
    );

    test('other API requests are untouched', () async {
      final client = _client(server, _FixedToken(null));
      await client.dio.get<Map<String, dynamic>>(
        '/devices/google-health/status',
      );
      expect(server.requests.single.path, '/devices/google-health/status');
    });

    test('every mutating call carries the uid it was started for', () async {
      final datasource = _datasource(server, _FixedToken(jwtFor('uid-a')));
      await datasource.connect('uid-a', 'patient@example.com');
      await datasource.sync('uid-a');
      await datasource.disconnect('uid-a');
      await datasource.getLatestGlucose('uid-a');
      await datasource.getGlucoseHistory('uid-a', GlucosePeriod.hours3);
      expect(server.requests, hasLength(5));
      expect(
        server.requests.map((r) => r.headers[medtronicExpectedUidHeader]),
        everyElement('uid-a'),
      );
    });
  });

  // The real stack: controller -> repository -> datasource -> Dio (auth then
  // binding interceptor) -> fake server. The account switches exactly while
  // the token is being fetched, i.e. after the controller's own check.
  group('account switch between the controller check and token acquisition', () {
    late _Server server;
    late FakeAuth auth;
    late _SwitchingToken token;
    late ProviderContainer c;
    late List<Uri> opened;
    final a = medtronicControllerProvider('user-a');

    setUp(() async {
      server = _Server(connected: true);
      auth = FakeAuth('user-a');
      addTearDown(auth.dispose);
      token = _SwitchingToken('user-a');
      final datasource = _datasource(server, token);
      opened = [];
      c = ProviderContainer(
        overrides: [
          // The real repository and datasource, not the fake.
          ...medtronicOverrides(
            MedtronicRepository(datasource),
            auth: auth.stream,
            launcher: (uri) async {
              opened.add(uri);
              return true;
            },
          ),
        ],
      );
      addTearDown(c.dispose);
      c.listen(authStateChangesProvider, (_, _) {});
      await c.read(authStateChangesProvider.future);
      c.listen(a, (_, _) {});
      await c.read(a.future);
      expect(
        c.read(a).requireValue.status.status,
        MedtronicConnectionStatus.connected,
      );
      server.requests.clear();
    });

    Future<void> act(
      Future<void> Function(MedtronicController controller) action, {
      required bool announce,
    }) async {
      // The next token fetched is user-b's; Firebase announces the switch
      // (authStateChanges) only when [announce] is true, as it may lag.
      token.switchOnNextFetch('user-b', () {
        if (announce) {
          auth.signIn('user-b');
        }
      });
      await action(c.read(a.notifier));
      await pumpEventQueue();
    }

    for (final announce in [true, false]) {
      final when = announce ? 'announced' : 'not yet announced';

      test('sync never reaches the server ($when)', () async {
        await act((controller) => controller.sync(), announce: announce);
        expect(server.requests, isEmpty);
        expect(server.mutations, isEmpty);
      });

      test('disconnect never reaches the server ($when)', () async {
        await act((controller) => controller.disconnect(), announce: announce);
        expect(server.requests, isEmpty);
        expect(server.mutations, isEmpty);
      });

      test('connect never reaches the server ($when)', () async {
        await act(
          (controller) => controller.connect('patient@example.com'),
          announce: announce,
        );
        expect(server.requests, isEmpty);
        expect(opened, isEmpty);
      });

      test(
        'reads are refused too and user-a state is not overwritten ($when)',
        () async {
          final before = c.read(a).requireValue;
          await act(
            (controller) => controller.selectPeriod(GlucosePeriod.hours3),
            announce: announce,
          );
          expect(server.requests, isEmpty);
          if (announce) {
            // Dropped entirely: the account changed.
            expect(c.read(a).requireValue.history, same(before.history));
          } else {
            // Same account still announced: the failure is shown, no data from B.
            expect(c.read(a).requireValue.history, isNull);
            expect(c.read(a).requireValue.historyFailed, isTrue);
          }
        },
      );
    }

    test('an unannounced switch tells the user the account changed', () async {
      await act((controller) => controller.sync(), announce: false);
      final state = c.read(a).requireValue;
      expect(state.feedback?.error, MedtronicErrorKind.accountMismatch);
      expect(state.syncing, isFalse);

      await act((controller) => controller.disconnect(), announce: false);
      expect(c.read(a).requireValue.notice, MedtronicNotice.accountChanged);
      expect(
        c.read(a).requireValue.status.status,
        MedtronicConnectionStatus.connected,
      );
    });

    test(
      'without a switch the same actions go through, bound to user-a',
      () async {
        await c.read(a.notifier).sync();
        expect(
          server.requests.map((r) => r.path),
          contains('/devices/medtronic/sync'),
        );
        expect(
          server.requests.map((r) => r.headers[medtronicExpectedUidHeader]),
          everyElement('user-a'),
        );
      },
    );
  });
}

MedtronicRemoteDatasource _datasource(_Server server, AuthInterceptor auth) =>
    MedtronicRemoteDatasource(_client(server, auth));

// Built exactly like medtronicRemoteDatasourceProvider: auth, then binding.
DioClient _client(_Server server, AuthInterceptor auth) {
  final client = DioClient(authInterceptor: auth)
    ..dio.interceptors.add(MedtronicAccountBindingInterceptor())
    ..dio.httpClientAdapter = server;
  return client;
}

// Stand-ins for the shared AuthInterceptor (which reads FirebaseAuth).
class _FixedToken extends AuthInterceptor {
  _FixedToken(this.token);

  final String? token;

  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    if (token != null) {
      options.headers['Authorization'] = 'Bearer $token';
    }
    handler.next(options);
  }
}

class _SwitchingToken extends AuthInterceptor {
  _SwitchingToken(this.uid);

  String uid;
  String? _next;
  void Function()? _onSwitch;

  void switchOnNextFetch(String next, void Function() onSwitch) {
    _next = next;
    _onSwitch = onSwitch;
  }

  @override
  Future<void> onRequest(
    RequestOptions options,
    RequestInterceptorHandler handler,
  ) async {
    // The account changes while the token is fetched (getIdToken is async).
    if (_next case final next?) {
      uid = next;
      _next = null;
      _onSwitch?.call();
    }
    await Future<void>.delayed(Duration.zero);
    options.headers['Authorization'] = 'Bearer ${jwtFor(uid)}';
    handler.next(options);
  }
}

// Records every request that actually reached the "backend".
class _Server implements HttpClientAdapter {
  _Server({this.connected = false});

  final bool connected;
  final List<RequestOptions> requests = [];

  Iterable<RequestOptions> get mutations =>
      requests.where((r) => r.method != 'GET');

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    requests.add(options);
    final Map<String, dynamic> data = switch (options.path) {
      '/devices/medtronic/status' => {
        'status': connected ? 'CONNECTED' : 'NOT_CONNECTED',
      },
      '/devices/medtronic/connection' => {'status': 'DISCONNECTED'},
      '/devices/medtronic/sync' => {'result': 'NO_NEW_DATA'},
      '/devices/medtronic/connect' => {
        'authorizationUrl':
            'https://carelink-login.minimed.eu/authorize?state=s',
      },
      '/devices/medtronic/glucose/latest' => {'reading': null, 'stale': true},
      '/devices/medtronic/glucose' => {
        'from': '2026-11-21T12:00:00Z',
        'to': '2026-11-22T12:00:00Z',
        'readings': <Object>[],
      },
      _ => <String, dynamic>{},
    };
    return ResponseBody.fromString(
      jsonEncode({'success': true, 'data': data}),
      200,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
