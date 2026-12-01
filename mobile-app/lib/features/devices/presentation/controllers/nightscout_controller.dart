import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/glucose_models.dart';
import '../../data/models/nightscout_models.dart';
import '../../data/nightscout_exception.dart';
import '../providers/nightscout_providers.dart';

// Outcome of the last manual sync, shown under the Sync now button.
class NightscoutSyncFeedback {
  const NightscoutSyncFeedback.result(NightscoutSyncResultKind this.result)
    : error = null,
      retryAfter = null;

  const NightscoutSyncFeedback.error(
    NightscoutErrorKind this.error, {
    this.retryAfter,
  }) : result = null;

  final NightscoutSyncResultKind? result;
  final NightscoutErrorKind? error;
  final Duration? retryAfter;
}

enum NightscoutNotice { connected, disconnected, disconnectFailed }

class NightscoutState {
  const NightscoutState({
    required this.status,
    this.period = GlucosePeriod.defaultPeriod,
    this.history,
    this.historyFailed = false,
    this.loadingHistory = false,
    this.syncing = false,
    this.connecting = false,
    this.disconnecting = false,
    this.feedback,
    this.connectError,
    this.notice,
  });

  final NightscoutStatus status;
  final GlucosePeriod period;
  // Stored readings of [period]; null when not loaded.
  final GlucoseHistory? history;
  final bool historyFailed;
  final bool loadingHistory;
  final bool syncing;
  final bool connecting;
  final bool disconnecting;
  final NightscoutSyncFeedback? feedback;
  // Why the last connect attempt failed.
  final NightscoutErrorKind? connectError;
  final NightscoutNotice? notice;

  bool get busy => syncing || connecting || disconnecting;

  NightscoutState copyWith({
    NightscoutStatus? status,
    GlucosePeriod? period,
    GlucoseHistory? history,
    bool clearHistory = false,
    bool? historyFailed,
    bool? loadingHistory,
    bool? syncing,
    bool? connecting,
    bool? disconnecting,
    NightscoutSyncFeedback? feedback,
    bool clearFeedback = false,
    NightscoutErrorKind? connectError,
    bool clearConnectError = false,
    NightscoutNotice? notice,
    bool clearNotice = false,
  }) {
    return NightscoutState(
      status: status ?? this.status,
      period: period ?? this.period,
      history: clearHistory ? null : history ?? this.history,
      historyFailed: historyFailed ?? this.historyFailed,
      loadingHistory: loadingHistory ?? this.loadingHistory,
      syncing: syncing ?? this.syncing,
      connecting: connecting ?? this.connecting,
      disconnecting: disconnecting ?? this.disconnecting,
      feedback: clearFeedback ? null : feedback ?? this.feedback,
      connectError: clearConnectError
          ? null
          : connectError ?? this.connectError,
      notice: clearNotice ? null : notice ?? this.notice,
    );
  }
}

class NightscoutController extends AsyncNotifier<NightscoutState> {
  // Incremented on every build (for example after an account switch), so a
  // request started for the previous account never writes into this state.
  int _generation = 0;
  bool _refreshInFlight = false;

  @override
  Future<NightscoutState> build() {
    ref.watch(nightscoutUserIdProvider);
    _generation++;
    _refreshInFlight = false;
    return _load(GlucosePeriod.defaultPeriod);
  }

  bool _isCurrent(int generation) => ref.mounted && generation == _generation;

  Future<void> retry() async {
    final generation = _generation;
    final period = state.asData?.value.period ?? GlucosePeriod.defaultPeriod;
    state = const AsyncLoading();
    final next = await AsyncValue.guard(() => _load(period));
    if (_isCurrent(generation)) {
      state = next;
    }
  }

  // Background refresh: keeps the current screen on failure.
  Future<void> refresh() async {
    final current = state.asData?.value;
    if (current == null) {
      if (!state.isLoading) {
        await retry();
      }
      return;
    }
    if (_refreshInFlight || current.busy) {
      return;
    }
    final generation = _generation;
    _refreshInFlight = true;
    try {
      final loaded = await _load(current.period);
      if (!_isCurrent(generation)) {
        return;
      }
      final latest = state.asData?.value ?? current;
      state = AsyncData(
        loaded.copyWith(
          feedback: latest.feedback,
          notice: latest.notice,
          connectError: latest.connectError,
        ),
      );
    } catch (_) {
      // Keep what is on screen.
    } finally {
      if (generation == _generation) {
        _refreshInFlight = false;
      }
    }
    if (_isCurrent(generation)) {
      ref.invalidate(nightscoutStatusProvider);
    }
  }

  // Connects (or replaces the key of) the Nightscout site. Returns true when
  // the backend accepted the site and key. The key is passed straight to the
  // request and never kept in state.
  Future<bool> connect({
    required String siteUrl,
    required String accessKey,
  }) async {
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return false;
    }
    final generation = _generation;
    state = AsyncData(
      current.copyWith(
        connecting: true,
        clearConnectError: true,
        clearNotice: true,
        clearFeedback: true,
      ),
    );
    final repository = ref.read(nightscoutRepositoryProvider);
    NightscoutStatus connected;
    try {
      connected = await repository.connect(
        siteUrl: siteUrl,
        accessKey: accessKey,
      );
    } on NightscoutException catch (error) {
      if (_isCurrent(generation)) {
        state = AsyncData(
          current.copyWith(connecting: false, connectError: error.kind),
        );
      }
      return false;
    } catch (_) {
      if (_isCurrent(generation)) {
        state = AsyncData(
          current.copyWith(
            connecting: false,
            connectError: NightscoutErrorKind.unexpected,
          ),
        );
      }
      return false;
    }
    if (!_isCurrent(generation)) {
      return false;
    }

    NightscoutState next;
    try {
      next = await _load(current.period);
    } catch (_) {
      next = NightscoutState(status: connected, period: current.period);
    }
    if (_isCurrent(generation)) {
      state = AsyncData(next.copyWith(notice: NightscoutNotice.connected));
      ref.invalidate(nightscoutStatusProvider);
    }
    return true;
  }

  // Manual sync. The result (or why it could not run) is kept for display.
  Future<void> sync() async {
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    final generation = _generation;
    state = AsyncData(
      current.copyWith(syncing: true, clearFeedback: true, clearNotice: true),
    );

    NightscoutSyncFeedback feedback;
    try {
      final outcome = await ref.read(nightscoutRepositoryProvider).sync();
      feedback = NightscoutSyncFeedback.result(outcome.result);
    } on NightscoutException catch (error) {
      feedback = NightscoutSyncFeedback.error(
        error.kind,
        retryAfter: error.retryAfter,
      );
    } catch (_) {
      feedback = const NightscoutSyncFeedback.error(
        NightscoutErrorKind.unexpected,
      );
    }
    if (!_isCurrent(generation)) {
      return;
    }

    NightscoutState next;
    try {
      next = await _load(current.period);
    } catch (_) {
      next = current;
    }
    if (_isCurrent(generation)) {
      state = AsyncData(next.copyWith(syncing: false, feedback: feedback));
      ref.invalidate(nightscoutStatusProvider);
    }
  }

  // Deletes the stored credentials and stops syncing. Stored data is kept.
  Future<void> disconnect() async {
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    final generation = _generation;
    state = AsyncData(
      current.copyWith(
        disconnecting: true,
        clearNotice: true,
        clearFeedback: true,
        clearConnectError: true,
      ),
    );
    NightscoutStatus disconnected;
    try {
      disconnected = await ref.read(nightscoutRepositoryProvider).disconnect();
    } catch (_) {
      if (_isCurrent(generation)) {
        state = AsyncData(
          current.copyWith(
            disconnecting: false,
            notice: NightscoutNotice.disconnectFailed,
          ),
        );
      }
      return;
    }
    if (_isCurrent(generation)) {
      state = AsyncData(
        NightscoutState(
          status: disconnected,
          period: current.period,
          notice: NightscoutNotice.disconnected,
        ),
      );
      ref.invalidate(nightscoutStatusProvider);
    }
  }

  Future<void> selectPeriod(GlucosePeriod period) async {
    final current = state.asData?.value;
    if (current == null || current.period == period) {
      return;
    }
    final generation = _generation;
    state = AsyncData(
      current.copyWith(
        period: period,
        loadingHistory: true,
        historyFailed: false,
        clearHistory: true,
      ),
    );
    final (history, failed) = await _history(period);
    if (!_isCurrent(generation)) {
      return;
    }
    final latest = state.asData?.value;
    // A later period choice wins.
    if (latest == null || latest.period != period) {
      return;
    }
    state = AsyncData(
      latest.copyWith(
        history: history,
        clearHistory: history == null,
        historyFailed: failed,
        loadingHistory: false,
      ),
    );
  }

  Future<NightscoutState> _load(GlucosePeriod period) async {
    final status = await ref.read(nightscoutRepositoryProvider).getStatus();
    if (!status.state.isLinked) {
      return NightscoutState(status: status, period: period);
    }
    final (history, failed) = await _history(period);
    return NightscoutState(
      status: status,
      period: period,
      history: history,
      historyFailed: failed,
    );
  }

  Future<(GlucoseHistory?, bool)> _history(GlucosePeriod period) async {
    final now = ref.read(nightscoutClockProvider)().toUtc();
    try {
      final data = await ref
          .read(nightscoutRepositoryProvider)
          .getGlucose(
            from: now.subtract(period.duration),
            to: now,
            period: period,
          );
      return (data.history, false);
    } on NightscoutException catch (error) {
      // No source yet: nothing to show, not a failure.
      if (error.kind == NightscoutErrorKind.notConnected) {
        return (null, false);
      }
      return (null, true);
    } catch (_) {
      return (null, true);
    }
  }
}
