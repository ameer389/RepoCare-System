import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../l10n/app_localizations.dart';
import '../../data/medtronic_exception.dart';
import '../../data/models/medtronic_models.dart';
import '../../domain/device_source.dart';
import '../controllers/medtronic_controller.dart';

// Devices-screen status for the Medtronic connection.
DeviceSourceStatus medtronicSourceStatus(MedtronicStatus status) {
  return switch (status.status) {
    MedtronicConnectionStatus.connected => DeviceSourceStatus.connected,
    MedtronicConnectionStatus.needsReauth =>
      DeviceSourceStatus.reconnectRequired,
    MedtronicConnectionStatus.disconnected => DeviceSourceStatus.disconnected,
    MedtronicConnectionStatus.notConnected => DeviceSourceStatus.notConnected,
    MedtronicConnectionStatus.unknown => DeviceSourceStatus.unknown,
  };
}

// Unit shown next to a glucose value, as on the report screens; always laid
// out left to right with its number (`BidiValueUnit`, `bidiValueUnit`).
const String glucoseUnit = 'mg/dL';

// Whole mg/dL as reported (CareLink values are integers; never rounded up).
String formatMgDl(double value, String localeName) {
  return intl.NumberFormat.decimalPattern(
    localeName,
  ).format(value == value.roundToDouble() ? value.toInt() : value);
}

String formatPercent(double value, String localeName) {
  return intl.NumberFormat('#0.#', localeName).format(value);
}

// Local wall-clock time of an instant, with the date when it is not today.
String formatReadingTime(DateTime instant, DateTime now, String localeName) {
  final local = instant.toLocal();
  final today = now.toLocal();
  final sameDay =
      local.year == today.year &&
      local.month == today.month &&
      local.day == today.day;
  final time = intl.DateFormat.jm(localeName).format(local);
  return sameDay
      ? time
      : '${intl.DateFormat.MMMd(localeName).format(local)}, $time';
}

String formatAxisTime(DateTime instant, String localeName) {
  return intl.DateFormat.jm(localeName).format(instant.toLocal());
}

String formatAge(int minutes, AppLocalizations l10n) {
  if (minutes < 60) {
    return l10n.relativeMinutesAgo(minutes);
  }
  return l10n.relativeHoursAgo(minutes ~/ 60);
}

// CareLink's reported direction: icon, readable label and screen-reader text.
IconData trendIcon(GlucoseTrend trend) {
  return switch (trend) {
    GlucoseTrend.tripleUp ||
    GlucoseTrend.doubleUp => Icons.keyboard_double_arrow_up_rounded,
    GlucoseTrend.singleUp => Icons.arrow_upward_rounded,
    GlucoseTrend.fortyFiveUp => Icons.north_east_rounded,
    GlucoseTrend.flat => Icons.arrow_forward_rounded,
    GlucoseTrend.fortyFiveDown => Icons.south_east_rounded,
    GlucoseTrend.singleDown => Icons.arrow_downward_rounded,
    GlucoseTrend.doubleDown ||
    GlucoseTrend.tripleDown => Icons.keyboard_double_arrow_down_rounded,
  };
}

String trendLabel(GlucoseTrend trend, AppLocalizations l10n) {
  return switch (trend) {
    GlucoseTrend.tripleUp ||
    GlucoseTrend.doubleUp => l10n.medtronicTrendRisingFast,
    GlucoseTrend.singleUp => l10n.medtronicTrendRising,
    GlucoseTrend.fortyFiveUp => l10n.medtronicTrendRisingSlowly,
    GlucoseTrend.flat => l10n.medtronicTrendSteady,
    GlucoseTrend.fortyFiveDown => l10n.medtronicTrendFallingSlowly,
    GlucoseTrend.singleDown => l10n.medtronicTrendFalling,
    GlucoseTrend.doubleDown ||
    GlucoseTrend.tripleDown => l10n.medtronicTrendFallingFast,
  };
}

String medtronicNoticeMessage(MedtronicNotice notice, AppLocalizations l10n) {
  return switch (notice) {
    MedtronicNotice.signInStarted => l10n.medtronicSignInStarted,
    MedtronicNotice.connected => l10n.medtronicConnectedNotice,
    MedtronicNotice.connectFailed => l10n.medtronicConnectFailed,
    MedtronicNotice.browserUnavailable => l10n.medtronicBrowserUnavailable,
    MedtronicNotice.sessionExpired => l10n.medtronicSessionExpired,
    MedtronicNotice.network => l10n.medtronicNetworkError,
    MedtronicNotice.disconnected => l10n.medtronicDisconnectedNotice,
    MedtronicNotice.disconnectFailed => l10n.medtronicDisconnectFailed,
    MedtronicNotice.accountChanged => l10n.medtronicAccountChanged,
    MedtronicNotice.signInNotCompleted => l10n.medtronicSignInNotCompleted,
  };
}

// Positive outcomes are shown neutrally; everything else as a warning.
bool medtronicNoticeIsPositive(MedtronicNotice notice) {
  return notice == MedtronicNotice.connected ||
      notice == MedtronicNotice.disconnected ||
      notice == MedtronicNotice.signInStarted;
}

String medtronicSyncFeedbackMessage(
  MedtronicSyncFeedback feedback,
  AppLocalizations l10n,
) {
  final result = feedback.result;
  if (result != null) {
    return switch (result.result) {
      'SUCCESS' => l10n.medtronicSyncSuccess(result.added + result.updated),
      'NO_NEW_DATA' => l10n.medtronicSyncNoNewData,
      'NO_DATA' => l10n.medtronicSyncNoData,
      'UPSTREAM_STALE' => l10n.medtronicSyncUpstreamStale,
      _ => l10n.medtronicSyncFailed,
    };
  }
  final retryAfter = feedback.retryAfter;
  return switch (feedback.error) {
    MedtronicErrorKind.throttled =>
      retryAfter == null
          ? l10n.medtronicSyncThrottledShort
          : l10n.medtronicSyncThrottled(retryAfter.inSeconds.clamp(1, 3600)),
    MedtronicErrorKind.syncInProgress => l10n.medtronicSyncInProgress,
    MedtronicErrorKind.syncSuperseded => l10n.medtronicSyncSuperseded,
    MedtronicErrorKind.needsReauth => l10n.medtronicReconnectNotice,
    MedtronicErrorKind.sessionExpired => l10n.medtronicSessionExpired,
    MedtronicErrorKind.accountMismatch => l10n.medtronicAccountChanged,
    MedtronicErrorKind.network ||
    MedtronicErrorKind.timeout => l10n.medtronicNetworkError,
    MedtronicErrorKind.providerUnavailable =>
      l10n.medtronicSyncProviderUnavailable,
    _ => l10n.medtronicSyncFailed,
  };
}

// The sync outcome is informational, not an error, for these results.
bool medtronicSyncFeedbackIsPositive(MedtronicSyncFeedback feedback) {
  final result = feedback.result?.result;
  return result == 'SUCCESS' || result == 'NO_NEW_DATA';
}
