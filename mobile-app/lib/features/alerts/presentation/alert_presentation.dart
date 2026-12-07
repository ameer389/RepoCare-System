import 'package:flutter/material.dart';

import '../../../core/routing/app_router.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/widgets/app_status_chip.dart';
import '../../../l10n/app_localizations.dart';
import '../../trends/presentation/trend_presentation.dart';
import '../data/models/alert_response.dart';

// Presentation-only mapping of backend alerts. Nothing here decides how
// serious an alert is: severity, reason and source all come from the
// backend. This file only picks an icon, colours, localized fallback copy
// and the screen an alert opens.

/// Backend reason codes the alerts screen knows.
abstract final class AlertReasonCodes {
  static const abnormalBiomarker = 'ABNORMAL_BIOMARKER';
  static const reportProcessingFailed = 'REPORT_PROCESSING_FAILED';
  static const reportUnsupported = 'REPORT_UNSUPPORTED';
  static const profileIncomplete = 'PROFILE_INCOMPLETE';
  static const deviceLowBattery = 'DEVICE_LOW_BATTERY';
  static const deviceDisconnected = 'DEVICE_DISCONNECTED';
  static const sensorSyncStale = 'SENSOR_SYNC_STALE';
  static const mealHighRisk = 'MEAL_HIGH_RISK';
}

/// Icon, colours, localized copy and target of one alert row.
@immutable
class AlertPresentation {
  const AlertPresentation({
    required this.icon,
    required this.color,
    required this.tint,
    required this.title,
    required this.message,
    required this.actionLabel,
    required this.route,
  });

  final IconData icon;

  /// Icon colour of the row's tile.
  final Color color;

  /// Background of the row's tile.
  final Color tint;

  /// What the row shows as its title: the backend title when it is in the UI
  /// language, otherwise the localized title of the reason.
  final String title;

  /// The backend message when it is in the UI language, otherwise the
  /// localized message of the reason; null when neither exists.
  final String? message;

  /// Label of the row's action ("View report"); null when there is no
  /// target to open.
  final String? actionLabel;

  /// Route the row opens; null when the alert has nowhere to go.
  final String? route;
}

/// Tone of a backend severity: `HIGH` → high (red), `MEDIUM` → low (amber),
/// `LOW` and unknown → neutral.
AppStatusTone alertSeverityTone(AlertSeverity severity) {
  return switch (severity) {
    AlertSeverity.high => AppStatusTone.high,
    AlertSeverity.medium => AppStatusTone.low,
    AlertSeverity.low || AlertSeverity.unknown => AppStatusTone.neutral,
  };
}

/// Plain-word severity label ("Important" / "Medium" / "Info"); null for an
/// unknown severity, which shows no chip.
String? alertSeverityLabel(AlertSeverity severity, AppLocalizations l10n) {
  return switch (severity) {
    AlertSeverity.high => l10n.alertSeverityHigh,
    AlertSeverity.medium => l10n.medium,
    AlertSeverity.low => l10n.alertSeverityLow,
    AlertSeverity.unknown => null,
  };
}

/// Whether the alert is an unsupported-report notice, shown with a neutral
/// "Unsupported" badge instead of a severity chip.
bool alertIsUnsupportedReport(AlertResponse alert) {
  return _reason(alert) == AlertReasonCodes.reportUnsupported &&
      alert.sourceType == AlertSourceType.medicalReport;
}

/// The route an alert opens, by reason:
/// report reasons (and unknown reasons) → the source report, when there is
/// one; profile → edit profile; device reasons → devices; meal → the source
/// meal, when there is one. Null when there is nothing to open.
String? alertRoute(AlertResponse alert) {
  final reportId = alert.navigableReportId;
  switch (_reason(alert)) {
    case AlertReasonCodes.profileIncomplete:
      return AppRoutes.profileEdit;
    case AlertReasonCodes.deviceLowBattery ||
        AlertReasonCodes.deviceDisconnected ||
        AlertReasonCodes.sensorSyncStale:
      return AppRoutes.devices;
    case AlertReasonCodes.mealHighRisk:
      final mealId = alert.sourceId?.trim();
      if (alert.sourceType != AlertSourceType.mealAnalysis ||
          mealId == null ||
          mealId.isEmpty) {
        return null;
      }
      return AppRoutes.mealDetails(mealId);
    default:
      return reportId == null ? null : AppRoutes.reportDetails(reportId);
  }
}

/// Everything the alert row needs, with backend text hidden when it is not
/// in the UI language ([backendTextMatchesLocale]).
AlertPresentation alertPresentation(
  AlertResponse alert,
  AppLocalizations l10n,
) {
  final severity = AppStatusColors.of(alertSeverityTone(alert.severity));
  final route = alertRoute(alert);

  final (
    IconData icon,
    Color color,
    Color tint,
    String title,
    String? message,
    String action,
  ) = switch (_reason(alert)) {
    AlertReasonCodes.abnormalBiomarker => (
      Icons.warning_amber_rounded,
      severity.text,
      severity.tint,
      l10n.alertAbnormalTitle,
      l10n.alertAbnormalMessage,
      l10n.viewReport,
    ),
    AlertReasonCodes.reportProcessingFailed => (
      Icons.error_outline_rounded,
      AppColors.highText,
      AppColors.highTint,
      l10n.alertReportFailedTitle,
      l10n.alertReportFailedMessage,
      l10n.viewReport,
    ),
    AlertReasonCodes.reportUnsupported => (
      Icons.info_outline_rounded,
      AppColors.textSecondary,
      AppColors.neutralTint,
      l10n.alertUnsupportedTitle,
      l10n.alertUnsupportedMessage,
      l10n.viewReport,
    ),
    AlertReasonCodes.profileIncomplete => (
      Icons.person_outline_rounded,
      AppColors.brand,
      AppColors.brandTint,
      l10n.alertProfileTitle,
      l10n.alertProfileMessage,
      l10n.heartScoreCompleteProfileAction,
    ),
    AlertReasonCodes.deviceLowBattery => (
      Icons.battery_alert_rounded,
      AppColors.lowText,
      AppColors.lowTint,
      l10n.alertBatteryTitle,
      l10n.alertBatteryMessage,
      l10n.devices,
    ),
    AlertReasonCodes.deviceDisconnected || AlertReasonCodes.sensorSyncStale => (
      Icons.link_off_rounded,
      AppColors.textSecondary,
      AppColors.neutralTint,
      l10n.alertNoReadingsTitle,
      l10n.alertNoReadingsMessage,
      l10n.devices,
    ),
    AlertReasonCodes.mealHighRisk => (
      Icons.restaurant_rounded,
      AppColors.lowText,
      AppColors.lowTint,
      l10n.alertMealTitle,
      l10n.alertMealMessage,
      l10n.alertActionViewMeal,
    ),
    _ => (
      Icons.notifications_none_rounded,
      AppColors.textSecondary,
      AppColors.neutralTint,
      l10n.alertGenericTitle,
      null,
      l10n.viewReport,
    ),
  };

  return AlertPresentation(
    icon: icon,
    color: color,
    tint: tint,
    title: _backendOr(alert.title, title, l10n),
    message: _backendOrNull(alert.message, message, l10n),
    actionLabel: route == null ? null : action,
    route: route,
  );
}

String _reason(AlertResponse alert) => alert.reasonCode.trim().toUpperCase();

String _backendOr(String backend, String fallback, AppLocalizations l10n) {
  return _backendOrNull(backend, fallback, l10n) ?? fallback;
}

String? _backendOrNull(
  String backend,
  String? fallback,
  AppLocalizations l10n,
) {
  final text = backend.trim();
  if (text.isNotEmpty && backendTextMatchesLocale(text, l10n.localeName)) {
    return text;
  }
  return fallback;
}
