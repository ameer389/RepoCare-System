import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../../data/models/nightscout_models.dart';
import '../../data/nightscout_exception.dart';
import '../providers/glucose_data_providers.dart';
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

// Connection state of Nightscout. The glucose history is shared by every
// source and lives in GlucoseHistoryController.
class NightscoutState {
  const NightscoutState({
    required this.status,
    this.syncing = false,
    this.connecting = false,
    this.disconnecting = false,
    this.feedback,
    this.connectError,
    this.notice,
  });

  final NightscoutStatus status;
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
    return _load();
  }

  bool _isCurrent(int generation) => ref.mounted && generation == _generation;

  Future<void> retry() async {
    final generation = _generation;
    state = const AsyncLoading();
    final next = await AsyncValue.guard(_load);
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
      final loaded = await _load();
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
      next = await _load();
    } catch (_) {
      next = NightscoutState(status: connected);
    }
    if (_isCurrent(generation)) {
      state = AsyncData(next.copyWith(notice: NightscoutNotice.connected));
      ref.invalidate(nightscoutStatusProvider);
      _refreshSharedHistory();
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
      next = await _load();
    } catch (_) {
      next = current;
    }
    if (_isCurrent(generation)) {
      state = AsyncData(next.copyWith(syncing: false, feedback: feedback));
      ref.invalidate(nightscoutStatusProvider);
      _refreshSharedHistory();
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
          notice: NightscoutNotice.disconnected,
        ),
      );
      ref.invalidate(nightscoutStatusProvider);
      ref.invalidate(dashboardHealthSourcesProvider);
      // Stored data stays visible in the shared history.
      _refreshSharedHistory();
    }
  }

  Future<NightscoutState> _load() async {
    final status = await ref.read(nightscoutRepositoryProvider).getStatus();
    return NightscoutState(status: status);
  }

  // New Nightscout data (or a disconnect) changes the shared history.
  void _refreshSharedHistory() {
    ref.invalidate(glucoseSourcesProvider);
    ref.invalidate(glucoseHistoryControllerProvider);
  }
}
