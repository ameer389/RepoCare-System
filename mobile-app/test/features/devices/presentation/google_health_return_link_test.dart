import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/google_health_routes.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../google_health_fakes.dart';

const _cancelled = 'Authorization was cancelled. You can connect at any time.';

void main() {
  testWidgets('return link delivered by the platform while the Google Health '
      'page is open shows the result, every time it arrives', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository();
    final router = _router(AppRoutes.devicesGoogleHealth);

    await tester.pumpWidget(_app(router, repository));
    await tester.pumpAndSettle();
    expect(find.text(_cancelled), findsNothing);
    final statusCallsBefore = _statusCalls(repository);

    await _deliverAppLink(
      tester,
      'repocare://devices/google-health?result=denied',
    );

    expect(find.text(_cancelled), findsOneWidget);
    // The result is consumed: the location no longer carries it.
    expect(
      router.routerDelegate.currentConfiguration.uri.toString(),
      AppRoutes.devicesGoogleHealth,
    );
    expect(_statusCalls(repository), greaterThan(statusCallsBefore));

    // The same code again (second cancel) is handled again.
    final statusCallsAfterFirst = _statusCalls(repository);
    await _deliverAppLink(
      tester,
      'repocare://devices/google-health?result=denied',
    );
    expect(_statusCalls(repository), greaterThan(statusCallsAfterFirst));
    expect(find.text(_cancelled), findsOneWidget);
  });

  testWidgets('return link opening the app from another screen lands on '
      'Google Health with the confirmed result', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(lastSyncAt: null, lastSyncResult: null),
    );
    final router = _router('/elsewhere');

    await tester.pumpWidget(_app(router, repository));
    await tester.pumpAndSettle();
    await _deliverAppLink(
      tester,
      'repocare://devices/google-health?result=connected',
    );

    expect(find.byKey(const ValueKey('google-health-connected')), findsOne);
    expect(find.text('Google Health connected.'), findsOneWidget);
  });
}

int _statusCalls(FakeGoogleHealthRepository repository) =>
    repository.calls.where((call) => call == 'status').length;

// Same message the Android/iOS embedding sends for an incoming app link.
Future<void> _deliverAppLink(WidgetTester tester, String link) async {
  final message = const JSONMethodCodec().encodeMethodCall(
    MethodCall('pushRouteInformation', {'location': link, 'state': null}),
  );
  await tester.binding.defaultBinaryMessenger.handlePlatformMessage(
    'flutter/navigation',
    message,
    (_) {},
  );
  await tester.pumpAndSettle();
}

GoRouter _router(String initialLocation) {
  return GoRouter(
    initialLocation: initialLocation,
    routes: [
      GoRoute(path: '/elsewhere', builder: (_, _) => const Placeholder()),
      ...googleHealthRoutes(),
    ],
  );
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _app(GoRouter router, FakeGoogleHealthRepository repository) {
  return ProviderScope(
    overrides: [
      googleHealthRepositoryProvider.overrideWith((ref) => repository),
      googleHealthBrowserLauncherProvider.overrideWith(
        (ref) =>
            (uri) async => true,
      ),
      googleHealthClockProvider.overrideWith(
        (ref) =>
            () => DateTime(2026, 11, 12, 14),
      ),
      devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
