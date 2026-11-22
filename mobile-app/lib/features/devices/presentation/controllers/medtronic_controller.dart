import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/medtronic_exception.dart';
import '../../data/models/medtronic_models.dart';
import '../providers/medtronic_providers.dart';

// Outcome of the last manual sync, shown under the sync button.
class MedtronicSyncFeedback {
  const MedtronicSyncFeedback.result(MedtronicSyncResult this.result)
    : error = null,
      retryAfter = null;

  const MedtronicSyncFeedback.error(
    MedtronicErrorKind this.error, {
    this.retryAfter,
  }) : result = null;

  final MedtronicSyncResult? result;
  final MedtronicErrorKind? error;
  final Duration? retryAfter;
}

// Outcome of connecting or disconnecting, shown on the Medtronic screen.
enum MedtronicNotice {
  // The Medtronic sign-in page was opened. This is NOT a connection: only the
  // backend status can confirm one.
  signInStarted,
  connected,
  connectFailed,
  browserUnavailable,
  sessionExpired,
  network,
  disconnected,
  disconnectFailed,
  // The request was refused because the signed-in account changed while it
  // was being sent; nothing was done.
  accountChanged,
}

class MedtronicState {
  const MedtronicState({
    required this.status,
    this.latest,
    this.latestFailed = false,
    this.history,
    this.period = medtronicDefaultPeriod,
    this.historyLoading = false,
    this.historyFailed = false,
    this.syncing = false,
    this.feedback,
    this.connecting = false,
    this.disconnecting = false,
    this.notice,
  });

  final MedtronicStatus status;
  final LatestGlucose? latest;
  final bool latestFailed;
  final GlucoseHistory? history;
  final GlucosePeriod period;
  final bool historyLoading;
  final bool historyFailed;
  final bool syncing;
  final MedtronicSyncFeedback? feedback;
  // True from the Connect tap until the app is back from the browser.
  final bool connecting;
  final bool disconnecting;
  final MedtronicNotice? notice;

  bool get busy => syncing || connecting || disconnecting;

  MedtronicState copyWith({
    MedtronicStatus? status,
    LatestGlucose? latest,
    bool? latestFailed,
    GlucoseHistory? history,
    GlucosePeriod? period,
    bool? historyLoading,
    bool? historyFailed,
    bool? syncing,
    MedtronicSyncFeedback? feedback,
    bool clearFeedback = false,
    bool? connecting,
    bool? disconnecting,
    MedtronicNotice? notice,
    bool clearNotice = false,
  }) {
    return MedtronicState(
      status: status ?? this.status,
      latest: latest ?? this.latest,
      latestFailed: latestFailed ?? this.latestFailed,
      history: history ?? this.history,
      period: period ?? this.period,
      historyLoading: historyLoading ?? this.historyLoading,
      historyFailed: historyFailed ?? this.historyFailed,
      syncing: syncing ?? this.syncing,
      feedback: clearFeedback ? null : feedback ?? this.feedback,
      connecting: connecting ?? this.connecting,
      disconnecting: disconnecting ?? this.disconnecting,
      notice: clearNotice ? null : notice ?? this.notice,
    );
  }
}

// Medtronic screen state. Synchronization is owned by the backend scheduler;
// the app only reads, and offers an optional manual sync.
//
// Cross-user safety: there is one controller per uid ([account]). Another
// account gets its own, empty instance, and this one is disposed once the
// screen stops watching it, so its readings never reach another user. Until
// then, every response is applied only while [account] is still the signed-in
// user; anything arriving after a sign-out or account switch is discarded.
class MedtronicController extends AsyncNotifier<MedtronicState> {
  MedtronicController(this.account);

  // The uid this state belongs to; null when signed out.
  final String? account;

  bool _refreshInFlight = false;

  @override
  Future<MedtronicState> build() async {
    if (!_stillFor(account)) {
      throw const MedtronicException(MedtronicErrorKind.sessionExpired);
    }
    return _load(medtronicDefaultPeriod);
  }

  String? get _uid => account;

  // True while this instance is alive and [uid] is still the signed-in user.
  // Every action checks it before anything else: requests carry the CURRENT
  // user's token, so a stale instance (e.g. a disconnect dialog confirmed
  // after an account switch) must never act for whoever is signed in now.
  bool _stillFor(String? uid) =>
      uid != null && ref.mounted && ref.read(medtronicAccountProvider) == uid;

  void _invalidateHubStatus() {
    if (ref.mounted) {
      ref.invalidate(medtronicStatusProvider);
    }
  }

  Future<void> retry() async {
    final uid = _uid;
    if (!_stillFor(uid)) {
      return;
    }
    state = const AsyncLoading();
    final period = medtronicDefaultPeriod;
    final next = await AsyncValue.guard(() => _load(period));
    if (_stillFor(uid)) {
      state = next;
    }
  }

  // Background refresh (pull-to-refresh, app resumed): keeps the current screen
  // on failure. Coming back from the browser ends a pending sign-in; the
  // backend status tells whether it completed.
  Future<void> refresh() async {
    final uid = _uid;
    // Checked first: a disposed instance must not even read its state.
    if (!_stillFor(uid)) {
      return;
    }
    final current = state.asData?.value;
    if (_refreshInFlight || current == null || current.syncing ||
        current.disconnecting) {
      if (current == null && !state.isLoading) {
        await retry();
      }
      return;
    }
    _refreshInFlight = true;
    try {
      final loaded = await _load(current.period);
      if (!_stillFor(uid)) {
        return;
      }
      final nowLinked = loaded.status.status == MedtronicConnectionStatus.connected;
      final notice = current.connecting && nowLinked
          ? MedtronicNotice.connected
          : current.notice;
      state = AsyncData(loaded.copyWith(feedback: current.feedback, notice: notice));
    } catch (_) {
      final latest = _stillFor(uid) ? state.asData?.value : null;
      if (latest != null && latest.connecting) {
        state = AsyncData(latest.copyWith(connecting: false));
      }
    } finally {
      _refreshInFlight = false;
    }
    _invalidateHubStatus();
  }

  // Loads [period]; for the period already shown it reloads only when its
  // history is missing (the retry after a failed load).
  Future<void> selectPeriod(GlucosePeriod period) async {
    final uid = _uid;
    // Checked first: a disposed instance must not even read its state.
    if (!_stillFor(uid)) {
      return;
    }
    final current = state.asData?.value;
    if (current == null ||
        (current.period == period &&
            (current.historyLoading || current.history != null))) {
      return;
    }
    state = AsyncData(
      current.copyWith(period: period, historyLoading: true, historyFailed: false),
    );
    GlucoseHistory? history;
    var failed = false;
    try {
      history = await ref.read(medtronicRepositoryProvider).getGlucoseHistory(uid!, period);
    } catch (_) {
      failed = true;
    }
    // Drop the answer if the user moved on (other account, other period).
    if (!_stillFor(uid)) {
      return;
    }
    final latest = state.asData?.value;
    if (latest == null || latest.period != period) {
      return;
    }
    state = AsyncData(
      MedtronicState(
        status: latest.status,
        latest: latest.latest,
        latestFailed: latest.latestFailed,
        // A failed load never keeps another period's readings on screen.
        history: failed ? null : history,
        period: period,
        historyFailed: failed,
        syncing: latest.syncing,
        feedback: latest.feedback,
        connecting: latest.connecting,
        disconnecting: latest.disconnecting,
        notice: latest.notice,
      ),
    );
  }

  // Starts the Medtronic sign-in for [careLinkUsername] and opens Medtronic's
  // own page in the system browser. No password is ever asked for or sent.
  // The connection exists only once the backend reports CONNECTED.
  Future<void> connect(String careLinkUsername) async {
    final uid = _uid;
    // Checked first: a disposed instance must not even read its state.
    if (!_stillFor(uid)) {
      return;
    }
    final current = state.asData?.value;
    final username = careLinkUsername.trim();
    if (current == null || current.busy || !isValidCareLinkUsername(username)) {
      return;
    }
    state = AsyncData(current.copyWith(connecting: true, clearNotice: true));

    MedtronicNotice notice;
    var opened = false;
    try {
      final authorization = await ref
          .read(medtronicRepositoryProvider)
          .connect(uid!, username);
      if (!authorization.isMedtronicSignInPage) {
        notice = MedtronicNotice.connectFailed;
      } else {
        opened = await ref.read(medtronicBrowserLauncherProvider)(
          authorization.url,
        );
        notice = opened
            ? MedtronicNotice.signInStarted
            : MedtronicNotice.browserUnavailable;
      }
    } on MedtronicException catch (error) {
      notice = _noticeFor(error.kind, MedtronicNotice.connectFailed);
    } catch (_) {
      notice = MedtronicNotice.connectFailed;
    }
    if (!_stillFor(uid)) {
      return;
    }
    final latest = state.asData?.value ?? current;
    // While the browser is open, Connect stays disabled (no duplicate
    // sign-ins); it is re-enabled when the app resumes.
    state = AsyncData(latest.copyWith(connecting: opened, notice: notice));
  }

  // Stops access. Stored glucose history stays readable.
  Future<void> disconnect() async {
    final uid = _uid;
    // Checked first: a disposed instance must not even read its state.
    if (!_stillFor(uid)) {
      return;
    }
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    state = AsyncData(
      current.copyWith(disconnecting: true, clearNotice: true, clearFeedback: true),
    );
    try {
      await ref.read(medtronicRepositoryProvider).disconnect(uid!);
      if (!_stillFor(uid)) {
        return;
      }
      await _reload(uid, notice: MedtronicNotice.disconnected);
    } on MedtronicException catch (error) {
      if (_stillFor(uid)) {
        state = AsyncData(
          current.copyWith(
            disconnecting: false,
            notice: _noticeFor(error.kind, MedtronicNotice.disconnectFailed),
          ),
        );
      }
    } catch (_) {
      if (_stillFor(uid)) {
        state = AsyncData(
          current.copyWith(
            disconnecting: false,
            notice: MedtronicNotice.disconnectFailed,
          ),
        );
      }
    }
  }

  // Optional manual sync. The backend syncs automatically; this only asks for
  // an earlier one. 429 (too soon) and 409 (already running) are reported.
  Future<void> sync() async {
    final uid = _uid;
    // Checked first: a disposed instance must not even read its state.
    if (!_stillFor(uid)) {
      return;
    }
    final current = state.asData?.value;
    if (current == null || current.busy) {
      return;
    }
    state = AsyncData(current.copyWith(syncing: true, clearFeedback: true));

    MedtronicSyncFeedback feedback;
    try {
      final result = await ref.read(medtronicRepositoryProvider).sync(uid!);
      feedback = MedtronicSyncFeedback.result(result);
    } on MedtronicException catch (error) {
      feedback = MedtronicSyncFeedback.error(
        error.kind,
        retryAfter: error.retryAfter,
      );
    } catch (_) {
      feedback = const MedtronicSyncFeedback.error(MedtronicErrorKind.unexpected);
    }
    if (!_stillFor(uid)) {
      return;
    }

    MedtronicState next;
    try {
      next = await _load(current.period);
    } catch (_) {
      next = current;
    }
    if (!_stillFor(uid)) {
      return;
    }
    state = AsyncData(next.copyWith(syncing: false, feedback: feedback));
    _invalidateHubStatus();
  }

  Future<void> _reload(String? uid, {required MedtronicNotice notice}) async {
    final period = state.asData?.value.period ?? medtronicDefaultPeriod;
    try {
      final loaded = await _load(period);
      if (_stillFor(uid)) {
        state = AsyncData(loaded.copyWith(notice: notice));
      }
    } catch (error, stackTrace) {
      if (!_stillFor(uid)) {
        return;
      }
      final current = state.asData?.value;
      state = current == null
          ? AsyncError(error, stackTrace)
          : AsyncData(
              current.copyWith(
                connecting: false,
                disconnecting: false,
                notice: notice == MedtronicNotice.disconnected
                    ? notice
                    : MedtronicNotice.network,
              ),
            );
    }
    _invalidateHubStatus();
  }

  // Status first; latest reading and history only for an account that has (or
  // had) a Medtronic link. A failed reading load is shown as such, never as an
  // empty or zero value.
  Future<MedtronicState> _load(GlucosePeriod period) async {
    final uid = account;
    if (uid == null) {
      throw const MedtronicException(MedtronicErrorKind.sessionExpired);
    }
    final repository = ref.read(medtronicRepositoryProvider);
    final status = await repository.getStatus(uid);
    // No glucose request is sent once the account has changed.
    if (!_stillFor(account)) {
      throw const MedtronicException(MedtronicErrorKind.sessionExpired);
    }
    if (!status.status.hasHistory) {
      return MedtronicState(status: status, period: period);
    }
    LatestGlucose? latest;
    GlucoseHistory? history;
    var latestFailed = false;
    var historyFailed = false;
    await Future.wait([
      repository
          .getLatestGlucose(uid)
          .then((value) => latest = value)
          .catchError((Object _) {
            latestFailed = true;
            return const LatestGlucose(stale: true);
          }),
      repository
          .getGlucoseHistory(uid, period)
          .then<GlucoseHistory?>((value) => history = value)
          .catchError((Object _) {
            historyFailed = true;
            return null;
          }),
    ]);
    return MedtronicState(
      status: status,
      latest: latestFailed ? null : latest,
      latestFailed: latestFailed,
      history: history,
      period: period,
      historyFailed: historyFailed,
    );
  }

  static MedtronicNotice _noticeFor(MedtronicErrorKind kind, MedtronicNotice fallback) {
    return switch (kind) {
      MedtronicErrorKind.sessionExpired => MedtronicNotice.sessionExpired,
      MedtronicErrorKind.accountMismatch => MedtronicNotice.accountChanged,
      MedtronicErrorKind.network || MedtronicErrorKind.timeout =>
        MedtronicNotice.network,
      _ => fallback,
    };
  }
}

// Same rule as the backend: 1–254 characters, no control characters.
bool isValidCareLinkUsername(String username) {
  final trimmed = username.trim();
  return trimmed.isNotEmpty &&
      trimmed.length <= 254 &&
      !RegExp(r'[\u0000-\u001F\u007F]').hasMatch(trimmed);
}
