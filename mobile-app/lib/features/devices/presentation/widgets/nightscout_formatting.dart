import '../../../../l10n/app_localizations.dart';
import '../../data/models/nightscout_models.dart';
import '../../data/nightscout_exception.dart';
import '../../domain/device_source.dart';
import '../controllers/nightscout_controller.dart';

// A reading older than this is never presented as current.
const Duration nightscoutFreshnessLimit = Duration(minutes: 15);

// Devices-screen status for the Nightscout connection.
DeviceSourceStatus nightscoutSourceStatus(NightscoutStatus status) {
  return switch (status.state) {
    NightscoutConnectionState.notConnected => DeviceSourceStatus.notConnected,
    NightscoutConnectionState.synced => DeviceSourceStatus.synced,
    // Connected and working, but not (yet) delivering current readings.
    NightscoutConnectionState.connected ||
    NightscoutConnectionState.syncing ||
    NightscoutConnectionState.noData ||
    NightscoutConnectionState.stale ||
    NightscoutConnectionState.upstreamError => DeviceSourceStatus.connected,
    NightscoutConnectionState.authFailed =>
      DeviceSourceStatus.reconnectRequired,
    NightscoutConnectionState.disconnected => DeviceSourceStatus.disconnected,
    NightscoutConnectionState.unknown => DeviceSourceStatus.unknown,
  };
}

String nightscoutStateLabel(
  NightscoutConnectionState state,
  AppLocalizations l10n,
) {
  return switch (state) {
    NightscoutConnectionState.connected => l10n.nightscoutStateConnected,
    NightscoutConnectionState.syncing => l10n.nightscoutStateSyncing,
    NightscoutConnectionState.synced => l10n.nightscoutStateSynced,
    NightscoutConnectionState.noData => l10n.nightscoutStateNoData,
    NightscoutConnectionState.stale => l10n.nightscoutStateStale,
    NightscoutConnectionState.authFailed => l10n.nightscoutStateAuthFailed,
    NightscoutConnectionState.upstreamError =>
      l10n.nightscoutStateUpstreamError,
    NightscoutConnectionState.notConnected => l10n.deviceStatusNotConnected,
    NightscoutConnectionState.disconnected => l10n.deviceStatusDisconnected,
    NightscoutConnectionState.unknown => l10n.nightscoutStateUnknown,
  };
}

// Message for a failed request (connect, sync or disconnect).
String nightscoutErrorMessage(
  NightscoutErrorKind kind,
  AppLocalizations l10n, {
  Duration? retryAfter,
}) {
  return switch (kind) {
    NightscoutErrorKind.notAvailable => l10n.glucoseInsightsNotAvailable,
    NightscoutErrorKind.sessionExpired => l10n.nightscoutErrorSessionExpired,
    NightscoutErrorKind.validation ||
    NightscoutErrorKind.invalidRange => l10n.nightscoutErrorValidation,
    NightscoutErrorKind.invalidSiteUrl => l10n.nightscoutErrorInvalidSiteUrl,
    NightscoutErrorKind.siteNotAllowed => l10n.nightscoutErrorSiteNotAllowed,
    NightscoutErrorKind.invalidAccessKey =>
      l10n.nightscoutErrorInvalidAccessKey,
    NightscoutErrorKind.accessKeyRejected =>
      l10n.nightscoutErrorAccessKeyRejected,
    NightscoutErrorKind.accessKeyNotReadOnly =>
      l10n.nightscoutErrorAccessKeyNotReadOnly,
    NightscoutErrorKind.permissionMissing =>
      l10n.nightscoutErrorPermissionMissing,
    NightscoutErrorKind.unsupportedServer =>
      l10n.nightscoutErrorUnsupportedServer,
    NightscoutErrorKind.rateLimited => l10n.nightscoutErrorRateLimited,
    NightscoutErrorKind.upstreamUnavailable =>
      l10n.nightscoutErrorUpstreamUnavailable,
    NightscoutErrorKind.temporarilyUnavailable =>
      l10n.nightscoutErrorTemporarilyUnavailable,
    NightscoutErrorKind.notConnected => l10n.nightscoutErrorNotConnected,
    NightscoutErrorKind.authFailed => l10n.nightscoutErrorAuthFailed,
    NightscoutErrorKind.syncInProgress => l10n.nightscoutErrorSyncInProgress,
    NightscoutErrorKind.syncInterrupted => l10n.nightscoutErrorSyncInterrupted,
    NightscoutErrorKind.throttled =>
      retryAfter == null || retryAfter.inSeconds <= 0
          ? l10n.nightscoutSyncThrottledShort
          : l10n.nightscoutSyncThrottled(retryAfter.inSeconds),
    NightscoutErrorKind.network => l10n.nightscoutErrorNetwork,
    NightscoutErrorKind.unexpected => l10n.nightscoutErrorUnexpected,
  };
}

String nightscoutSyncFeedbackMessage(
  NightscoutSyncFeedback feedback,
  AppLocalizations l10n,
) {
  final error = feedback.error;
  if (error != null) {
    return nightscoutErrorMessage(error, l10n, retryAfter: feedback.retryAfter);
  }
  return switch (feedback.result) {
    NightscoutSyncResultKind.success => l10n.nightscoutSyncDone,
    NightscoutSyncResultKind.noNewData => l10n.nightscoutSyncNoNewData,
    NightscoutSyncResultKind.partial => l10n.nightscoutSyncPartial,
    NightscoutSyncResultKind.failedAuth => l10n.nightscoutErrorAuthFailed,
    NightscoutSyncResultKind.failedRateLimited =>
      l10n.nightscoutErrorRateLimited,
    NightscoutSyncResultKind.failedUpstream =>
      l10n.nightscoutErrorUpstreamUnavailable,
    NightscoutSyncResultKind.failedStorage ||
    NightscoutSyncResultKind.unknown ||
    null => l10n.nightscoutSyncFailed,
  };
}

bool nightscoutSyncFeedbackIsWarning(NightscoutSyncFeedback feedback) {
  return switch (feedback.result) {
    NightscoutSyncResultKind.success ||
    NightscoutSyncResultKind.noNewData => false,
    _ => true,
  };
}

String nightscoutNoticeMessage(NightscoutNotice notice, AppLocalizations l10n) {
  return switch (notice) {
    NightscoutNotice.connected => l10n.nightscoutConnectedNotice,
    NightscoutNotice.disconnected => l10n.nightscoutDisconnectedNotice,
    NightscoutNotice.disconnectFailed => l10n.nightscoutDisconnectFailed,
  };
}

// How long ago a reading was measured. A reading time in the future (clock
// difference) is treated as "less than a minute ago", never as negative.
String nightscoutAgeLabel(Duration age, AppLocalizations l10n) {
  final safe = age.isNegative ? Duration.zero : age;
  if (safe.inMinutes < 60) {
    return l10n.nightscoutAgeMinutes(safe.inMinutes);
  }
  if (safe.inHours < 48) {
    return l10n.nightscoutAgeHours(safe.inHours);
  }
  return l10n.nightscoutAgeDays(safe.inDays);
}

// True when the latest reading may be presented as current: the backend does
// not call it stale and it is at most 15 minutes old by the app's clock.
bool nightscoutReadingIsCurrent(
  NightscoutStatus status,
  NightscoutLatestReading reading,
  DateTime now,
) {
  if (status.state == NightscoutConnectionState.stale) {
    return false;
  }
  final age = now.toUtc().difference(reading.recordedAt);
  return age <= nightscoutFreshnessLimit;
}
