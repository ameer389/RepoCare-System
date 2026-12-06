import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/google_health_page.dart';
import 'package:mobile/features/devices/presentation/pages/medtronic_page.dart';
import 'package:mobile/features/devices/presentation/pages/repocare_band_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../devices_test_helpers.dart';
import '../google_health_fakes.dart';
import '../medtronic_fakes.dart';

void main() {
  const primary = ValueKey('device-primary-action');
  Finder inHero(String source, Finder matching) => find.descendant(
    of: find.byKey(ValueKey('device-hero-$source')),
    matching: matching,
  );

  testWidgets('Google Health: hero, pills, steps timeline and an enabled '
      'sticky Connect once the backend says not connected', (tester) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(const GoogleHealthPage(), _FakeRepository(const [])),
    );
    await tester.pumpAndSettle();

    // Header: back + the source name as the small title.
    expect(find.byKey(const ValueKey('app-page-header-back')), findsOneWidget);
    expect(
      tester
          .widget<Text>(find.byKey(const ValueKey('device-header-title')))
          .data,
      'Google Health',
    );

    // Hero: identity, status and what connecting does.
    expect(inHero('googleHealth', find.text('Google Health')), findsOneWidget);
    expect(inHero('googleHealth', find.text('Fitbit')), findsOneWidget);
    expect(
      inHero(
        'googleHealth',
        find.byKey(const ValueKey('device-status-notConnected')),
      ),
      findsOneWidget,
    );
    expect(find.text('Not connected'), findsOneWidget);
    expect(
      inHero(
        'googleHealth',
        find.text('Sync supported health data from your Fitbit account.'),
      ),
      findsOneWidget,
    );

    // What it provides: read-only pills, one per data type.
    for (final type in [
      'steps',
      'sleep',
      'heartRate',
      'heartRateVariability',
      'spo2',
    ]) {
      final pill = find.byKey(ValueKey('device-data-$type'));
      expect(pill, findsOneWidget);
      expect(tester.widget<AppChoiceChip>(pill).onSelected, isNull);
    }
    expect(find.byKey(const ValueKey('device-data-glucose')), findsNothing);
    expect(
      find.text(
        'Available data depends on your Fitbit device and Google account.',
      ),
      findsOneWidget,
    );

    // How it works: three numbered steps, top to bottom.
    for (var i = 0; i < 3; i++) {
      final step = find.byKey(ValueKey('device-step-$i'));
      expect(
        find.descendant(of: step, matching: find.text('${i + 1}')),
        findsOneWidget,
      );
      if (i > 0) {
        expect(
          tester.getTopLeft(step).dy,
          greaterThan(
            tester.getTopLeft(find.byKey(ValueKey('device-step-${i - 1}'))).dy,
          ),
        );
      }
    }
    expect(find.text('Sign in with your Google account.'), findsOneWidget);

    // One primary action, enabled, outside the scrolling list.
    expect(find.text('Connect Google Health'), findsOneWidget);
    expect(buttonEnabled(tester, 'device-primary-action'), isTrue);
    expect(
      find.descendant(
        of: find.byKey(const ValueKey('device-details-googleHealth')),
        matching: find.byKey(primary),
      ),
      findsNothing,
    );
    expect(
      find.text(
        'Connecting this source will be available in an upcoming update.',
      ),
      findsNothing,
    );
    expect(find.byKey(const ValueKey('device-safety-notice')), findsNothing);
    expect(
      find.byKey(const ValueKey('bottom-nav-devices-true')),
      findsOneWidget,
    );
  });

  testWidgets('the primary action stays above the floating navigation', (
    tester,
  ) async {
    await _setSurface(tester, height: 700);

    await tester.pumpWidget(
      _app(const MedtronicPage(), _FakeRepository(const [])),
    );
    await tester.pumpAndSettle();

    final nav = find.byType(DashboardBottomNavigation);
    expect(
      tester.getBottomLeft(find.byKey(primary)).dy,
      lessThanOrEqualTo(tester.getTopLeft(nav).dy),
    );

    // Scrolling the content does not move it.
    final before = tester.getTopLeft(find.byKey(primary));
    await tester.drag(
      find.byKey(const ValueKey('device-details-medtronic')),
      const Offset(0, -400),
    );
    await tester.pumpAndSettle();
    expect(tester.getTopLeft(find.byKey(primary)), before);
  });

  testWidgets('Medtronic shows the insulin safety notice as an amber note', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(const MedtronicPage(), _FakeRepository(const [])),
    );
    await tester.pumpAndSettle();

    expect(find.text('Medtronic'), findsWidgets);
    expect(find.text('Not connected'), findsOneWidget);
    expect(find.byKey(const ValueKey('device-data-glucose')), findsOneWidget);
    expect(noteTone(tester, 'device-safety-notice'), AppInfoNoteTone.warning);
    expect(
      find.text(
        'Glucose readings are informational and must not be used for '
        'insulin dosing decisions.',
      ),
      findsOneWidget,
    );
    expect(find.text('Link Medtronic account'), findsOneWidget);
    // Linking is implemented: the action is enabled for a not-connected account.
    expect(buttonEnabled(tester, 'device-primary-action'), isTrue);
  });

  testWidgets('RepoCare Band reads "Coming soon" on purpose: hero pill, '
      'disabled Pair with a "Coming soon" pill and the explanation', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(const RepoCareBandPage(), _FakeRepository(const [])),
    );
    await tester.pumpAndSettle();

    expect(
      inHero(
        'repoCareBand',
        find.byKey(const ValueKey('device-status-comingSoon')),
      ),
      findsOneWidget,
    );
    for (final type in ['heartRate', 'spo2', 'wristTemperature']) {
      expect(find.byKey(ValueKey('device-data-$type')), findsOneWidget);
    }
    expect(find.byKey(const ValueKey('device-data-steps')), findsNothing);
    expect(find.byKey(const ValueKey('device-step-2')), findsOneWidget);

    expect(find.text('Pair RepoCare Band'), findsOneWidget);
    expect(buttonEnabled(tester, 'device-primary-action'), isFalse);
    final hint = find.byKey(const ValueKey('device-action-hint'));
    expect(
      find.descendant(of: hint, matching: find.text('Coming soon')),
      findsOneWidget,
    );
    expect(
      find.descendant(
        of: hint,
        matching: find.text(
          'Connecting this source will be available in an upcoming update.',
        ),
      ),
      findsOneWidget,
    );
    // No fake pairing UI and no last sync without a band record.
    expect(find.byKey(const ValueKey('device-hero-last-sync')), findsNothing);
    expect(find.byType(Switch), findsNothing);
  });

  testWidgets('RepoCare Band with a backend record shows its status, last '
      'sync and battery; pairing stays disabled', (tester) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const RepoCareBandPage(),
        _FakeRepository([
          _device(
            deviceType: 'REPOCARE_BAND',
            status: 'SYNCED',
            batteryLevel: 76,
            lastSyncAt: '2026-07-04T12:00:00Z',
          ),
        ]),
      ),
    );
    await tester.pumpAndSettle();

    expect(
      inHero(
        'repoCareBand',
        find.byKey(const ValueKey('device-status-synced')),
      ),
      findsOneWidget,
    );
    expect(find.text('Synced'), findsOneWidget);
    expect(find.byKey(const ValueKey('device-hero-last-sync')), findsOneWidget);
    expect(find.textContaining('Last synced'), findsOneWidget);
    expect(inHero('repoCareBand', findRendered('76%')), findsOneWidget);
    expect(buttonEnabled(tester, 'device-primary-action'), isFalse);
  });

  testWidgets('Google Health is never shown as connected from other records', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(),
        _FakeRepository([
          _device(deviceType: 'REPOCARE_BAND', status: 'CONNECTED'),
          _device(deviceType: 'GLUCOSE_API_SOURCE', status: 'SYNCED'),
        ]),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Not connected'), findsOneWidget);
    expect(find.text('Connected'), findsNothing);
    expect(find.text('Synced'), findsNothing);
  });

  testWidgets('a returned authorization result is shown under the action as '
      'an amber note', (tester) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(
          authorizationResult: GoogleHealthAuthorizationResult.denied,
        ),
        _FakeRepository(const []),
      ),
    );
    await tester.pumpAndSettle();

    final message = find.byKey(const ValueKey('device-action-message'));
    expect(message, findsOneWidget);
    expect(noteTone(tester, 'device-action-message'), AppInfoNoteTone.warning);
    expect(
      tester.getTopLeft(message).dy,
      greaterThan(tester.getBottomLeft(find.byKey(primary)).dy),
    );
  });

  testWidgets('shows a busy "checking" status while device status loads', (
    tester,
  ) async {
    await _setSurface(tester);
    final completer = Completer<GetDevicesResponse>();

    await tester.pumpWidget(
      _app(const RepoCareBandPage(), _CompleterRepository(completer)),
    );
    await tester.pump();

    expect(find.text('Checking status…'), findsOneWidget);
    expect(find.byKey(AppStatusChip.busyIndicatorKey), findsOneWidget);
    expect(
      find.byKey(const ValueKey('device-status-comingSoon')),
      findsOneWidget,
    );

    completer.complete(const GetDevicesResponse());
    await tester.pumpAndSettle();
    expect(find.text('Checking status…'), findsNothing);
    expect(
      inHero(
        'repoCareBand',
        find.byKey(const ValueKey('device-status-comingSoon')),
      ),
      findsOneWidget,
    );
  });

  testWidgets('error shows status unavailable and retry reloads', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FailOnceRepository();

    await tester.pumpWidget(_app(const RepoCareBandPage(), repository));
    await tester.pumpAndSettle();

    expect(find.text('Unable to load device status.'), findsOneWidget);
    expect(find.text('Status unavailable'), findsOneWidget);

    await tester.tap(find.byKey(const ValueKey('devices-error-retry')));
    await tester.pumpAndSettle();

    expect(repository.callCount, 2);
    expect(find.text('Unable to load device status.'), findsNothing);
    expect(find.text('Status unavailable'), findsNothing);
  });

  testWidgets('Arabic on all three pages, with the steps timeline in RTL', (
    tester,
  ) async {
    await _setSurface(tester);
    const expectations = <(Widget, String)>[
      (GoogleHealthPage(), 'ربط Google Health'),
      (RepoCareBandPage(), 'إقران سوار RepoCare'),
      (MedtronicPage(), 'ربط حساب Medtronic'),
    ];

    for (final (page, actionLabel) in expectations) {
      await tester.pumpWidget(
        _app(page, _FakeRepository(const []), locale: const Locale('ar')),
      );
      await tester.pumpAndSettle();

      expect(find.text('ما يوفره'), findsOneWidget);
      expect(find.text('كيف يعمل'), findsOneWidget);
      expect(find.text(actionLabel), findsOneWidget);

      // The numbered circle is at the start edge: right of the step text.
      final step = find.byKey(const ValueKey('device-step-0'));
      final number = tester.getCenter(
        find.descendant(of: step, matching: find.text('1')),
      );
      final text = tester.getCenter(
        find.descendant(of: step, matching: find.byType(Text)).last,
      );
      expect(number.dx, greaterThan(text.dx));
      // The band: "Coming soon" on the hero and next to the disabled action.
      expect(
        find.text('قريبًا'),
        findsNWidgets(page is RepoCareBandPage ? 2 : 0),
      );
    }
  });

  testWidgets('pages fit a narrow phone with large text in both languages', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 2400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    for (final locale in const [Locale('en'), Locale('ar')]) {
      for (final page in const [
        GoogleHealthPage(),
        RepoCareBandPage(),
        MedtronicPage(),
      ]) {
        await tester.pumpWidget(
          _app(
            page,
            _FakeRepository([
              _device(
                deviceType: 'REPOCARE_BAND',
                status: 'LOW_BATTERY',
                batteryLevel: 100,
                lastSyncAt: '2026-12-28T23:59:00Z',
              ),
            ]),
            locale: locale,
            textScale: 1.3,
          ),
        );
        await tester.pumpAndSettle();

        expect(tester.takeException(), isNull, reason: '$page $locale');
      }
    }
  });
}

Future<void> _setSurface(WidgetTester tester, {double height = 1800}) async {
  tester.view.physicalSize = Size(430, height);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _app(
  Widget page,
  DevicesRepository repository, {
  Locale? locale,
  double textScale = 1,
}) {
  return ProviderScope(
    overrides: [
      devicesRepositoryProvider.overrideWith((ref) => repository),
      googleHealthRepositoryProvider.overrideWith(
        (ref) => FakeGoogleHealthRepository(),
      ),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
      ...medtronicOverrides(FakeMedtronicRepository()),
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
      home: page,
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
    deviceId: 'dev_$deviceType',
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

class _FakeRepository implements DevicesRepository {
  const _FakeRepository(this.devices);

  final List<DeviceModel> devices;

  @override
  Future<GetDevicesResponse> getDevices() async {
    return GetDevicesResponse(devices: devices);
  }
}

class _CompleterRepository implements DevicesRepository {
  const _CompleterRepository(this.completer);

  final Completer<GetDevicesResponse> completer;

  @override
  Future<GetDevicesResponse> getDevices() => completer.future;
}

class _FailOnceRepository implements DevicesRepository {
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
