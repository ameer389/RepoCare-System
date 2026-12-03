import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/glucose_analytics_models.dart';
import '../../domain/carelink_export_guide.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/nightscout_providers.dart';

class GlucoseAnalyticsState {
  const GlucoseAnalyticsState({
    required this.days,
    required this.timeZone,
    this.source = 'AUTO',
    this.data,
    this.loading = false,
    this.failed = false,
  });

  final int days;
  // The IANA zone local days and hours are counted in.
  final String timeZone;
  // AUTO, NIGHTSCOUT or CARELINK_CSV.
  final String source;
  final GlucoseAnalytics? data;
  final bool loading;
  final bool failed;

  GlucoseAnalyticsState copyWith({
    int? days,
    String? source,
    GlucoseAnalytics? data,
    bool clearData = false,
    bool? loading,
    bool? failed,
  }) {
    return GlucoseAnalyticsState(
      days: days ?? this.days,
      timeZone: timeZone,
      source: source ?? this.source,
      data: clearData ? null : data ?? this.data,
      loading: loading ?? this.loading,
      failed: failed ?? this.failed,
    );
  }
}

// The zone for local days: the zone the user confirmed for their latest
// CareLink import, else Asia/Riyadh when the phone is at UTC+3, else UTC.
String glucoseAnalyticsZone({
  required String? importZone,
  required Duration deviceOffset,
}) =>
    suggestedCareLinkTimeZone(
      previousImportZone: importZone,
      deviceOffset: deviceOffset,
    ) ??
    'UTC';

// Analytics of the newest stored data, computed by the backend on request.
class GlucoseAnalyticsController extends AsyncNotifier<GlucoseAnalyticsState> {
  int _request = 0;

  @override
  Future<GlucoseAnalyticsState> build() async {
    ref.watch(nightscoutUserIdProvider);
    _request++;
    final sources = await ref.watch(glucoseSourcesProvider.future);
    final zone = glucoseAnalyticsZone(
      importZone: sources.latestImport?.timeZone,
      deviceOffset: ref.read(careLinkDeviceOffsetProvider),
    );
    final data = await _fetch(glucoseAnalyticsDefaultDays, zone, 'AUTO');
    return GlucoseAnalyticsState(
      days: glucoseAnalyticsDefaultDays,
      timeZone: zone,
      data: data,
    );
  }

  Future<GlucoseAnalytics> _fetch(int days, String zone, String source) => ref
      .read(glucoseDataRepositoryProvider)
      .getAnalytics(days: days, timeZone: zone, source: source);

  // Shows the metrics of one source (or AUTO). Sources are never combined.
  Future<void> selectSource(String source) async {
    final current = state.asData?.value;
    if (current == null || current.source == source && !current.failed) {
      return;
    }
    await _load(current.copyWith(source: source));
  }

  Future<void> selectDays(int days) async {
    final current = state.asData?.value;
    if (current == null || current.days == days && !current.failed) {
      return;
    }
    await _load(current.copyWith(days: days));
  }

  Future<void> reload() async {
    final current = state.asData?.value;
    if (current == null) {
      ref.invalidateSelf();
      return;
    }
    await _load(current);
  }

  Future<void> _load(GlucoseAnalyticsState next) async {
    final request = ++_request;
    state = AsyncData(next.copyWith(loading: true, failed: false));
    try {
      final data = await _fetch(next.days, next.timeZone, next.source);
      if (request == _request) {
        state = AsyncData(
          next.copyWith(data: data, loading: false, failed: false),
        );
      }
    } catch (_) {
      if (request == _request) {
        state = AsyncData(
          next.copyWith(clearData: true, loading: false, failed: true),
        );
      }
    }
  }
}
