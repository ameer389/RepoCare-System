import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/google_health_exception.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/devices_page.dart';
import 'package:mobile/features/devices/presentation/pages/google_health_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../google_health_fakes.dart';
import '../nightscout_fakes.dart';

final _now = DateTime(2026, 11, 12, 14);

void main() {
  testWidgets('temporary status failure shows localized message', (
    tester,
  ) async {
    await _setSurface(tester);
    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(),
        FakeGoogleHealthRepository(
          statusError: const GoogleHealthException(
            GoogleHealthErrorKind.providerUnavailable,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(
      find.text(
        'Google Health is temporarily unavailable. Please try again later.',
      ),
      findsOneWidget,
    );
  });
  testWidgets('connected account shows sync status, latest values, provenance, '
      'and non-data states', (tester) async {
    await _setSurface(tester);
    final repository = _richRepository();

    await tester.pumpWidget(_app(const GoogleHealthPage(), repository));
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('google-health-connected')), findsOne);
    expect(find.text('Connected'), findsOneWidget);
    expect(find.textContaining('Connected since'), findsOneWidget);
    for (final scope in ['Activity & fitness', 'Health metrics', 'Sleep']) {
      expect(find.text(scope), findsWidgets);
    }

    // PARTIAL is explained, not hidden.
    expect(
      find.byKey(const ValueKey('google-health-last-result-partial')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('google-health-partial-hint')),
      findsOneWidget,
    );

    // Latest real values with units and when they were measured.
    expect(find.text('9,100 steps'), findsOneWidget);
    expect(find.text('66 bpm'), findsOneWidget);
    expect(find.text('8 h 0 min'), findsOneWidget);
    expect(find.text('81.2 kg'), findsOneWidget);

    // Wearable data and manual entries are labeled differently.
    expect(
      find.byKey(const ValueKey('google-health-origin-steps-wearable')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('google-health-origin-weight-manual')),
      findsOneWidget,
    );
    expect(find.text('Manual entry'), findsOneWidget);
    // Short sessions read "20 min", and non-wearable origins never get the
    // wearable (watch) icon.
    expect(find.text('20 min'), findsOneWidget);
    final derived = find.byKey(
      const ValueKey('google-health-origin-exercise_sessions-derived'),
    );
    expect(
      find.descendant(of: derived, matching: find.text('Google Health')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: derived, matching: find.byIcon(Icons.watch_outlined)),
      findsNothing,
    );

    // HAS_DATA whose value failed to load is not shown as zero.
    expect(
      find.descendant(
        of: find.byKey(const ValueKey('google-health-metric-hrv')),
        matching: find.text("Couldn't load the latest value"),
      ),
      findsOneWidget,
    );

    // NO_DATA and UNKNOWN are listed with their own labels, never as values.
    expect(
      find.byKey(
        const ValueKey('google-health-availability-body_fat-noData'),
      ),
      findsOneWidget,
    );
    expect(
      find.byKey(
        const ValueKey('google-health-availability-vo2_max-unknown'),
      ),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('google-health-metric-body_fat')), findsNothing);

    // Values are requested only for metrics with data.
    expect(
      repository.calls,
      containsAll([
        'daily:steps',
        'daily:weight',
        'daily:hrv',
        'samples:heart-rate',
        'sessions:SLEEP',
      ]),
    );
    expect(repository.calls, isNot(contains('daily:body_fat')));
    expect(repository.calls, isNot(contains('daily:vo2_max')));
    expect(repository.calls, contains('sessions:EXERCISE'));
    expect(repository.calls, isNot(contains('daily:floors')));
    expect(repository.calls, isNot(contains('sync')));
  });

  testWidgets('HAS_DATA without a recent stored value says so, not "no data"', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(),
        FakeGoogleHealthRepository(
          statusJson: connectedStatus(metrics: {'heart_rate_samples': 'HAS_DATA'}),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(
      find.descendant(
        of: find.byKey(const ValueKey('google-health-metric-heart_rate_samples')),
        matching: find.text('No recent value. Sync to update.'),
      ),
      findsOneWidget,
    );
    expect(find.text('No data yet'), findsNothing);
  });

  testWidgets('manual sync shows loading, then the result and fresh status', (
    tester,
  ) async {
    await _setSurface(tester);
    final gate = Completer<void>();
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(metrics: {'steps': 'UNKNOWN'}),
      syncCompleter: gate,
      statusAfterSync: connectedStatus(
        lastSyncAt: '2026-11-12T10:30:00Z',
        metrics: {'steps': 'HAS_DATA'},
      ),
      daily: {
        'steps': [_daily('steps', 2026, 11, 12, 4200)],
      },
    );

    await tester.pumpWidget(_app(const GoogleHealthPage(), repository));
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('google-health-no-data')), findsOneWidget);

    await tester.tap(find.byKey(const ValueKey('google-health-sync-now')));
    await tester.pump();

    expect(_syncButton(tester).onPressed, isNull);
    expect(
      find.descendant(
        of: find.byKey(const ValueKey('google-health-sync-now')),
        matching: find.byType(CircularProgressIndicator),
      ),
      findsOneWidget,
    );

    gate.complete();
    await tester.pumpAndSettle();

    expect(find.text('Sync complete.'), findsOneWidget);
    expect(find.text('4,200 steps'), findsOneWidget);
    expect(_syncButton(tester).onPressed, isNotNull);
    expect(repository.calls.where((call) => call == 'sync'), hasLength(1));
  });

  testWidgets('partial sync result asks to sync again', (tester) async {
    await _setSurface(tester);
    final repository = FakeGoogleHealthRepository(
      statusJson: connectedStatus(),
      syncResult: const GoogleHealthSyncResult(
        result: GoogleHealthSyncResultKind.partial,
        pendingMetrics: ['heart_rate_samples'],
      ),
    );

    await tester.pumpWidget(_app(const GoogleHealthPage(), repository));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('google-health-sync-now')));
    await tester.pumpAndSettle();

    expect(
      find.text(
        'Part of your data was synced. Sync again in a minute to continue.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('throttled and failed syncs explain what to do', (tester) async {
    await _setSurface(tester);
    final cases = <(GoogleHealthException, String)>[
      (
        const GoogleHealthException(
          GoogleHealthErrorKind.throttled,
          retryAfter: Duration(seconds: 42),
        ),
        'Please wait 42 seconds before syncing again.',
      ),
      (
        const GoogleHealthException(GoogleHealthErrorKind.syncInProgress),
        'A sync is already running. Try again shortly.',
      ),
      (
        const GoogleHealthException(GoogleHealthErrorKind.providerUnavailable),
        'Google Health is temporarily unavailable. Please try again later.',
      ),
      (
        const GoogleHealthException(GoogleHealthErrorKind.network),
        "Couldn't reach RepoCare. Check your connection and try again.",
      ),
    ];

    for (final (error, message) in cases) {
      await tester.pumpWidget(
        _app(
          const GoogleHealthPage(),
          FakeGoogleHealthRepository(
            statusJson: connectedStatus(),
            syncError: error,
          ),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('google-health-sync-now')));
      await tester.pumpAndSettle();

      expect(find.text(message), findsOneWidget, reason: error.kind.name);
      await tester.pumpWidget(const SizedBox());
    }
  });

  testWidgets('expired access shows reconnect notice and disables sync', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(),
        FakeGoogleHealthRepository(
          statusJson: connectedStatus(status: 'NEEDS_REAUTH'),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('google-health-reconnect')), findsOne);
    expect(find.text('Reconnect required'), findsOneWidget);
    expect(_syncButton(tester).onPressed, isNull);
  });

  testWidgets('backend without Google Health shows not connected, no error', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(),
        FakeGoogleHealthRepository(
          statusError: const GoogleHealthException(
            GoogleHealthErrorKind.notAvailable,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Not connected'), findsOneWidget);
    expect(find.text('Unable to load device status.'), findsNothing);
    expect(find.byKey(const ValueKey('google-health-connected')), findsNothing);
  });

  testWidgets('status failure shows unavailable with retry', (tester) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const GoogleHealthPage(),
        FakeGoogleHealthRepository(
          statusError: const GoogleHealthException(
            GoogleHealthErrorKind.network,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Status unavailable'), findsOneWidget);
    expect(find.text('Unable to load device status.'), findsOneWidget);
  });

  testWidgets('Devices hub shows the Google Health connection and last sync', (
    tester,
  ) async {
    await _setSurface(tester);

    await tester.pumpWidget(
      _app(
        const DevicesPage(),
        FakeGoogleHealthRepository(statusJson: connectedStatus()),
      ),
    );
    await tester.pumpAndSettle();

    final card = find.byKey(const ValueKey('device-source-googleHealth'));
    expect(
      find.descendant(of: card, matching: find.text('Connected')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: card, matching: find.textContaining('Last synced')),
      findsOneWidget,
    );
  });

  testWidgets('connected view fits Arabic and large text without overflow', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 2600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    for (final locale in const [Locale('en'), Locale('ar')]) {
      await tester.pumpWidget(
        _app(
          const GoogleHealthPage(),
          _richRepository(),
          locale: locale,
          textScale: 1.3,
        ),
      );
      await tester.pumpAndSettle();

      expect(tester.takeException(), isNull);
      await tester.pumpWidget(const SizedBox());
    }
  });
}

FakeGoogleHealthRepository _richRepository() {
  return FakeGoogleHealthRepository(
    statusJson: connectedStatus(
      lastSyncResult: 'PARTIAL',
      metrics: {
        'steps': 'HAS_DATA',
        'steps_samples': 'HAS_DATA',
        'heart_rate_samples': 'HAS_DATA',
        'sleep_sessions': 'HAS_DATA',
        'exercise_sessions': 'HAS_DATA',
        'weight': 'HAS_DATA',
        'hrv': 'HAS_DATA',
        'body_fat': 'NO_DATA',
        'vo2_max': 'UNKNOWN',
        'glucose_samples': 'NO_DATA',
      },
    ),
    failingDaily: {'hrv'},
    daily: {
      'steps': [
        _daily('steps', 2026, 11, 11, 8000),
        _daily('steps', 2026, 11, 12, 9100),
      ],
      'weight': [
        _daily(
          'weight',
          2026,
          11,
          10,
          81.2,
          origin: HealthDataOrigin.manual,
        ),
      ],
    },
    heartRate: [
      HealthSampleSummaryValue(
        start: DateTime.utc(2026, 11, 12, 9),
        end: DateTime.utc(2026, 11, 12, 10),
        average: 64,
        origin: HealthDataOrigin.wearable,
      ),
      HealthSampleSummaryValue(
        start: DateTime.utc(2026, 11, 12, 10),
        end: DateTime.utc(2026, 11, 12, 11),
        average: 66.4,
        origin: HealthDataOrigin.wearable,
      ),
    ],
    sessions: {
      'SLEEP': [
        HealthSessionValue(
          sessionType: 'SLEEP',
          startTime: DateTime.utc(2026, 11, 11, 21),
          endTime: DateTime.utc(2026, 11, 12, 5),
          durationMinutes: 480,
          origin: HealthDataOrigin.wearable,
        ),
      ],
      'EXERCISE': [
        HealthSessionValue(
          sessionType: 'EXERCISE',
          startTime: DateTime.utc(2026, 11, 12, 6),
          endTime: DateTime.utc(2026, 11, 12, 6, 20),
          durationMinutes: 20,
          origin: HealthDataOrigin.derived,
        ),
      ],
    },
  );
}

DailyMetricValue _daily(
  String metric,
  int year,
  int month,
  int day,
  double value, {
  HealthDataOrigin origin = HealthDataOrigin.wearable,
}) {
  return DailyMetricValue(
    metric: metric,
    date: DateTime(year, month, day),
    value: value,
    origin: origin,
  );
}

FilledButton _syncButton(WidgetTester tester) {
  return tester.widget<FilledButton>(
    find.descendant(
      of: find.byKey(const ValueKey('google-health-sync-now')),
      matching: find.byType(FilledButton),
    ),
  );
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _app(
  Widget page,
  FakeGoogleHealthRepository repository, {
  Locale? locale,
  double textScale = 1,
}) {
  return ProviderScope(
    overrides: [
      googleHealthRepositoryProvider.overrideWith((ref) => repository),
      googleHealthClockProvider.overrideWith((ref) => () => _now),
      devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
      nightscoutRepositoryProvider.overrideWith(
        (ref) => FakeNightscoutRepository(),
      ),
      nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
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
      home: page,
    ),
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
