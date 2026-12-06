import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/google_health_exception.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/google_health_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../google_health_fakes.dart';

void main() {
  testWidgets(
    'temporary connect failure shows provider message without reconnecting',
    (tester) async {
      await _setSurface(tester);
      final repository = FakeGoogleHealthRepository()
        ..connectError = const GoogleHealthException(
          GoogleHealthErrorKind.providerUnavailable,
        );
      await tester.pumpWidget(_app(repository, _FakeLauncher()));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('device-primary-action')));
      await tester.pumpAndSettle();
      expect(
        find.text(
          'Google Health is temporarily unavailable. Please try again later.',
        ),
        findsOneWidget,
      );
      expect(repository.calls.where((call) => call == 'connect'), hasLength(1));
    },
  );
  testWidgets('Connect opens Google consent in the system browser once, even '
      'with repeated taps', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository();
    final launcher = _FakeLauncher();

    await tester.pumpWidget(_app(repository, launcher));
    await tester.pumpAndSettle();

    expect(find.text('Not connected'), findsOneWidget);
    expect(_connectButton(tester).onPressed, isNotNull);
    expect(
      find.text(
        'Connecting this source will be available in an upcoming update.',
      ),
      findsNothing,
    );

    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await tester.tap(
      find.byKey(const ValueKey('device-primary-action')),
      warnIfMissed: false,
    );
    await _pumpConnecting(tester);

    expect(repository.calls.where((call) => call == 'connect'), hasLength(1));
    expect(launcher.opened, [repository.authorizationUrl]);
    // Stays disabled while the browser is open; explains what to do.
    expect(_connectButton(tester).onPressed, isNull);
    expect(
      find.text('Finish connecting in your browser, then return to RepoCare.'),
      findsOneWidget,
    );
  });

  testWidgets('returning without finishing (cancelled in the browser) '
      're-enables Connect after the status refresh', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository();

    await tester.pumpWidget(_app(repository, _FakeLauncher()));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await _pumpConnecting(tester);
    expect(_connectButton(tester).onPressed, isNull);

    // App resumes (RouteLifecycleListener calls refresh).
    await _container(
      tester,
    ).read(googleHealthControllerProvider.notifier).refresh();
    await tester.pumpAndSettle();

    expect(find.text('Not connected'), findsOneWidget);
    expect(_connectButton(tester).onPressed, isNotNull);
  });

  testWidgets('only Google HTTPS consent pages are opened', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository()
      ..authorizationUrl = Uri.parse('https://evil.example.com/login');
    final launcher = _FakeLauncher();

    await tester.pumpWidget(_app(repository, launcher));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await tester.pumpAndSettle();

    expect(launcher.opened, isEmpty);
    expect(
      find.text("Couldn't connect Google Health. Please try again."),
      findsOneWidget,
    );
    expect(_connectButton(tester).onPressed, isNotNull);
  });

  testWidgets('browser that cannot open and expired sessions are explained', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(FakeGoogleHealthRepository(), _FakeLauncher(result: false)),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await tester.pumpAndSettle();
    expect(
      find.text("Couldn't open the browser. Please try again."),
      findsOneWidget,
    );
    expect(_connectButton(tester).onPressed, isNotNull);

    await tester.pumpWidget(const SizedBox());
    final expired = FakeGoogleHealthRepository()
      ..connectError = const GoogleHealthException(
        GoogleHealthErrorKind.sessionExpired,
      );
    await tester.pumpWidget(_app(expired, _FakeLauncher()));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await tester.pumpAndSettle();
    expect(
      find.text(
        'Your session has expired. Sign out and sign in again, then try again.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('return link "connected" shows success only when the backend '
      'confirms the connection', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(lastSyncAt: null, lastSyncResult: null),
    );

    await tester.pumpWidget(
      _app(
        repository,
        _FakeLauncher(),
        result: GoogleHealthAuthorizationResult.connected,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('google-health-connected')), findsOne);
    expect(find.text('Google Health connected.'), findsOneWidget);
    expect(find.text('Connected'), findsOneWidget);

    // Same link while the backend still says NOT_CONNECTED: no false success.
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(
      _app(
        FakeGoogleHealthRepository(),
        _FakeLauncher(),
        result: GoogleHealthAuthorizationResult.connected,
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Google Health connected.'), findsNothing);
    expect(
      find.text("Couldn't connect Google Health. Please try again."),
      findsOneWidget,
    );
  });

  testWidgets('return link failures explain the reason and allow retrying', (
    tester,
  ) async {
    await _setSurface(tester);
    final cases = <(GoogleHealthAuthorizationResult, String)>[
      (
        GoogleHealthAuthorizationResult.denied,
        'Authorization was cancelled. You can connect at any time.',
      ),
      (
        GoogleHealthAuthorizationResult.accountNotLinked,
        "This Google account isn't set up for Google Health yet. Set up your "
            'Fitbit in the Fitbit app, then try again.',
      ),
      (
        GoogleHealthAuthorizationResult.alreadyLinked,
        'This Google Health account is already connected to another RepoCare '
            'account.',
      ),
      (
        GoogleHealthAuthorizationResult.insufficientScope,
        'No health data was shared. Connect again and allow access to your '
            'health data.',
      ),
      (
        GoogleHealthAuthorizationResult.invalidState,
        'The connection request expired. Please try again.',
      ),
    ];

    for (final (result, message) in cases) {
      await tester.pumpWidget(
        _app(FakeGoogleHealthRepository(), _FakeLauncher(), result: result),
      );
      await tester.pumpAndSettle();

      expect(find.text(message), findsOneWidget, reason: result.name);
      expect(_connectButton(tester).onPressed, isNotNull, reason: result.name);
      await tester.pumpWidget(const SizedBox());
    }
  });

  test('return link result codes map exactly; unknown codes are errors', () {
    expect(
      GoogleHealthAuthorizationResult.fromQuery('account_not_linked'),
      GoogleHealthAuthorizationResult.accountNotLinked,
    );
    expect(
      GoogleHealthAuthorizationResult.fromQuery('CONNECTED'),
      GoogleHealthAuthorizationResult.connected,
    );
    expect(
      GoogleHealthAuthorizationResult.fromQuery('something'),
      GoogleHealthAuthorizationResult.error,
    );
    expect(GoogleHealthAuthorizationResult.fromQuery(null), isNull);
  });

  testWidgets('Disconnect asks for confirmation; Cancel changes nothing', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(),
    );

    await tester.pumpWidget(_app(repository, _FakeLauncher()));
    await tester.pumpAndSettle();
    await tester.ensureVisible(
      find.byKey(const ValueKey('google-health-disconnect')),
    );
    await tester.tap(find.byKey(const ValueKey('google-health-disconnect')));
    await tester.pumpAndSettle();

    expect(find.text('Disconnect Google Health?'), findsOneWidget);
    expect(
      find.textContaining('Health data already synced stays in RepoCare.'),
      findsOneWidget,
    );

    await tester.tap(
      find.byKey(const ValueKey('google-health-disconnect-cancel')),
    );
    await tester.pumpAndSettle();

    expect(repository.calls, isNot(contains('disconnect')));
    expect(find.byKey(const ValueKey('google-health-connected')), findsOne);
  });

  testWidgets('confirmed Disconnect revokes access, keeps data, and offers '
      'Connect again', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(),
    );

    await tester.pumpWidget(_app(repository, _FakeLauncher()));
    await tester.pumpAndSettle();
    await tester.ensureVisible(
      find.byKey(const ValueKey('google-health-disconnect')),
    );
    await tester.tap(find.byKey(const ValueKey('google-health-disconnect')));
    await tester.pumpAndSettle();
    await tester.tap(
      find.byKey(const ValueKey('google-health-disconnect-confirm')),
    );
    await tester.pumpAndSettle();

    expect(repository.calls.where((c) => c == 'disconnect'), hasLength(1));
    // Only the connection is removed; no data deletion call exists or is made.
    expect(repository.calls.where((c) => c.contains('data')), isEmpty);
    expect(
      find.text(
        'Google Health disconnected. Your synced data was kept in RepoCare.',
      ),
      findsOneWidget,
    );
    expect(find.text('Disconnected'), findsOneWidget);
    expect(_connectButton(tester).onPressed, isNotNull);
  });

  testWidgets('failed Disconnect keeps the account connected and says so', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(statusJson: connectedStatus())
      ..disconnectError = const GoogleHealthException(
        GoogleHealthErrorKind.unexpected,
      );

    await tester.pumpWidget(_app(repository, _FakeLauncher()));
    await tester.pumpAndSettle();
    await tester.ensureVisible(
      find.byKey(const ValueKey('google-health-disconnect')),
    );
    await tester.tap(find.byKey(const ValueKey('google-health-disconnect')));
    await tester.pumpAndSettle();
    await tester.tap(
      find.byKey(const ValueKey('google-health-disconnect-confirm')),
    );
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('google-health-connected')), findsOne);
    expect(
      find.text("Couldn't disconnect Google Health. Please try again."),
      findsOneWidget,
    );
  });

  testWidgets('expired Google access offers Reconnect through the same flow', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(status: 'NEEDS_REAUTH'),
    );
    final launcher = _FakeLauncher();

    await tester.pumpWidget(_app(repository, launcher));
    await tester.pumpAndSettle();
    await tester.tap(
      find.byKey(const ValueKey('google-health-reconnect-action')),
    );
    await _pumpConnecting(tester);

    expect(repository.calls, contains('connect'));
    expect(launcher.opened, hasLength(1));
  });

  testWidgets('connect flow fits Arabic and large text', (tester) async {
    tester.view.physicalSize = const Size(320, 2600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      _app(
        FakeGoogleHealthRepository(),
        _FakeLauncher(),
        locale: const Locale('ar'),
        textScale: 1.3,
        result: GoogleHealthAuthorizationResult.accountNotLinked,
      ),
    );
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });
}

// The connect button shows a spinner while the browser is open, so the
// widget tree never settles: pump a few frames instead.
Future<void> _pumpConnecting(WidgetTester tester) async {
  for (var i = 0; i < 5; i++) {
    await tester.pump(const Duration(milliseconds: 50));
  }
}

class _FakeLauncher {
  _FakeLauncher({this.result = true});

  final bool result;
  final List<Uri> opened = [];

  Future<bool> call(Uri uri) async {
    opened.add(uri);
    return result;
  }
}

FilledButton _connectButton(WidgetTester tester) {
  return tester.widget<FilledButton>(
    find.descendant(
      of: find.byKey(const ValueKey('device-primary-action')),
      matching: find.byType(FilledButton),
    ),
  );
}

ProviderContainer _container(WidgetTester tester) {
  return ProviderScope.containerOf(
    tester.element(find.byType(GoogleHealthPage)),
  );
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _app(
  FakeGoogleHealthRepository repository,
  _FakeLauncher launcher, {
  GoogleHealthAuthorizationResult? result,
  Locale? locale,
  double textScale = 1,
}) {
  return ProviderScope(
    overrides: [
      googleHealthRepositoryProvider.overrideWith((ref) => repository),
      googleHealthBrowserLauncherProvider.overrideWith((ref) => launcher.call),
      googleHealthClockProvider.overrideWith(
        (ref) =>
            () => DateTime(2026, 11, 12, 14),
      ),
      devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(
          context,
        ).copyWith(textScaler: TextScaler.linear(textScale)),
        child: child!,
      ),
      home: GoogleHealthPage(authorizationResult: result),
    ),
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
