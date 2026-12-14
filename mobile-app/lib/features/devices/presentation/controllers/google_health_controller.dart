import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../../data/google_health_exception.dart';
import '../../data/models/google_health_models.dart';
import '../../domain/google_health_metrics.dart';
import '../providers/google_health_providers.dart';

// Outcome of the last manual sync, shown under the sync button.
class GoogleHealthSyncFeedback {
  const GoogleHealthSyncFeedback.result(GoogleHealthSyncResult this.result)
    : error = null,
      retryAfter = null;

  const GoogleHealthSyncFeedback.error(
    GoogleHealthErrorKind this.error, {
    this.retryAfter,
  }) : result = null;

  final GoogleHealthSyncResult? result;
  final GoogleHealthErrorKind? error;
  final Duration? retryAfter;
}

// Outcome of connecting or disconnecting, shown on the Google Health screen.
enum GoogleHealthConnectionNotice {
  connected,
  denied,
  accountNotLinked,
  alreadyLinked,
  insufficientScope,
  invalidState,
  connectFailed,
  browserUnavailable,
  sessionExpired,
  network,
  providerUnavailable,
  disconnected,
  disconnectFailed,
}

class GoogleHealthState {
  const GoogleHealthState({
    required this.status,
    this.latest = const {},
    this.failedValues = const {},
    this.syncing = false,
    this.feedback,
    this.connecting = false,
    this.disconnecting = false,
    this.notice,
  });

  final GoogleHealthStatus status;
  // Latest value per metric key, loaded only for metrics with HAS_DATA.
  final Map<String, HealthLatestValue> latest;
  // HAS_DATA metrics whose latest value could not be loaded.
  final Set<String> failedValues;
  final bool syncing;
  final GoogleHealthSyncFeedback? feedback;
  // True from the Connect tap until the app is back from the browser.
  final bool connecting;
  final bool disconnecting;
  final GoogleHealthConnectionNotice? notice;

  bool get busy => syncing || connecting || disconnecting;

  GoogleHealthState copyWith({
    GoogleHealthStatus? status,
    Map<String, HealthLatestValue>? latest,
    Set<String>? failedValues,
    bool? syncing,
    GoogleHealthSyncFeedback? feedback,
    bool clearFeedback = false,
    bool? connecting,
    bool? disconnecting,
    GoogleHealthConnectionNotice? notice,
    bool clearNotice = false,
  }) {
    return GoogleHealthState(
      status: status ?? this.status,
      latest: latest ?? this.latest,
      failedValues: failedValues ?? this.failedValues,
      syncing: syncing ?? this.syncing,
      feedback: clearFeedback ? null : feedback ?? this.feedback,
      connecting: connecting ?? this.connecting,
      disconnecting: disconnecting ?? this.disconnecting,
      notice: clearNotice ? null : notice ?? this.notice,
    );
  }
}

class GoogleHealthController extends AsyncNotifier<GoogleHealthState> {
  bool _refreshInFlight = false;

  @override
  Future<GoogleHealthState> build() => _load();

  Future<void> retry() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(_load);
  }

  // Background refresh: keeps the current screen on failure.
  Future<void> refresh() async {
    final current = state.asData?.value;
    if (_refreshInFlight ||
        current == null ||
        current.syncing ||
        current.disconnecting) {
      if (current == null && !state.isLoading) {
        await retry();
      }
      return;
    }
    _refreshInFlight = true;
    try {
      final loaded = await _load();
      // Coming back to the app ends any pending browser authorization
      // (completed, cancelled, or abandoned); the status tells which.
      state = AsyncData(
        loaded.copyWith(feedback: current.feedback, notice: current.notice),
      );
    } catch (_) {
      final latest = state.asData?.value;
      if (latest != null && latest.connecting) {
        state = AsyncData(latest.copyWith(connecting: false));
      }
    } finally {
      _refreshInFlight = false;
    }
  }

  // Opens Google's consent page in the system browser (never a WebView).
  // Returning to the app refreshes the status; the return link's result is
  // handled by [handleAuthorizationResult].
  Future<void> connect() async {
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    state = AsyncData(current.copyWith(connecting: true, clearNotice: true));

    GoogleHealthConnectionNotice? notice;
    var opened = false;
    try {
      final authorization = await ref
          .read(googleHealthRepositoryProvider)
          .connect();
      if (!authorization.isGoogleConsentPage) {
        notice = GoogleHealthConnectionNotice.connectFailed;
      } else {
        opened = await ref.read(googleHealthBrowserLauncherProvider)(
          authorization.url,
        );
        if (!opened) {
          notice = GoogleHealthConnectionNotice.browserUnavailable;
        }
      }
    } on GoogleHealthException catch (error) {
      if (error.kind == GoogleHealthErrorKind.alreadyConnected) {
        await _reload(notice: GoogleHealthConnectionNotice.connected);
        return;
      }
      notice = _noticeFor(
        error.kind,
        GoogleHealthConnectionNotice.connectFailed,
      );
    } catch (_) {
      notice = GoogleHealthConnectionNotice.connectFailed;
    }

    final latest = state.asData?.value ?? current;
    // While the browser is open the button stays disabled (no duplicate
    // authorization requests); it is re-enabled when the app resumes.
    state = AsyncData(latest.copyWith(connecting: opened, notice: notice));
  }

  // Handles repocare://devices/google-health?result=... The result is only a
  // hint: success is shown only when the backend status confirms it.
  Future<void> handleAuthorizationResult(
    GoogleHealthAuthorizationResult result,
  ) async {
    final GoogleHealthConnectionNotice notice = switch (result) {
      GoogleHealthAuthorizationResult.connected =>
        GoogleHealthConnectionNotice.connected,
      GoogleHealthAuthorizationResult.denied =>
        GoogleHealthConnectionNotice.denied,
      GoogleHealthAuthorizationResult.accountNotLinked =>
        GoogleHealthConnectionNotice.accountNotLinked,
      GoogleHealthAuthorizationResult.alreadyLinked =>
        GoogleHealthConnectionNotice.alreadyLinked,
      GoogleHealthAuthorizationResult.insufficientScope =>
        GoogleHealthConnectionNotice.insufficientScope,
      GoogleHealthAuthorizationResult.invalidState =>
        GoogleHealthConnectionNotice.invalidState,
      GoogleHealthAuthorizationResult.error =>
        GoogleHealthConnectionNotice.connectFailed,
    };
    await _reload(notice: notice, confirmConnected: true);
  }

  // Revokes access at Google and stops syncing. Stored health data is kept.
  Future<void> disconnect() async {
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    state = AsyncData(
      current.copyWith(
        disconnecting: true,
        clearNotice: true,
        clearFeedback: true,
      ),
    );
    try {
      final disconnectRef = ref;
      await ref.read(googleHealthRepositoryProvider).disconnect();
      if (!disconnectRef.mounted) return;
      ref.invalidate(dashboardHealthSourcesProvider);
      await _reload(notice: GoogleHealthConnectionNotice.disconnected);
    } on GoogleHealthException catch (error) {
      state = AsyncData(
        current.copyWith(
          disconnecting: false,
          notice: _noticeFor(
            error.kind,
            GoogleHealthConnectionNotice.disconnectFailed,
          ),
        ),
      );
    } catch (_) {
      state = AsyncData(
        current.copyWith(
          disconnecting: false,
          notice: GoogleHealthConnectionNotice.disconnectFailed,
        ),
      );
    }
  }

  Future<void> _reload({
    required GoogleHealthConnectionNotice notice,
    bool confirmConnected = false,
  }) async {
    try {
      final loaded = await _load();
      final linked = loaded.status.status.isLinked;
      final effective =
          confirmConnected &&
              notice == GoogleHealthConnectionNotice.connected &&
              !linked
          ? GoogleHealthConnectionNotice.connectFailed
          : notice;
      state = AsyncData(loaded.copyWith(notice: effective));
    } catch (error, stackTrace) {
      final current = state.asData?.value;
      if (current == null) {
        state = AsyncError(error, stackTrace);
        return;
      }
      state = AsyncData(
        current.copyWith(
          connecting: false,
          disconnecting: false,
          notice: notice == GoogleHealthConnectionNotice.disconnected
              ? notice
              : GoogleHealthConnectionNotice.network,
        ),
      );
    }
    ref.invalidate(googleHealthStatusProvider);
  }

  static GoogleHealthConnectionNotice _noticeFor(
    GoogleHealthErrorKind kind,
    GoogleHealthConnectionNotice fallback,
  ) {
    return switch (kind) {
      GoogleHealthErrorKind.sessionExpired =>
        GoogleHealthConnectionNotice.sessionExpired,
      GoogleHealthErrorKind.network => GoogleHealthConnectionNotice.network,
      GoogleHealthErrorKind.providerUnavailable =>
        GoogleHealthConnectionNotice.providerUnavailable,
      _ => fallback,
    };
  }

  // Manual sync. The button is disabled while running, and the result (or the
  // reason it could not run) is kept for display.
  Future<void> sync() async {
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    state = AsyncData(current.copyWith(syncing: true, clearFeedback: true));

    GoogleHealthSyncFeedback feedback;
    try {
      final result = await ref.read(googleHealthRepositoryProvider).sync();
      feedback = GoogleHealthSyncFeedback.result(result);
    } on GoogleHealthException catch (error) {
      feedback = GoogleHealthSyncFeedback.error(
        error.kind,
        retryAfter: error.retryAfter,
      );
    } catch (_) {
      feedback = const GoogleHealthSyncFeedback.error(
        GoogleHealthErrorKind.unexpected,
      );
    }

    GoogleHealthState next;
    try {
      next = await _load();
    } catch (_) {
      next = current;
    }
    state = AsyncData(next.copyWith(syncing: false, feedback: feedback));
    ref.invalidate(googleHealthStatusProvider);
  }

  Future<GoogleHealthState> _load() async {
    final repository = ref.read(googleHealthRepositoryProvider);
    final status = await repository.getStatus();
    if (!status.status.isLinked) {
      return GoogleHealthState(status: status);
    }

    final now = ref.read(googleHealthClockProvider)();
    final latest = <String, HealthLatestValue>{};
    final failed = <String>{};
    await Future.wait([
      for (final definition in googleHealthDisplayedMetrics)
        if (definition.kind != GoogleHealthMetricKind.availabilityOnly &&
            status.availabilityOf(definition.key) ==
                GoogleHealthAvailability.hasData)
          _latestValue(definition, now)
              .then((value) {
                if (value != null) {
                  latest[definition.key] = value;
                }
              })
              .catchError((Object _) {
                failed.add(definition.key);
              }),
    ]);
    return GoogleHealthState(
      status: status,
      latest: latest,
      failedValues: failed,
    );
  }

  Future<HealthLatestValue?> _latestValue(
    GoogleHealthMetricDefinition definition,
    DateTime now,
  ) async {
    final repository = ref.read(googleHealthRepositoryProvider);
    final today = DateTime(now.year, now.month, now.day);
    switch (definition.kind) {
      case GoogleHealthMetricKind.daily:
        final values = await repository.getDailyMetrics(
          definition.key,
          from: today.subtract(const Duration(days: 29)),
          to: today,
        );
        return _latestBy<DailyMetricValue>(values, (value) => value.date);
      case GoogleHealthMetricKind.hourlySamples:
        // A week of hourly buckets: the latest stored hour may be days old
        // while a backfill is still catching up.
        final summaries = await repository.getSampleSummaries(
          'heart-rate',
          from: now.subtract(const Duration(days: 7)),
          to: now,
        );
        return _latestBy<HealthSampleSummaryValue>(
          summaries,
          (value) => value.start,
        );
      case GoogleHealthMetricKind.sleepSession:
      case GoogleHealthMetricKind.exerciseSession:
        final sessions = await repository.getSessions(
          definition.kind == GoogleHealthMetricKind.sleepSession
              ? 'SLEEP'
              : 'EXERCISE',
          from: now.subtract(const Duration(days: 30)),
          to: now,
        );
        return _latestBy<HealthSessionValue>(
          sessions,
          (value) => value.startTime,
        );
      case GoogleHealthMetricKind.availabilityOnly:
        return null;
    }
  }
}

T? _latestBy<T>(List<T> values, DateTime Function(T) time) {
  T? latest;
  for (final value in values) {
    if (latest == null || time(value).isAfter(time(latest))) {
      latest = value;
    }
  }
  return latest;
}
