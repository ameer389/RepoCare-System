import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
import '../../../devices/data/models/google_health_models.dart';
import '../../../devices/data/models/nightscout_models.dart';
import '../../../devices/presentation/providers/google_health_providers.dart';
import '../../../devices/presentation/providers/nightscout_providers.dart';
import '../../domain/dashboard_vitals.dart';

/// Loads the Google Health (heart rate, SpO₂, sleep) and Nightscout (latest
/// glucose) values for the dashboard through the existing repositories.
///
/// It never fails as a whole: a source that is not linked, has no data or
/// whose request fails contributes nothing, and the rest of the dashboard is
/// unaffected. Kept for the session like the dashboard itself, and reloaded
/// in place by the dashboard's existing refresh (no polling).
class DashboardHealthSourcesController
    extends AsyncNotifier<DashboardExternalReadings>
    implements SessionDataController {
  Future<DashboardExternalReadings>? _pending;

  @override
  Future<DashboardExternalReadings> build() {
    ref.keepAliveForSession();
    return _startLoad();
  }

  /// Background reload: the values on screen stay until the new ones arrive.
  @override
  Future<void> refresh() async {
    final pending = _pending;
    if (pending != null) {
      await pending;
      return;
    }
    final loadRef = ref;
    final loaded = await _startLoad();
    if (loadRef.mounted) state = AsyncData(loaded);
  }

  Future<DashboardExternalReadings> _startLoad() {
    final request = _load();
    _pending = request;
    return request.whenComplete(() {
      if (identical(_pending, request)) _pending = null;
    });
  }

  Future<DashboardExternalReadings> _load() async {
    final now = ref.read(googleHealthClockProvider)();
    final results = await Future.wait<Object?>([
      _googleHealth(now),
      _nightscout(),
    ]);
    final googleHealth = results[0] as _GoogleHealthValues?;
    final nightscout = results[1] as NightscoutStatus?;
    return DashboardExternalReadings(
      googleHealthLinked: googleHealth != null,
      nightscoutLinked: nightscout?.state.isLinked ?? false,
      heartRateSummaries: googleHealth?.heartRate ?? const [],
      spo2Days: googleHealth?.spo2 ?? const [],
      sleepSessions: googleHealth?.sleep ?? const [],
      nightscout: nightscout,
    );
  }

  /// Null when Google Health is not linked or its status cannot be read.
  /// Only metrics the backend reports as HAS_DATA are requested, over the
  /// shortest window their freshness rule allows.
  Future<_GoogleHealthValues?> _googleHealth(DateTime now) async {
    final loadRef = ref;
    final repository = ref.read(googleHealthRepositoryProvider);
    final GoogleHealthStatus status;
    try {
      status = await repository.getStatus();
    } on Object {
      return null;
    }
    if (!loadRef.mounted || !status.status.isLinked) return null;

    bool hasData(String metric) =>
        status.availabilityOf(metric) == GoogleHealthAvailability.hasData;
    final today = DateTime(now.year, now.month, now.day);

    final values = await Future.wait<List<Object>>([
      if (hasData('heart_rate_samples'))
        _orEmpty(
          repository.getSampleSummaries(
            'heart-rate',
            from: now.subtract(dashboardMeasurementMaxAge),
            to: now,
          ),
        )
      else
        Future.value(const []),
      if (hasData('spo2'))
        _orEmpty(
          repository.getDailyMetrics(
            'spo2',
            from: DateTime(now.year, now.month, now.day - 1),
            to: today,
          ),
        )
      else
        Future.value(const []),
      if (hasData('sleep_sessions'))
        _orEmpty(
          repository.getSessions(
            'SLEEP',
            // A session that ended within the sleep window may have started
            // up to a full day earlier.
            from: now.subtract(
              dashboardSleepMaxAge + dashboardSleepMaxDuration,
            ),
            to: now,
          ),
        )
      else
        Future.value(const []),
    ]);
    return _GoogleHealthValues(
      heartRate: values[0].whereType<HealthSampleSummaryValue>().toList(),
      spo2: values[1].whereType<DailyMetricValue>().toList(),
      sleep: values[2].whereType<HealthSessionValue>().toList(),
    );
  }

  /// Null when Nightscout cannot be read (including when the feature is not
  /// available on the server).
  Future<NightscoutStatus?> _nightscout() async {
    try {
      return await ref.read(nightscoutRepositoryProvider).getStatus();
    } on Object {
      return null;
    }
  }

  static Future<List<Object>> _orEmpty<T extends Object>(
    Future<List<T>> request,
  ) async {
    try {
      return await request;
    } on Object {
      return const [];
    }
  }
}

class _GoogleHealthValues {
  const _GoogleHealthValues({
    required this.heartRate,
    required this.spo2,
    required this.sleep,
  });

  final List<HealthSampleSummaryValue> heartRate;
  final List<DailyMetricValue> spo2;
  final List<HealthSessionValue> sleep;
}
