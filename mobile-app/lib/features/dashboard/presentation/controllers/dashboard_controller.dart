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
    final loadRef = ref;
    _refreshInFlight = true;
    _latestReadingsInFlight = false;
    try {
      return await _loadDashboard();
    } finally {
      if (loadRef.mounted) _refreshInFlight = false;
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
    final loadRef = ref;
    try {
      final loaded = await _loadDashboard();
      if (loadRef.mounted) state = AsyncData(loaded);
    } catch (error, stackTrace) {
      if (loadRef.mounted && current == null) {
        state = AsyncError(error, stackTrace);
      }
    } finally {
      if (loadRef.mounted) _refreshInFlight = false;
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
    final loadRef = ref;
    try {
      final readings = await ref
          .read(dashboardRepositoryProvider)
          .getLatestSensorReadings();
      if (!loadRef.mounted) return;
      state = AsyncData(
        DashboardState(
          healthSummary: current.healthSummary,
          latestReadings: readings.latestReadings,
        ),
      );
    } on Object {
      if (!loadRef.mounted) return;
      // Readings failure should not block the rest of the dashboard.
      state = AsyncData(
        DashboardState(
          healthSummary: current.healthSummary,
          latestReadings: const [],
          latestReadingsFailed: true,
        ),
      );
    } finally {
      if (loadRef.mounted) _latestReadingsInFlight = false;
    }
  }

  Future<DashboardState> _loadDashboard() async {
    final loadRef = ref;
    final repository = ref.read(dashboardRepositoryProvider);
    final healthSummary = await repository.getHealthSummary();
    if (!loadRef.mounted) {
      return DashboardState(
        healthSummary: healthSummary,
        latestReadings: const [],
      );
    }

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
