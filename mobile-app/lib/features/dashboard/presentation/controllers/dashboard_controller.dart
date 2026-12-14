import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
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
}

// Coordinates dashboard loading without owning medical calculations.
class DashboardController extends AsyncNotifier<DashboardState>
    implements SessionDataController {
  bool _refreshInFlight = false;
  bool _latestReadingsInFlight = false;

  @override
  Future<DashboardState> build() async {
    ref.keepAliveForSession();
    _refreshInFlight = true;
    try {
      return await _loadDashboard();
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<void> retry() => refresh(showLoading: !state.hasValue);

  @override
  Future<void> refresh({bool showLoading = false}) async {
    if (_refreshInFlight || _latestReadingsInFlight) {
      return;
    }

    final current = state.asData?.value;
    if (showLoading || current == null) {
      state = const AsyncLoading();
    }

    _refreshInFlight = true;
    try {
      state = AsyncData(await _loadDashboard());
    } catch (error, stackTrace) {
      if (current == null) {
        state = AsyncError(error, stackTrace);
      }
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<void> retryLatestReadings() async {
    if (_refreshInFlight || _latestReadingsInFlight) {
      return;
    }

    final current = state.asData?.value;
    if (current == null) {
      await retry();
      return;
    }

    _latestReadingsInFlight = true;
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
    } finally {
      _latestReadingsInFlight = false;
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
