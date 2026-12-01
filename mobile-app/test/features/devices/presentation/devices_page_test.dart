import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/devices_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_insights_page.dart';
import 'package:mobile/features/devices/presentation/pages/google_health_page.dart';
import 'package:mobile/features/devices/presentation/pages/repocare_band_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../google_health_fakes.dart';
import '../nightscout_fakes.dart';

void main() {
  testWidgets(
    'shows the three sources as not connected when no device is linked',
    (tester) async {
      await _setDevicesSurface(tester);

      await tester.pumpWidget(_devicesApp(_FakeDevicesRepository(const [])));
      await tester.pumpAndSettle();

      expect(find.text('Devices'), findsWidgets);
      expect(find.text('Health data sources'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('device-source-googleHealth')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('device-source-repoCareBand')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('device-source-glucoseInsights')),
        findsOneWidget,
      );
      // The legacy Medtronic card is no longer offered.
      expect(
        find.byKey(const ValueKey('device-source-medtronic')),
        findsNothing,
      );
      expect(find.text('Google Health'), findsOneWidget);
      expect(find.text('RepoCare Band'), findsOneWidget);
      expect(find.text('Glucose Insights'), findsOneWidget);
      expect(find.text('Medtronic'), findsNothing);
      // Google Health, RepoCare Band and Glucose Insights.
      expect(find.text('Not connected'), findsNWidgets(3));
      expect(find.textContaining('Last synced'), findsNothing);
      expect(find.textContaining('Battery'), findsNothing);
      expect(
        find.byKey(const ValueKey('bottom-nav-devices-true')),
        findsOneWidget,
      );
    },
  );

  testWidgets('shows only backend-provided status, sync time, and battery', (
    tester,
  ) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository([
          _device(
            deviceType: 'REPOCARE_BAND',
            status: 'LOW_BATTERY',
            batteryLevel: 12,
            lastSyncAt: '2026-07-04T12:00:00Z',
          ),
        ]),
      ),
    );
    await tester.pumpAndSettle();

    final band = find.byKey(const ValueKey('device-source-repoCareBand'));
    expect(
      find.descendant(of: band, matching: find.text('Low battery')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: band, matching: find.text('Battery 12%')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: band, matching: find.textContaining('Last synced')),
      findsOneWidget,
    );
    // Google Health and Glucose Insights.
    expect(find.text('Not connected'), findsNWidgets(2));
  });

  testWidgets('loading state shows a progress indicator', (tester) async {
    await _setDevicesSurface(tester);
    final completer = Completer<GetDevicesResponse>();

    await tester.pumpWidget(
      _devicesApp(_CompleterDevicesRepository(completer)),
    );
    await tester.pump();

    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    expect(find.text('Not connected'), findsNothing);

    completer.complete(const GetDevicesResponse());
  });

  testWidgets('error keeps sources visible as status unavailable and retries', (
    tester,
  ) async {
    await _setDevicesSurface(tester);
    final repository = _FailOnceDevicesRepository();

    await tester.pumpWidget(_devicesApp(repository));
    await tester.pumpAndSettle();

    expect(find.text('Unable to load device status.'), findsOneWidget);
    // Google Health status comes from its own endpoint, which still loaded.
    expect(find.text('Status unavailable'), findsOneWidget);
    expect(
      find.descendant(
        of: find.byKey(const ValueKey('device-source-googleHealth')),
        matching: find.text('Not connected'),
      ),
      findsOneWidget,
    );
    // So does Glucose Insights.
    expect(
      find.descendant(
        of: find.byKey(const ValueKey('device-source-glucoseInsights')),
        matching: find.text('Not connected'),
      ),
      findsOneWidget,
    );

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(repository.callCount, 2);
    expect(find.text('Unable to load device status.'), findsNothing);
    expect(find.text('Not connected'), findsNWidgets(3));
  });

  testWidgets('Arabic error state fits a narrow phone without overflow', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 1400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      _devicesApp(_FailOnceDevicesRepository(), locale: const Locale('ar')),
    );
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    expect(find.text('إعادة المحاولة'), findsOneWidget);
  });

  testWidgets('each source card opens its detail screen and back returns', (
    tester,
  ) async {
    await _setDevicesSurface(tester);
    final router = GoRouter(
      initialLocation: AppRoutes.devices,
      routes: [
        GoRoute(
          path: AppRoutes.devices,
          builder: (_, _) => const DevicesPage(),
        ),
        GoRoute(
          path: AppRoutes.devicesGoogleHealth,
          builder: (_, _) => const GoogleHealthPage(),
        ),
        GoRoute(
          path: AppRoutes.devicesRepoCareBand,
          builder: (_, _) => const RepoCareBandPage(),
        ),
        GoRoute(
          path: AppRoutes.devicesGlucoseInsights,
          builder: (_, _) => const GlucoseInsightsPage(),
        ),
      ],
    );

    await tester.pumpWidget(
      _scope(
        _FakeDevicesRepository(const []),
        MaterialApp.router(
          routerConfig: router,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
        ),
      ),
    );
    await tester.pumpAndSettle();

    final destinations = {
      'googleHealth': GoogleHealthPage,
      'repoCareBand': RepoCareBandPage,
      'glucoseInsights': GlucoseInsightsPage,
    };
    for (final entry in destinations.entries) {
      await tester.tap(find.byKey(ValueKey('device-source-${entry.key}')));
      await tester.pumpAndSettle();
      expect(find.byType(entry.value), findsOneWidget);
      expect(find.text('Coming soon'), findsNothing);

      await tester.tap(find.byTooltip('Back'));
      await tester.pumpAndSettle();
      expect(find.byType(DevicesPage), findsOneWidget);
      expect(find.byType(entry.value), findsNothing);
    }
  });

  testWidgets('renders Arabic strings', (tester) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(
      _devicesApp(_FakeDevicesRepository(const []), locale: const Locale('ar')),
    );
    await tester.pumpAndSettle();

    expect(find.text('الأجهزة'), findsWidgets);
    expect(find.text('مصادر البيانات الصحية'), findsOneWidget);
    expect(find.text('سوار RepoCare'), findsOneWidget);
    expect(find.text('رؤى الجلوكوز'), findsOneWidget);
    expect(find.text('غير متصل'), findsNWidgets(3));
  });

  testWidgets('Glucose Insights card shows its own status and last sync', (
    tester,
  ) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository(const []),
        nightscout: FakeNightscoutRepository(statusJson: nightscoutStatus()),
      ),
    );
    await tester.pumpAndSettle();

    final card = find.byKey(const ValueKey('device-source-glucoseInsights'));
    expect(
      find.descendant(of: card, matching: find.text('Synced')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: card, matching: find.textContaining('Last synced')),
      findsOneWidget,
    );
  });

  testWidgets('Glucose Insights card maps reconnect and feature-off states', (
    tester,
  ) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository(const []),
        nightscout: FakeNightscoutRepository(
          statusJson: nightscoutStatus(state: 'AUTH_FAILED'),
        ),
      ),
    );
    await tester.pumpAndSettle();
    final card = find.byKey(const ValueKey('device-source-glucoseInsights'));
    expect(
      find.descendant(of: card, matching: find.text('Reconnect required')),
      findsOneWidget,
    );

    // 404: the feature is disabled on the server; shown as not connected.
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository(const []),
        nightscout: FakeNightscoutRepository(
          statusError: const NightscoutException(
            NightscoutErrorKind.notAvailable,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(
      find.descendant(of: card, matching: find.text('Not connected')),
      findsOneWidget,
    );
    expect(find.text('Status unavailable'), findsNothing);
  });

  testWidgets('Devices tab in the bottom navigation opens the Devices page', (
    tester,
  ) async {
    await _setDevicesSurface(tester);
    final router = GoRouter(
      initialLocation: '/start',
      routes: [
        GoRoute(
          path: '/start',
          builder: (_, _) => const Scaffold(
            body: Align(
              alignment: Alignment.bottomCenter,
              child: DashboardBottomNavigation(),
            ),
          ),
        ),
        GoRoute(
          path: AppRoutes.devices,
          builder: (_, _) => const DevicesPage(),
        ),
      ],
    );

    await tester.pumpWidget(
      _scope(
        _FakeDevicesRepository(const []),
        MaterialApp.router(
          routerConfig: router,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('bottom-nav-devices-false')));
    await tester.pumpAndSettle();

    expect(find.byType(DevicesPage), findsOneWidget);
    expect(find.text('Coming soon'), findsNothing);
  });
}

Future<void> _setDevicesSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _scope(
  DevicesRepository repository,
  Widget child, {
  FakeNightscoutRepository? nightscout,
}) {
  return ProviderScope(
    overrides: [
      devicesRepositoryProvider.overrideWith((ref) => repository),
      googleHealthRepositoryProvider.overrideWith(
        (ref) => FakeGoogleHealthRepository(),
      ),
      nightscoutRepositoryProvider.overrideWith(
        (ref) => nightscout ?? FakeNightscoutRepository(),
      ),
      nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: child,
  );
}

Widget _devicesApp(
  DevicesRepository repository, {
  Locale? locale,
  FakeNightscoutRepository? nightscout,
}) {
  return _scope(
    repository,
    nightscout: nightscout,
    MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: const DevicesPage(),
    ),
  );
}

DeviceModel _device({
  required String deviceType,
  required String status,
  int? batteryLevel,
  String? lastSyncAt,
}) {
  return DeviceModel(
    deviceId: 'dev_001',
    deviceName: 'Device',
    deviceType: deviceType,
    connectionSource: 'FLUTTER_BLE',
    gatewayId: null,
    status: status,
    batteryLevel: batteryLevel,
    lastSyncAt: lastSyncAt,
    createdAt: '2026-07-01T10:00:00Z',
    updatedAt: '2026-07-04T12:00:00Z',
  );
}

class _FakeDevicesRepository implements DevicesRepository {
  const _FakeDevicesRepository(this.devices);

  final List<DeviceModel> devices;

  @override
  Future<GetDevicesResponse> getDevices() async {
    return GetDevicesResponse(devices: devices);
  }
}

class _CompleterDevicesRepository implements DevicesRepository {
  const _CompleterDevicesRepository(this.completer);

  final Completer<GetDevicesResponse> completer;

  @override
  Future<GetDevicesResponse> getDevices() => completer.future;
}

class _FailOnceDevicesRepository implements DevicesRepository {
  int callCount = 0;

  @override
  Future<GetDevicesResponse> getDevices() async {
    callCount += 1;
    if (callCount == 1) {
      throw StateError('network failure');
    }
    return const GetDevicesResponse();
  }
}
