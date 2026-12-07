import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_card.dart';
import 'package:mobile/core/widgets/app_error_state.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_skeleton.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/devices_page.dart';
import 'package:mobile/features/devices/presentation/pages/google_health_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_insights_page.dart';
import 'package:mobile/features/devices/presentation/pages/repocare_band_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../devices_test_helpers.dart';
import '../google_health_fakes.dart';
import '../nightscout_fakes.dart';

void main() {
  Finder card(String source) => find.byKey(ValueKey('device-source-$source'));
  Finder inCard(String source, Finder matching) =>
      find.descendant(of: card(source), matching: matching);
  double top(WidgetTester tester, String source) =>
      tester.getTopLeft(card(source)).dy;

  testWidgets('header, plain status sentences and chips when nothing is '
      'connected, the band included', (tester) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(_devicesApp(_FakeDevicesRepository(const [])));
    await tester.pumpAndSettle();

    // Tab root: large title + one muted line, no back button, no summary.
    expect(find.text('Devices'), findsWidgets);
    expect(
      find.text(
        'Connect your health data sources so their readings appear in '
        'RepoCare',
      ),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('app-page-header-back')), findsNothing);
    expect(
      find.byKey(const ValueKey('devices-connected-summary')),
      findsNothing,
    );

    expect(inCard('googleHealth', find.text('Google Health')), findsOneWidget);
    expect(inCard('googleHealth', find.text('Fitbit')), findsOneWidget);
    expect(
      inCard('googleHealth', find.text('Heart rate, sleep, steps…')),
      findsOneWidget,
    );
    expect(
      inCard(
        'googleHealth',
        find.byKey(const ValueKey('device-status-notConnected')),
      ),
      findsOneWidget,
    );
    expect(
      inCard('glucoseInsights', find.text('Glucose readings')),
      findsOneWidget,
    );
    expect(inCard('glucoseInsights', find.text('Nightscout')), findsOneWidget);
    // The band connects over Bluetooth now: a plain "Not connected" source.
    expect(
      inCard(
        'repoCareBand',
        find.byKey(const ValueKey('device-status-notConnected')),
      ),
      findsOneWidget,
    );
    expect(
      inCard('repoCareBand', find.text('Heart rate, SpO₂, temperature')),
      findsOneWidget,
    );
    expect(find.text('Coming soon'), findsNothing);
    expect(find.text('Not connected'), findsNWidgets(3));
    expect(find.textContaining('last synced'), findsNothing);
    expect(find.byKey(const ValueKey('device-battery')), findsNothing);

    // Identity tiles and the informational footer.
    expect(
      tester
          .widget<AppIconTile>(inCard('repoCareBand', find.byType(AppIconTile)))
          .icon,
      Icons.watch_outlined,
    );
    final note = tester.widget<AppInfoNote>(
      find.byKey(const ValueKey('devices-informational-note')),
    );
    expect(
      note.text,
      'Device readings are informational and do not replace medical advice.',
    );
    expect(
      find.byKey(const ValueKey('bottom-nav-devices-true')),
      findsOneWidget,
    );
    // Not connected cards stay plain white.
    expect(tester.widget<AppCard>(card('googleHealth')).gradient, isNull);
  });

  testWidgets('connected sources come first with their last sync, a green '
      'wash and a "{n} connected" summary', (tester) async {
    await _setDevicesSurface(tester);
    final nightscout = FakeNightscoutRepository(
      statusJson: nightscoutStatus(state: 'CONNECTED'),
    );

    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository(const []),
        googleHealth: FakeGoogleHealthRepository(statusJson: connectedStatus()),
        nightscout: nightscout,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('2 connected'), findsOneWidget);
    for (final source in ['googleHealth', 'glucoseInsights']) {
      expect(
        inCard(source, find.byKey(const ValueKey('device-status-connected'))),
        findsOneWidget,
      );
      expect(
        inCard(source, find.textContaining('Connected · last synced')),
        findsOneWidget,
      );
      expect(tester.widget<AppCard>(card(source)).gradient, isNotNull);
    }
    expect(top(tester, 'googleHealth'), lessThan(top(tester, 'repoCareBand')));
    expect(
      top(tester, 'glucoseInsights'),
      lessThan(top(tester, 'repoCareBand')),
    );
  });

  testWidgets('a single connected source moves to the top; one needing a '
      'reconnect follows it', (tester) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository(const []),
        googleHealth: FakeGoogleHealthRepository(
          statusJson: connectedStatus(status: 'NEEDS_REAUTH'),
        ),
        nightscout: FakeNightscoutRepository(
          statusJson: nightscoutStatus(state: 'CONNECTED'),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('1 connected'), findsOneWidget);
    expect(
      top(tester, 'glucoseInsights'),
      lessThan(top(tester, 'googleHealth')),
    );
    expect(top(tester, 'googleHealth'), lessThan(top(tester, 'repoCareBand')));
    expect(
      inCard(
        'googleHealth',
        find.byKey(const ValueKey('device-status-reconnectRequired')),
      ),
      findsOneWidget,
    );
    expect(
      inCard('googleHealth', find.text('Needs reconnecting')),
      findsOneWidget,
    );
  });

  testWidgets('a band record shows only backend-provided status, sync time '
      'and battery', (tester) async {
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

    expect(
      inCard(
        'repoCareBand',
        find.byKey(const ValueKey('device-status-lowBattery')),
      ),
      findsOneWidget,
    );
    expect(inCard('repoCareBand', find.text('Low battery')), findsOneWidget);
    expect(
      inCard('repoCareBand', find.textContaining('Connected · last synced')),
      findsOneWidget,
    );
    expect(inCard('repoCareBand', findRendered('12%')), findsOneWidget);
    // Screen readers hear the full sentence, not just "12%".
    expect(find.bySemanticsLabel(RegExp('Battery 12%')), findsOneWidget);
    expect(find.text('Coming soon'), findsNothing);
    expect(find.text('1 connected'), findsOneWidget);
    expect(top(tester, 'repoCareBand'), lessThan(top(tester, 'googleHealth')));
  });

  testWidgets('loading shows skeleton cards', (tester) async {
    await _setDevicesSurface(tester);
    final completer = Completer<GetDevicesResponse>();

    await tester.pumpWidget(
      _devicesApp(_CompleterDevicesRepository(completer)),
    );
    await tester.pump();

    expect(find.byType(AppSkeleton), findsNWidgets(3));
    expect(card('googleHealth'), findsNothing);
    expect(find.text('Devices'), findsWidgets);

    completer.complete(const GetDevicesResponse());
    await tester.pumpAndSettle();
    expect(find.byType(AppSkeleton), findsNothing);
    expect(card('googleHealth'), findsOneWidget);
  });

  testWidgets('error keeps sources visible as status unavailable and retries', (
    tester,
  ) async {
    await _setDevicesSurface(tester);
    final repository = _FailOnceDevicesRepository();

    await tester.pumpWidget(_devicesApp(repository));
    await tester.pumpAndSettle();

    final error = find.byKey(const ValueKey('devices-error-card'));
    expect(
      find.descendant(of: error, matching: find.byType(AppErrorState)),
      findsOneWidget,
    );
    expect(find.text('Unable to load device status.'), findsOneWidget);
    // Google Health and Glucose Insights status come from their own endpoints,
    // which still loaded.
    expect(
      inCard(
        'repoCareBand',
        find.byKey(const ValueKey('device-status-unavailable')),
      ),
      findsOneWidget,
    );
    expect(find.text('Status unavailable'), findsOneWidget);
    for (final source in const ['googleHealth', 'glucoseInsights']) {
      expect(inCard(source, find.text('Not connected')), findsOneWidget);
    }

    await tester.tap(find.byKey(const ValueKey('devices-error-retry')));
    await tester.pumpAndSettle();

    expect(repository.callCount, 2);
    expect(error, findsNothing);
    expect(inCard('repoCareBand', find.text('Not connected')), findsOneWidget);
  });

  testWidgets('Arabic error state fits a narrow phone without overflow', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 1400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      _devicesApp(
        _FailOnceDevicesRepository(),
        locale: const Locale('ar'),
        textScale: 1.3,
      ),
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
      await tester.tap(card(entry.key));
      await tester.pumpAndSettle();
      expect(find.byType(entry.value), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      expect(find.byType(DevicesPage), findsOneWidget);
      expect(find.byType(entry.value), findsNothing);
    }
  });

  testWidgets('the legacy Medtronic source is no longer offered', (
    tester,
  ) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(_devicesApp(_FakeDevicesRepository(const [])));
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('device-source-medtronic')), findsNothing);
    expect(find.text('Medtronic'), findsNothing);
    expect(
      find.byKey(const ValueKey('device-source-glucoseInsights')),
      findsOneWidget,
    );
    expect(find.text('Glucose Insights'), findsOneWidget);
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

    expect(
      inCard(
        'glucoseInsights',
        find.byKey(const ValueKey('device-status-synced')),
      ),
      findsOneWidget,
    );
    expect(
      inCard('glucoseInsights', find.textContaining('last synced')),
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
    expect(
      inCard(
        'glucoseInsights',
        find.byKey(const ValueKey('device-status-reconnectRequired')),
      ),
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
      inCard(
        'glucoseInsights',
        find.byKey(const ValueKey('device-status-notConnected')),
      ),
      findsOneWidget,
    );
    expect(find.text('Status unavailable'), findsNothing);
  });

  testWidgets('Arabic: strings, the plural summary and an RTL card layout', (
    tester,
  ) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(
      _devicesApp(
        _FakeDevicesRepository(const []),
        locale: const Locale('ar'),
        googleHealth: FakeGoogleHealthRepository(statusJson: connectedStatus()),
        nightscout: FakeNightscoutRepository(
          statusJson: nightscoutStatus(state: 'CONNECTED'),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('الأجهزة'), findsWidgets);
    expect(
      find.text('اربط مصادر بياناتك الصحية لتظهر قراءاتها في RepoCare'),
      findsOneWidget,
    );
    expect(find.text('مصدران متصلان'), findsOneWidget);
    expect(find.text('سوار RepoCare'), findsOneWidget);
    expect(find.text('قريبًا'), findsNothing);
    expect(inCard('repoCareBand', find.text('غير متصل')), findsOneWidget);
    expect(find.text('متصل'), findsNWidgets(2));
    expect(
      inCard('glucoseInsights', find.textContaining('متصل · آخر مزامنة')),
      findsOneWidget,
    );

    // The identity tile sits at the start edge: right of the name in RTL.
    final tile = tester.getCenter(
      inCard('googleHealth', find.byType(AppIconTile)),
    );
    final name = tester.getCenter(
      inCard('googleHealth', find.text('Google Health')),
    );
    expect(tile.dx, greaterThan(name.dx));
  });

  testWidgets('the English card layout starts on the left', (tester) async {
    await _setDevicesSurface(tester);

    await tester.pumpWidget(_devicesApp(_FakeDevicesRepository(const [])));
    await tester.pumpAndSettle();

    final tile = tester.getCenter(
      inCard('googleHealth', find.byType(AppIconTile)),
    );
    final name = tester.getCenter(
      inCard('googleHealth', find.text('Google Health')),
    );
    expect(tile.dx, lessThan(name.dx));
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
  FakeGoogleHealthRepository? googleHealth,
  FakeNightscoutRepository? nightscout,
}) {
  return ProviderScope(
    overrides: [
      devicesRepositoryProvider.overrideWith((ref) => repository),
      // A signed-in account for the account-scoped sources (RepoCare Band).
      authStateChangesProvider.overrideWith(
        (ref) => Stream<User?>.value(_FakeUser('user-a')),
      ),
      googleHealthRepositoryProvider.overrideWith(
        (ref) => googleHealth ?? FakeGoogleHealthRepository(),
      ),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
      nightscoutRepositoryProvider.overrideWith(
        (ref) => nightscout ?? FakeNightscoutRepository(),
      ),
      nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
    ],
    child: child,
  );
}

Widget _devicesApp(
  DevicesRepository repository, {
  Locale? locale,
  double textScale = 1,
  FakeGoogleHealthRepository? googleHealth,
  FakeNightscoutRepository? nightscout,
}) {
  return _scope(
    repository,
    googleHealth: googleHealth,
    nightscout: nightscout,
    MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(
          context,
        ).copyWith(textScaler: TextScaler.linear(textScale)),
        child: child!,
      ),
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

class _FakeUser extends Fake implements User {
  _FakeUser(this.uid);

  @override
  final String uid;
}
