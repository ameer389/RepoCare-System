import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/data/repositories/dashboard_repository.dart';
import 'package:mobile/features/dashboard/presentation/providers/dashboard_providers.dart';

void main() {
  test('handles healthScore null', () async {
    final container = _container(
      _FakeDashboardRepository(summary: _summary(healthScore: null)),
    );
    addTearDown(container.dispose);

    final state = await container.read(dashboardControllerProvider.future);

    expect(state.healthSummary.healthScore, isNull);
    expect(state.healthSummary.hasHealthScore, isFalse);
    expect(state.healthSummary.hasIncompleteStatus, isTrue);
  });

  test('handles no readings', () async {
    final container = _container(_FakeDashboardRepository(readings: const []));
    addTearDown(container.dispose);

    final state = await container.read(dashboardControllerProvider.future);

    expect(state.latestReadings, isEmpty);
    expect(state.latestReadingsFailed, isFalse);
  });

  test('handles one reading', () async {
    final container = _container(
      _FakeDashboardRepository(readings: [_reading('heartRate')]),
    );
    addTearDown(container.dispose);

    final state = await container.read(dashboardControllerProvider.future);

    expect(state.latestReadings, hasLength(1));
  });

  test('handles multiple readings', () async {
    final container = _container(
      _FakeDashboardRepository(
        readings: [_reading('heartRate'), _reading('glucose')],
      ),
    );
    addTearDown(container.dispose);

    final state = await container.read(dashboardControllerProvider.future);

    expect(state.latestReadings, hasLength(2));
  });

  test('handles health summary error', () async {
    final container = _container(_FakeDashboardRepository(failSummary: true));
    addTearDown(container.dispose);

    container.read(dashboardControllerProvider);
    await container.pump();

    expect(container.read(dashboardControllerProvider).hasError, isTrue);
  });

  test('handles readings error without blanking dashboard', () async {
    final container = _container(_FakeDashboardRepository(failReadings: true));
    addTearDown(container.dispose);

    final state = await container.read(dashboardControllerProvider.future);

    expect(state.healthSummary.latestSummary, isNotEmpty);
    expect(state.latestReadings, isEmpty);
    expect(state.latestReadingsFailed, isTrue);
  });

  test(
    'background refresh keeps cached summary until new data arrives',
    () async {
      final repository = _RefreshingDashboardRepository();
      final container = _container(repository);
      addTearDown(container.dispose);
      final initial = await container.read(dashboardControllerProvider.future);
      expect(initial.healthSummary.healthScore, 82);

      final refresh = container
          .read(dashboardControllerProvider.notifier)
          .refresh();
      expect(
        container
            .read(dashboardControllerProvider)
            .requireValue
            .healthSummary
            .healthScore,
        82,
      );
      repository.next.complete(_summary(healthScore: 87));
      await refresh;
      expect(
        container
            .read(dashboardControllerProvider)
            .requireValue
            .healthSummary
            .healthScore,
        87,
      );
    },
  );
}

class _RefreshingDashboardRepository implements DashboardRepository {
  int calls = 0;
  final next = Completer<HealthSummaryModel>();

  @override
  Future<HealthSummaryModel> getHealthSummary() {
    calls++;
    return calls == 1 ? Future.value(_summary()) : next.future;
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async =>
      const GetLatestSensorReadingsResponse(latestReadings: []);
}

ProviderContainer _container(DashboardRepository repository) {
  return ProviderContainer(
    overrides: [dashboardRepositoryProvider.overrideWith((ref) => repository)],
  );
}

HealthSummaryModel _summary({int? healthScore = 82}) {
  return HealthSummaryModel(
    healthScore: healthScore,
    overallStatus: healthScore == null ? 'INCOMPLETE' : 'LOOKING_GOOD',
    latestSummary: 'Backend summary.',
  );
}

SensorReadingModel _reading(String type) {
  return SensorReadingModel(
    readingId: 'reading-$type',
    deviceId: 'device-1',
    deviceName: 'Watch',
    readingType: type,
    value: 74,
    unit: 'bpm',
    quality: 'good',
    source: 'device',
    recordedAt: '2026-09-08T12:00:00Z',
    receivedAt: '2026-09-08T12:01:00Z',
    syncBatchId: 'batch-1',
  );
}

// Fake repository keeps controller tests independent of Firebase and networking.
class _FakeDashboardRepository implements DashboardRepository {
  _FakeDashboardRepository({
    HealthSummaryModel? summary,
    List<SensorReadingModel>? readings,
    this.failSummary = false,
    this.failReadings = false,
  }) : summary = summary ?? _summary(),
       readings = readings ?? [_reading('heartRate')];

  final HealthSummaryModel summary;
  final List<SensorReadingModel> readings;
  final bool failSummary;
  final bool failReadings;

  @override
  Future<HealthSummaryModel> getHealthSummary() async {
    if (failSummary) {
      throw Exception('health summary failed');
    }
    return summary;
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async {
    if (failReadings) {
      throw Exception('readings failed');
    }
    return GetLatestSensorReadingsResponse(latestReadings: readings);
  }
}
