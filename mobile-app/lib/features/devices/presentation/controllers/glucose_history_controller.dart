import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/glucose_data_models.dart';
import '../../data/models/glucose_models.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/nightscout_providers.dart';

class GlucoseHistoryState {
  const GlucoseHistoryState({
    required this.period,
    required this.end,
    required this.now,
    this.data,
    this.loading = false,
    this.failed = false,
    this.latest,
    this.latestProvider,
  });

  final GlucosePeriod period;
  // End of the shown window. It is "now" unless the newest stored data is
  // older (for example an imported file): then the window ends at that data.
  final DateTime end;
  final DateTime now;
  final UnifiedGlucoseHistory? data;
  final bool loading;
  final bool failed;
  // The newest stored CGM reading and its source, found when the newest
  // window was loaded; kept while the user steps through older windows.
  final GlucoseReading? latest;
  final GlucoseDataProvider? latestProvider;

  DateTime get start => end.subtract(period.duration);

  bool get canGoEarlier {
    final first = data?.dataFrom;
    return !loading && first != null && first.isBefore(start);
  }

  bool get canGoLater => !loading && end.isBefore(now);

  GlucoseHistoryState copyWith({
    GlucosePeriod? period,
    DateTime? end,
    UnifiedGlucoseHistory? data,
    bool clearData = false,
    bool? loading,
    bool? failed,
  }) {
    return GlucoseHistoryState(
      period: period ?? this.period,
      end: end ?? this.end,
      now: now,
      data: clearData ? null : data ?? this.data,
      loading: loading ?? this.loading,
      failed: failed ?? this.failed,
      latest: latest,
      latestProvider: latestProvider,
    );
  }
}

// One history for every glucose source (Nightscout and CareLink imports),
// reconciled by the backend. Shown by the shared history section.
class GlucoseHistoryController extends AsyncNotifier<GlucoseHistoryState> {
  int _request = 0;

  @override
  Future<GlucoseHistoryState> build() {
    ref.watch(nightscoutUserIdProvider);
    _request++;
    return _latest(GlucosePeriod.defaultPeriod);
  }

  // The newest window: ends now, or at the newest stored reading when that
  // is older than the window (imported data stays visible).
  Future<GlucoseHistoryState> _latest(GlucosePeriod period) async {
    final now = ref.read(nightscoutClockProvider)().toUtc();
    final first = await _fetch(period, now);
    final newest = first.dataTo;
    if (first.history.readings.isEmpty &&
        newest != null &&
        newest.isBefore(now.subtract(period.duration))) {
      final end = newest.add(const Duration(minutes: 1));
      final data = await _fetch(period, end);
      return GlucoseHistoryState(
        period: period,
        end: end,
        now: now,
        data: data,
        latest: data.latest,
        latestProvider: data.latestProvider,
      );
    }
    return GlucoseHistoryState(
      period: period,
      end: now,
      now: now,
      data: first,
      latest: first.latest,
      latestProvider: first.latestProvider,
    );
  }

  Future<UnifiedGlucoseHistory> _fetch(GlucosePeriod period, DateTime end) {
    return ref
        .read(glucoseDataRepositoryProvider)
        .getHistory(
          from: end.subtract(period.duration),
          to: end,
          period: period,
        );
  }

  Future<void> selectPeriod(GlucosePeriod period) async {
    final current = state.asData?.value;
    if (current == null || current.period == period) {
      return;
    }
    final end = current.end.isBefore(current.now) ? current.end : current.now;
    await _show(current.copyWith(period: period, end: end));
  }

  Future<void> earlier() async {
    final current = state.asData?.value;
    if (current == null || !current.canGoEarlier) {
      return;
    }
    await _show(current.copyWith(end: current.start));
  }

  Future<void> later() async {
    final current = state.asData?.value;
    if (current == null || !current.canGoLater) {
      return;
    }
    final next = current.end.add(current.period.duration);
    await _show(
      current.copyWith(end: next.isAfter(current.now) ? current.now : next),
    );
  }

  // Back to the newest data, for example after an import.
  Future<void> reload() async {
    final request = ++_request;
    final period = state.asData?.value.period ?? GlucosePeriod.defaultPeriod;
    final next = await AsyncValue.guard(() => _latest(period));
    if (ref.mounted && request == _request) {
      state = next;
    }
  }

  Future<void> _show(GlucoseHistoryState target) async {
    final request = ++_request;
    state = AsyncData(target.copyWith(loading: true, failed: false));
    try {
      final data = await _fetch(target.period, target.end);
      if (ref.mounted && request == _request) {
        state = AsyncData(
          target.copyWith(data: data, loading: false, failed: false),
        );
      }
    } catch (_) {
      if (ref.mounted && request == _request) {
        state = AsyncData(
          target.copyWith(clearData: true, loading: false, failed: true),
        );
      }
    }
  }
}
