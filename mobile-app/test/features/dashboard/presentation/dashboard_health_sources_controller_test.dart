import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/cache/user_data_reset.dart';
import 'package:mobile/features/dashboard/presentation/providers/dashboard_providers.dart';
import 'package:mobile/features/devices/data/google_health_exception.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';

import '../../devices/google_health_fakes.dart';
import '../../devices/nightscout_fakes.dart';

// Synthetic fixtures only.
final _now = DateTime.utc(2026, 12, 1, 10);

Map<String, dynamic> _linked(List<String> withData) => {
  'status': 'CONNECTED',
  'metrics': [
    for (final metric in const ['heart_rate_samples', 'spo2', 'sleep_sessions'])
      {
        'metric': metric,
        'availability': withData.contains(metric) ? 'HAS_DATA' : 'NO_DATA',
      },
  ],
};

ProviderContainer _container(
  FakeGoogleHealthRepository googleHealth,
  FakeNightscoutRepository nightscout,
) {
  final container = ProviderContainer(
    overrides: [
      googleHealthRepositoryProvider.overrideWithValue(googleHealth),
      nightscoutRepositoryProvider.overrideWithValue(nightscout),
      googleHealthClockProvider.overrideWithValue(() => _now),
    ],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  test('disconnecting either provider clears its dashboard cache', () async {
    final googleHealth = FakeGoogleHealthRepository(statusJson: _linked([]));
    final nightscout = FakeNightscoutRepository(statusJson: nightscoutStatus());
    final container = _container(googleHealth, nightscout);
    final first = await container.read(dashboardHealthSourcesProvider.future);
    expect(first.googleHealthLinked && first.nightscoutLinked, isTrue);

    await container.read(googleHealthControllerProvider.future);
    await container.read(googleHealthControllerProvider.notifier).disconnect();
    final afterGoogle = await container.read(
      dashboardHealthSourcesProvider.future,
    );
    expect(afterGoogle.googleHealthLinked, isFalse);
    expect(afterGoogle.nightscoutLinked, isTrue);

    await container.read(nightscoutControllerProvider.future);
    await container.read(nightscoutControllerProvider.notifier).disconnect();
    final afterNightscout = await container.read(
      dashboardHealthSourcesProvider.future,
    );
    expect(afterNightscout.anySourceLinked, isFalse);
    expect(afterNightscout.nightscout?.latestReading, isNull);
  });

  test(
    'a refresh started by the previous account cannot restore its data',
    () async {
      final nightscout = _DelayedNightscoutRepository()
        ..statusJson = nightscoutStatus();
      final container = _container(FakeGoogleHealthRepository(), nightscout);
      final sub = container.listen(dashboardHealthSourcesProvider, (_, _) {});
      addTearDown(sub.close);
      expect(
        (await container.read(
          dashboardHealthSourcesProvider.future,
        )).nightscoutLinked,
        isTrue,
      );

      final oldStatus = nightscout.nextStatus = Completer<NightscoutStatus>();
      final controller = container.read(
        dashboardHealthSourcesProvider.notifier,
      );
      final refresh = controller.refresh();
      final overlappingRefresh = controller.refresh();
      expect(nightscout.calls, ['status', 'delayed status']);

      final reset = container.read(userDataResetProvider);
      reset.reset(signedIn: false);
      nightscout.statusJson = FakeNightscoutRepository.notConnectedJson;
      reset.reset(signedIn: true);
      expect(
        (await container.read(
          dashboardHealthSourcesProvider.future,
        )).nightscoutLinked,
        isFalse,
      );

      oldStatus.complete(NightscoutStatus.fromJson(nightscoutStatus()));
      await Future.wait([refresh, overlappingRefresh]);
      expect(
        container
            .read(dashboardHealthSourcesProvider)
            .requireValue
            .nightscoutLinked,
        isFalse,
      );
    },
  );

  test('nothing linked: only the two status requests are made', () async {
    final googleHealth = FakeGoogleHealthRepository();
    final nightscout = FakeNightscoutRepository();
    final container = _container(googleHealth, nightscout);

    final readings = await container.read(
      dashboardHealthSourcesProvider.future,
    );

    expect(readings.anySourceLinked, isFalse);
    expect(googleHealth.calls, ['status']);
    expect(nightscout.calls, ['status']);
  });

  test('only metrics with HAS_DATA are requested', () async {
    final googleHealth = FakeGoogleHealthRepository(
      statusJson: _linked(['spo2']),
      daily: {
        'spo2': [
          DailyMetricValue(
            metric: 'spo2',
            date: DateTime(2026, 12, 1),
            value: 96,
            origin: HealthDataOrigin.wearable,
          ),
        ],
      },
    );
    final container = _container(googleHealth, FakeNightscoutRepository());

    final readings = await container.read(
      dashboardHealthSourcesProvider.future,
    );

    expect(googleHealth.calls, ['status', 'daily:spo2']);
    expect(readings.googleHealthLinked, isTrue);
    expect(readings.spo2Days.single.value, 96);
    expect(readings.heartRateSummaries, isEmpty);
    expect(readings.sleepSessions, isEmpty);
  });

  test('each source fails on its own', () async {
    final googleHealth = FakeGoogleHealthRepository(
      statusError: const GoogleHealthException(GoogleHealthErrorKind.network),
    );
    final nightscout = FakeNightscoutRepository(statusJson: nightscoutStatus());
    final container = _container(googleHealth, nightscout);

    final readings = await container.read(
      dashboardHealthSourcesProvider.future,
    );
    expect(readings.googleHealthLinked, isFalse);
    expect(readings.nightscoutLinked, isTrue);
    expect(readings.nightscout?.latestReading?.valueMgDl, 128);

    final failingNightscout = FakeNightscoutRepository()
      ..statusError = const NightscoutException(NightscoutErrorKind.network);
    final failingDaily = FakeGoogleHealthRepository(
      statusJson: _linked(['spo2', 'heart_rate_samples']),
      failingDaily: {'spo2'},
      heartRate: [
        HealthSampleSummaryValue(
          start: _now.subtract(const Duration(hours: 2)),
          end: _now.subtract(const Duration(hours: 1)),
          average: 68,
          origin: HealthDataOrigin.wearable,
        ),
      ],
    );
    final other = await _container(
      failingDaily,
      failingNightscout,
    ).read(dashboardHealthSourcesProvider.future);
    expect(other.nightscoutLinked, isFalse);
    expect(other.googleHealthLinked, isTrue);
    expect(other.spo2Days, isEmpty);
    expect(other.heartRateSummaries.single.average, 68);
  });

  test('refresh reloads in place and picks up new data', () async {
    final nightscout = FakeNightscoutRepository();
    final container = _container(FakeGoogleHealthRepository(), nightscout);
    final sub = container.listen(dashboardHealthSourcesProvider, (_, _) {});
    addTearDown(sub.close);

    final first = await container.read(dashboardHealthSourcesProvider.future);
    expect(first.nightscoutLinked, isFalse);

    nightscout.statusJson = nightscoutStatus();
    await container.read(dashboardHealthSourcesProvider.notifier).refresh();

    final refreshed = container.read(dashboardHealthSourcesProvider).value!;
    expect(refreshed.nightscoutLinked, isTrue);
    expect(nightscout.calls, ['status', 'status']);
  });
}

class _DelayedNightscoutRepository extends FakeNightscoutRepository {
  Completer<NightscoutStatus>? nextStatus;

  @override
  Future<NightscoutStatus> getStatus() {
    final delayed = nextStatus;
    nextStatus = null;
    if (delayed == null) return super.getStatus();
    calls.add('delayed status');
    return delayed.future;
  }
}
