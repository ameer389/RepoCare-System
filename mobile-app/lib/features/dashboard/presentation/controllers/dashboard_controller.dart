import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/health_summary_model.dart';
import '../../data/models/latest_sensor_readings_response.dart';
import '../providers/dashboard_providers.dart';

// Health summary is required; latest readings are optional section data.
class DashboardState {
  const DashboardState({
    required this.healthSummary,
    required this.latestReadings,
    this.latestReadingsFailed = false,
  });

  final HealthSummaryModel healthSummary;
  final List<SensorReadingModel> latestReadings;
  final bool latestReadingsFailed;

  bool get isIncomplete => healthSummary.isIncomplete;
}

// Coordinates dashboard loading without owning medical calculations.
class DashboardController extends AsyncNotifier<DashboardState> {
  @override
  Future<DashboardState> build() {
    return _loadDashboard();
  }

  Future<void> retry() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(_loadDashboard);
  }

  Future<void> retryLatestReadings() async {
    final current = state.asData?.value;
    if (current == null) {
      await retry();
      return;
    }

    try {
      final readings = await ref
          .read(dashboardRepositoryProvider)
          .getLatestSensorReadings();
      state = AsyncData(
        DashboardState(
          healthSummary: current.healthSummary,
          latestReadings: readings.latestReadings,
        ),
      );
    } on Object {
      // Readings failure should not block the rest of the dashboard.
      state = AsyncData(
        DashboardState(
          healthSummary: current.healthSummary,
          latestReadings: current.latestReadings,
          latestReadingsFailed: true,
        ),
      );
    }
  }

  Future<DashboardState> _loadDashboard() async {
    final repository = ref.read(dashboardRepositoryProvider);
    final healthSummary = await repository.getHealthSummary();

    try {
      final readings = await repository.getLatestSensorReadings();
      return DashboardState(
        healthSummary: healthSummary,
        latestReadings: readings.latestReadings,
      );
    } on Object {
      // Keep the main dashboard usable when only device readings fail.
      return DashboardState(
        healthSummary: healthSummary,
        latestReadings: const [],
        latestReadingsFailed: true,
      );
    }
  }
}
