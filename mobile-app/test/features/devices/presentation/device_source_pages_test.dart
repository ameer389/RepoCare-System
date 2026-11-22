import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/google_health_page.dart';
import 'package:mobile/features/devices/presentation/pages/medtronic_page.dart';
import 'package:mobile/features/devices/presentation/pages/repocare_band_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../google_health_fakes.dart';
import '../medtronic_fakes.dart';

void main() {
  testWidgets('Google Health page lists data types, notes availability, '
      'and enables Connect once the backend says not connected', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(const GoogleHealthPage(), _FakeRepository(const [])),
    );
    await tester.pumpAndSettle();

    expect(find.text('Google Health'), findsWidgets);
    expect(find.text('Not connected'), findsOneWidget);
    for (final type in [
      'steps',
      'sleep',
      'heartRate',
      'heartRateVariability',
      'spo2',
    ]) {
      expect(find.byKey(ValueKey('device-data-$type')), findsOneWidget);
    }
    expect(find.byKey(const ValueKey('device-data-glucose')), findsNothing);
    expect(
      find.text(
        'Available data depends on your Fitbit device and Google account.',
      ),
      findsOneWidget,
    );
    expect(find.text('Sign in with your Google account.'), findsOneWidget);
    expect(find.text('Connect Google Health'), findsOneWidget);
    final connect = tester.widget<FilledButton>(
      find.descendant(
        of: find.byKey(const ValueKey('device-primary-action')),
        matching: find.byType(FilledButton),
      ),
    );
    expect(connect.onPressed, isNotNull);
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

  testWidgets('RepoCare Band page shows backend status, sync, and battery', (
    tester,
  ) async {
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

    expect(find.text('RepoCare Band'), findsWidgets);
    expect(find.text('Synced'), findsOneWidget);
    expect(find.text('Battery 76%'), findsOneWidget);
    expect(find.textContaining('Last synced'), findsOneWidget);
    for (final type in ['heartRate', 'spo2', 'wristTemperature']) {
      expect(find.byKey(ValueKey('device-data-$type')), findsOneWidget);
    }
    expect(find.byKey(const ValueKey('device-data-steps')), findsNothing);
    expect(find.text('Pair RepoCare Band'), findsOneWidget);
    _expectPrimaryActionDisabled(tester);
  });

  testWidgets('Medtronic page shows the glucose safety notice', (tester) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(const MedtronicPage(), _FakeRepository(const [])),
    );
    await tester.pumpAndSettle();

    expect(find.text('Medtronic'), findsWidgets);
    expect(find.text('Not connected'), findsOneWidget);
    expect(find.byKey(const ValueKey('device-data-glucose')), findsOneWidget);
    expect(find.byKey(const ValueKey('device-safety-notice')), findsOneWidget);
    expect(
      find.text(
        'Glucose readings are informational and must not be used for '
        'insulin dosing decisions.',
      ),
      findsOneWidget,
    );
    expect(find.text('Link Medtronic account'), findsOneWidget);
    // Linking is implemented: the action is enabled for a not-connected account.
    final button = tester.widget<FilledButton>(
      find.descendant(
        of: find.byKey(const ValueKey('device-primary-action')),
        matching: find.byType(FilledButton),
      ),
    );
    expect(button.onPressed, isNotNull);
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

  testWidgets('shows checking status while device status loads', (
    tester,
  ) async {
    await _setSurface(tester);
    final completer = Completer<GetDevicesResponse>();

    await tester.pumpWidget(
      _app(const RepoCareBandPage(), _CompleterRepository(completer)),
    );
    await tester.pump();

    expect(find.text('Checking status…'), findsOneWidget);
    expect(find.text('Not connected'), findsNothing);

    completer.complete(const GetDevicesResponse());
    await tester.pumpAndSettle();
    expect(find.text('Not connected'), findsOneWidget);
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

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(repository.callCount, 2);
    expect(find.text('Unable to load device status.'), findsNothing);
    expect(find.text('Not connected'), findsOneWidget);
  });

  testWidgets('renders Arabic strings on all three pages', (tester) async {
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
      expect(find.text('غير متصل'), findsOneWidget);
      expect(find.text(actionLabel), findsOneWidget);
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

        expect(tester.takeException(), isNull);
      }
    }
  });
}

void _expectPrimaryActionDisabled(WidgetTester tester) {
  final button = tester.widget<FilledButton>(
    find.descendant(
      of: find.byKey(const ValueKey('device-primary-action')),
      matching: find.byType(FilledButton),
    ),
  );
  expect(button.onPressed, isNull);
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1800);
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
