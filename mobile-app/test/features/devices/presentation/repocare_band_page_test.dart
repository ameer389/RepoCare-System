import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_metric_tile.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_packet_encoder.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_transport.dart';
import 'package:mobile/features/devices/data/repocare_band/stress_baseline_store.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/domain/repocare_band_stress.dart';
import 'package:mobile/features/devices/presentation/pages/repocare_band_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../repocare_band_fakes.dart';

void main() {
  testWidgets(
    'disconnected: Connect Band is enabled; V1 data types without steps',
    (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_app(FakeBandTransport()));
      await _settle(tester);

      expect(find.text('RepoCare Band'), findsWidgets);
      expect(find.text('Connect Band'), findsOneWidget);
      expect(_primaryAction(tester).onPressed, isNotNull);
      for (final type in ['heartRate', 'spo2', 'wristTemperature', 'stress']) {
        expect(find.byKey(ValueKey('device-data-$type')), findsOneWidget);
      }
      expect(find.byKey(const ValueKey('device-data-steps')), findsNothing);
      expect(find.byKey(const ValueKey('band-live-view')), findsNothing);
    },
  );

  testWidgets('connecting: the action shows progress, never "Connected"', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport()..scanGate = Completer<void>();
    await tester.pumpWidget(_app(transport));
    await _settle(tester);

    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await tester.pump();

    expect(find.text('Searching for RepoCare Band…'), findsOneWidget);
    expect(_primaryAction(tester).onPressed, isNull);
    expect(find.text('Connected'), findsNothing);

    transport.scanGate!.complete();
    await _settle(tester);
    expect(find.byKey(const ValueKey('band-live-view')), findsOneWidget);
  });

  testWidgets('connected: status, real battery and live metrics', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);

    expect(_textIn('band-status', 'Connected'), findsOneWidget);
    expect(_textIn('band-battery', 'Battery 84%'), findsOneWidget);
    expect(find.text('Sleep Band'), findsOneWidget);

    transport.session.emitMeasurement(
      validPacket(sequence: 1, hr: 79, spo2: 99, temp: 29),
    );
    await _settle(tester);

    expect(_metric('band-metric-heartRate', '79', 'BPM'), findsOneWidget);
    expect(_textIn('band-metric-heartRate', 'High confidence'), findsOneWidget);
    expect(_metric('band-metric-spo2', '99', '%'), findsOneWidget);
    expect(
      _textIn('band-metric-spo2', 'Uncalibrated prototype estimate'),
      findsOneWidget,
    );
    expect(_metric('band-metric-temperature', '29.0', '°C'), findsOneWidget);
    expect(_textIn('band-metric-temperature', 'Stabilizing'), findsOneWidget);
    expect(
      _textIn(
        'band-metric-temperature',
        'Skin surface temperature, not core body temperature.',
      ),
      findsOneWidget,
    );
    expect(find.text('Wrist Skin Temperature'), findsOneWidget);
    expect(find.text('SpO₂ Estimate'), findsOneWidget);
    expect(find.text('Good signal'), findsOneWidget);
    expect(find.text('Still'), findsOneWidget);
    expect(find.text('Updated now'), findsOneWidget);
    expect(find.text('Steps'), findsNothing);
    expect(find.text('2 readings saved to RepoCare'), findsOneWidget);
  });

  testWidgets('unavailable metrics are shown as unavailable, never as 0', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);

    transport.session.emitMeasurement(
      RepoCareBandPacketEncoder.measurement(
        ppgState: PpgState.noContact,
        sequence: 1,
      ),
    );
    await _settle(tester);

    for (final key in ['heartRate', 'spo2', 'temperature', 'stress']) {
      expect(_metric('band-metric-$key', '—'), findsOneWidget, reason: key);
      expect(_metric('band-metric-$key', '0'), findsNothing, reason: key);
    }
    expect(
      _textIn(
        'band-metric-heartRate',
        'Rest a fingertip lightly on the sensor',
      ),
      findsOneWidget,
    );
    expect(find.text('No signal'), findsOneWidget);
  });

  testWidgets('sleep and wake: sleeping clears values, waking until packets', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);
    transport.session.emitMeasurement(validPacket(sequence: 1));
    await _settle(tester);

    await tester.tap(find.byKey(const ValueKey('band-power-action')));
    await _settle(tester);

    expect(transport.session.writes.last, [0x01]);
    expect(_textIn('band-status', 'Sleeping'), findsOneWidget);
    expect(find.text('Wake Band'), findsOneWidget);
    expect(
      find.text(
        'The band is in standby. Measurements are paused and Bluetooth stays connected.',
      ),
      findsOneWidget,
    );
    expect(_metric('band-metric-heartRate', '79', 'BPM'), findsNothing);
    expect(_metric('band-metric-heartRate', '—'), findsOneWidget);
    expect(_textIn('band-battery', 'Battery 84%'), findsOneWidget);
    expect(find.text('Power Off'), findsNothing);

    await tester.tap(find.byKey(const ValueKey('band-power-action')));
    await _settle(tester);

    expect(transport.session.writes.last, [0x02]);
    expect(_textIn('band-status', 'Waking…'), findsOneWidget);
    expect(_textIn('band-power-action', 'Waking…'), findsOneWidget);

    transport.session.emitMeasurement(validPacket(sequence: 2, hr: 81));
    await _settle(tester);
    expect(_textIn('band-status', 'Connected'), findsOneWidget);
    expect(_metric('band-metric-heartRate', '81', 'BPM'), findsOneWidget);
  });

  testWidgets('battery unavailable and charging states', (tester) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);

    transport.session.emit(
      BandChannel.deviceStatus,
      transport.session.status(batteryAvailable: false),
    );
    await _settle(tester);
    expect(_textIn('band-battery', 'Battery unavailable'), findsOneWidget);
    expect(find.text('Battery 0%'), findsNothing);

    transport.session.emit(
      BandChannel.deviceStatus,
      transport.session.status(batteryPercent: 97, charging: true),
    );
    await _settle(tester);
    expect(_textIn('band-battery', 'Battery 97% · Charging'), findsOneWidget);
  });

  testWidgets('technical details stay collapsed until expanded', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);
    transport.session.emitMeasurement(validPacket(sequence: 7, rmssd: 41.3));
    await _settle(tester);

    expect(find.text('Technical details'), findsOneWidget);
    expect(find.text('PRV (RMSSD)'), findsNothing);
    expect(find.text('41.3 ms'), findsNothing);

    await tester.ensureVisible(find.text('Technical details'));
    await tester.tap(find.text('Technical details'));
    await _settle(tester);

    expect(find.text('PRV (RMSSD)'), findsOneWidget);
    expect(find.text('41.3 ms'), findsOneWidget);
    expect(find.text('VALID / OK'), findsOneWidget);
    expect(find.text('4.04 V'), findsOneWidget);
    expect(find.text('c002 v2'), findsOneWidget);
  });

  testWidgets('stress estimate is relative to the personal baseline', (
    tester,
  ) async {
    await _setSurface(tester);
    final store = MemoryStressBaselineStore();
    await store.save(
      'uid-a',
      StressBaseline(
        rmssd: 45,
        hr: 64,
        hrSamples: 100,
        durationSec: 120,
        at: DateTime.utc(2026, 11, 26),
      ),
    );
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport, baselineStore: store));
    await _connect(tester);

    for (var s = 0; s <= 65; s++) {
      transport.session.emitMeasurement(
        validPacket(
          sequence: s + 1,
          hr: 64,
          sessionSec: s,
          rmssd: s >= 60 ? 45 : null,
        ),
      );
    }
    await _settle(tester);

    expect(_metric('band-metric-stress', 'Low'), findsOneWidget);
    expect(
      _textIn('band-metric-stress', bidiLtrRun('33 / 100')),
      findsOneWidget,
    );
    expect(
      _textIn('band-metric-stress', 'Compared with your personal baseline'),
      findsOneWidget,
    );
  });

  testWidgets('Arabic keeps the stress score as one left-to-right run', (
    tester,
  ) async {
    await _setSurface(tester);
    final store = MemoryStressBaselineStore();
    await store.save(
      'uid-a',
      StressBaseline(
        rmssd: 45,
        hr: 64,
        hrSamples: 100,
        durationSec: 120,
        at: DateTime.utc(2026, 11, 26),
      ),
    );
    final transport = FakeBandTransport();
    await tester.pumpWidget(
      _app(transport, baselineStore: store, locale: const Locale('ar')),
    );
    await _connect(tester);
    for (var s = 0; s <= 65; s++) {
      transport.session.emitMeasurement(
        validPacket(
          sequence: s + 1,
          hr: 64,
          sessionSec: s,
          rmssd: s >= 60 ? 45 : null,
        ),
      );
    }
    await _settle(tester);

    // Isolated "33 / 100": never reordered to "100 / 33" inside RTL text.
    expect(
      _textIn('band-metric-stress', bidiLtrRun('33 / 100')),
      findsOneWidget,
    );
  });

  testWidgets('connection problems are explained on the disconnected page', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport()
      ..scanError = const BandTransportException(
        BandTransportErrorKind.permissionDenied,
      );
    await tester.pumpWidget(_app(transport));
    await _settle(tester);

    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await _settle(tester);

    expect(
      find.textContaining('Bluetooth permission was denied'),
      findsOneWidget,
    );
    expect(_primaryAction(tester).onPressed, isNotNull, reason: 'can retry');
  });

  testWidgets('lost connection shows reconnecting and can be cancelled', (
    tester,
  ) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);

    transport.session.dropLink();
    await _settle(tester);
    expect(find.text('Connection to the band was lost.'), findsOneWidget);
    expect(_textIn('band-status', 'Reconnecting… (1 of 3)'), findsOneWidget);

    await tester.tap(find.byKey(const ValueKey('band-disconnect')));
    await _settle(tester);
    expect(find.text('Connect Band'), findsOneWidget);
    expect(find.byKey(const ValueKey('band-live-view')), findsNothing);
  });

  testWidgets('demo mode is clearly labelled', (tester) async {
    await _setSurface(tester);
    await tester.pumpWidget(_app(FakeBandTransport(demo: true)));
    await _settle(tester);
    expect(
      find.text('Demo band (emulator). Values are simulated and never saved.'),
      findsOneWidget,
    );
    await tester.tap(find.byKey(const ValueKey('device-primary-action')));
    await _settle(tester);
    expect(find.byKey(const ValueKey('band-demo-banner')), findsOneWidget);
    // Header plus every metric card carries the "Simulated" tag.
    expect(find.byKey(const ValueKey('band-simulated-tag')), findsNWidgets(5));
  });

  testWidgets('real band readings carry no simulated tag', (tester) async {
    await _setSurface(tester);
    final transport = FakeBandTransport();
    await tester.pumpWidget(_app(transport));
    await _connect(tester);
    transport.session.emitMeasurement(validPacket(sequence: 1));
    await _settle(tester);
    expect(find.byKey(const ValueKey('band-simulated-tag')), findsNothing);
  });

  testWidgets(
    'live view fits a narrow phone with large text in both languages',
    (tester) async {
      tester.view.physicalSize = const Size(320, 3200);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

      for (final locale in const [Locale('en'), Locale('ar')]) {
        final transport = FakeBandTransport();
        await tester.pumpWidget(
          _app(transport, locale: locale, textScale: 1.3),
        );
        await _connect(tester);
        transport.session.emitMeasurement(validPacket(sequence: 1));
        await _settle(tester);
        expect(tester.takeException(), isNull);
        if (locale.languageCode == 'ar') {
          expect(find.text('إسكان السوار'), findsOneWidget);
          expect(find.text('حرارة جلد المعصم'), findsOneWidget);
        }
        await tester.pumpWidget(const SizedBox());
      }
    },
  );
}

FilledButton _primaryAction(WidgetTester tester) => tester.widget<FilledButton>(
  find.descendant(
    of: find.byKey(const ValueKey('device-primary-action')),
    matching: find.byType(FilledButton),
  ),
);

Finder _textIn(String key, String text) =>
    find.descendant(of: find.byKey(ValueKey(key)), matching: find.text(text));

// The value (and unit) a metric tile shows; "—" is unavailable, never 0.
Finder _metric(String key, String value, [String? unit]) => find.descendant(
  of: find.byKey(ValueKey(key)),
  matching: find.byWidgetPredicate(
    (w) => w is AppMetricTile && w.value == value && w.unit == unit,
  ),
);

Future<void> _settle(WidgetTester tester) async {
  for (var i = 0; i < 6; i++) {
    await tester.pump(const Duration(milliseconds: 10));
  }
}

Future<void> _connect(WidgetTester tester) async {
  await _settle(tester);
  await tester.tap(find.byKey(const ValueKey('device-primary-action')));
  await _settle(tester);
  expect(find.byKey(const ValueKey('band-live-view')), findsOneWidget);
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _app(
  FakeBandTransport transport, {
  StressBaselineStore? baselineStore,
  Locale? locale,
  double textScale = 1,
}) {
  return ProviderScope(
    overrides: [
      ...bandOverrides(transport: transport, baselineStore: baselineStore),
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
      home: const RepoCareBandPage(),
    ),
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
