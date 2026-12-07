import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/google_health_models.dart';
import '../../domain/google_health_metrics.dart';
import '../controllers/google_health_controller.dart';

// Display text for a metric's latest value: big value, unit, and when it was
// measured. Values are never invented: missing data has no display value.
typedef GoogleHealthDisplayValue = ({
  String value,
  String? unit,
  String caption,
});

String googleHealthMetricLabel(String key, AppLocalizations l10n) {
  return switch (key) {
    'steps' => l10n.googleHealthMetricSteps,
    'distance' => l10n.googleHealthMetricDistance,
    'active_zone_minutes' => l10n.googleHealthMetricActiveZoneMinutes,
    'active_minutes' => l10n.googleHealthMetricActiveMinutes,
    'total_calories' => l10n.googleHealthMetricTotalCalories,
    'active_calories' => l10n.googleHealthMetricActiveCalories,
    'floors' => l10n.googleHealthMetricFloors,
    'elevation_gain' => l10n.googleHealthMetricElevationGain,
    'exercise_sessions' => l10n.googleHealthMetricExercise,
    'heart_rate_samples' => l10n.googleHealthMetricHeartRate,
    'resting_heart_rate' => l10n.googleHealthMetricRestingHeartRate,
    'hrv' => l10n.googleHealthMetricHrv,
    'spo2' => l10n.googleHealthMetricSpo2,
    'respiratory_rate' => l10n.googleHealthMetricRespiratoryRate,
    'vo2_max' => l10n.googleHealthMetricVo2Max,
    'sleep_sessions' => l10n.googleHealthMetricSleep,
    'sleep_temperature' => l10n.googleHealthMetricSleepTemperature,
    'weight' => l10n.googleHealthMetricWeight,
    'body_fat' => l10n.googleHealthMetricBodyFat,
    'height' => l10n.googleHealthMetricHeight,
    'core_temperature_samples' => l10n.googleHealthMetricCoreTemperature,
    'glucose_samples' => l10n.googleHealthMetricGlucose,
    _ => key,
  };
}

IconData googleHealthMetricIcon(String key) {
  return switch (key) {
    'steps' => Icons.directions_walk_rounded,
    'distance' => Icons.route_rounded,
    'active_zone_minutes' || 'active_minutes' => Icons.bolt_rounded,
    'total_calories' ||
    'active_calories' => Icons.local_fire_department_outlined,
    'floors' || 'elevation_gain' => Icons.stairs_outlined,
    'exercise_sessions' => Icons.fitness_center_rounded,
    'heart_rate_samples' ||
    'resting_heart_rate' => Icons.favorite_border_rounded,
    'hrv' => Icons.monitor_heart_outlined,
    'spo2' => Icons.air_rounded,
    'respiratory_rate' => Icons.waves_rounded,
    'vo2_max' => Icons.speed_rounded,
    'sleep_sessions' => Icons.bedtime_outlined,
    'sleep_temperature' ||
    'core_temperature_samples' => Icons.thermostat_rounded,
    'weight' || 'body_fat' => Icons.monitor_weight_outlined,
    'height' => Icons.height_rounded,
    'glucose_samples' => Icons.water_drop_outlined,
    _ => Icons.insights_rounded,
  };
}

// Vital colour of a metric's icon: heart in red, oxygen in violet,
// temperatures in amber; other metrics use their group's colour (activity
// green, sleep brand blue, body violet).
Color googleHealthMetricColor(GoogleHealthMetricDefinition definition) {
  return switch (definition.key) {
    'heart_rate_samples' ||
    'resting_heart_rate' ||
    'hrv' => AppColors.heartRate,
    'spo2' => AppColors.spo2,
    'sleep_temperature' || 'core_temperature_samples' => AppColors.temperature,
    _ => switch (definition.group) {
      GoogleHealthMetricGroup.activity => AppColors.normal,
      GoogleHealthMetricGroup.heart => AppColors.heartRate,
      GoogleHealthMetricGroup.sleep => AppColors.brand,
      GoogleHealthMetricGroup.body => AppColors.fluctuating,
    },
  };
}

GoogleHealthDisplayValue googleHealthDisplayValue(
  String key,
  HealthLatestValue latest,
  AppLocalizations l10n,
  DateTime now,
) {
  final locale = l10n.localeName;
  return switch (latest) {
    DailyMetricValue(:final value, :final date) => (
      value: _formatDaily(key, value, locale),
      unit: _dailyUnit(key, l10n),
      caption: googleHealthDayLabel(date, now, l10n),
    ),
    HealthSampleSummaryValue(:final average, :final start) => (
      value: _number(average, locale, 0),
      unit: l10n.beatsPerMinute,
      caption:
          '${l10n.googleHealthHourlyAverage} · '
          '${_dayAtTime(start.toLocal(), now, l10n)}',
    ),
    HealthSessionValue(:final minutes, :final startTime) => (
      value: googleHealthDuration(minutes, l10n),
      unit: null,
      caption: googleHealthDayLabel(startTime.toLocal(), now, l10n),
    ),
  };
}

String googleHealthDuration(double minutes, AppLocalizations l10n) {
  final total = minutes.round();
  if (total < 60) {
    return l10n.googleHealthDurationMinutes(total);
  }
  return l10n.googleHealthDuration(total ~/ 60, total % 60);
}

// Today / Yesterday / a short date, in the app language.
String googleHealthDayLabel(
  DateTime date,
  DateTime now,
  AppLocalizations l10n,
) {
  final day = DateTime(date.year, date.month, date.day);
  final today = DateTime(now.year, now.month, now.day);
  final difference = today.difference(day).inDays;
  if (difference == 0) {
    return l10n.googleHealthToday;
  }
  if (difference == 1) {
    return l10n.googleHealthYesterday;
  }
  return intl.DateFormat.MMMd(l10n.localeName).format(day);
}

String _dayAtTime(DateTime time, DateTime now, AppLocalizations l10n) {
  return l10n.googleHealthDayAtTime(
    googleHealthDayLabel(time, now, l10n),
    intl.DateFormat.jm(l10n.localeName).format(time),
  );
}

String googleHealthAvailabilityLabel(
  GoogleHealthAvailability availability,
  AppLocalizations l10n,
) {
  return switch (availability) {
    GoogleHealthAvailability.hasData => l10n.deviceStatusSynced,
    GoogleHealthAvailability.noData => l10n.googleHealthAvailabilityNoData,
    GoogleHealthAvailability.unknown => l10n.googleHealthAvailabilityUnknown,
    GoogleHealthAvailability.notGranted =>
      l10n.googleHealthAvailabilityNotGranted,
    GoogleHealthAvailability.unsupported =>
      l10n.googleHealthAvailabilityUnsupported,
    GoogleHealthAvailability.error => l10n.googleHealthAvailabilityError,
  };
}

String healthOriginLabel(HealthDataOrigin origin, AppLocalizations l10n) {
  return switch (origin) {
    HealthDataOrigin.wearable => l10n.healthOriginWearable,
    HealthDataOrigin.manual => l10n.healthOriginManual,
    HealthDataOrigin.phone => l10n.healthOriginPhone,
    HealthDataOrigin.derived ||
    HealthDataOrigin.other => l10n.healthOriginGoogleHealth,
  };
}

String _formatDaily(String key, double value, String locale) {
  return switch (key) {
    'distance' => _number(value / 1000, locale, 2),
    'spo2' ||
    'respiratory_rate' ||
    'sleep_temperature' ||
    'vo2_max' ||
    'weight' ||
    'body_fat' => _number(value, locale, 1),
    _ => _number(value, locale, 0),
  };
}

String? _dailyUnit(String key, AppLocalizations l10n) {
  return switch (key) {
    'steps' => l10n.unitSteps,
    'distance' => l10n.unitKilometers,
    'active_zone_minutes' || 'active_minutes' => l10n.unitMinutes,
    'total_calories' || 'active_calories' => l10n.unitKilocalories,
    'floors' => l10n.unitFloors,
    'elevation_gain' => l10n.unitMeters,
    'resting_heart_rate' => l10n.beatsPerMinute,
    'hrv' => l10n.unitMilliseconds,
    'spo2' || 'body_fat' => l10n.unitPercent,
    'respiratory_rate' => l10n.unitBreathsPerMinute,
    'sleep_temperature' => l10n.unitCelsius,
    'vo2_max' => l10n.unitVo2Max,
    'weight' => l10n.unitKilograms,
    'height' => l10n.unitCentimeters,
    _ => null,
  };
}

String _number(double value, String locale, int decimals) {
  final format = intl.NumberFormat.decimalPattern(locale)
    ..minimumFractionDigits = 0
    ..maximumFractionDigits = decimals;
  return format.format(value);
}

String googleHealthNoticeMessage(
  GoogleHealthConnectionNotice notice,
  AppLocalizations l10n,
) {
  return switch (notice) {
    GoogleHealthConnectionNotice.connected => l10n.googleHealthNoticeConnected,
    GoogleHealthConnectionNotice.denied => l10n.googleHealthNoticeDenied,
    GoogleHealthConnectionNotice.accountNotLinked =>
      l10n.googleHealthNoticeAccountNotLinked,
    GoogleHealthConnectionNotice.alreadyLinked =>
      l10n.googleHealthNoticeAlreadyLinked,
    GoogleHealthConnectionNotice.insufficientScope =>
      l10n.googleHealthNoticeInsufficientScope,
    GoogleHealthConnectionNotice.invalidState =>
      l10n.googleHealthNoticeInvalidState,
    GoogleHealthConnectionNotice.connectFailed =>
      l10n.googleHealthNoticeConnectFailed,
    GoogleHealthConnectionNotice.browserUnavailable =>
      l10n.googleHealthNoticeBrowserUnavailable,
    GoogleHealthConnectionNotice.sessionExpired =>
      l10n.googleHealthNoticeSessionExpired,
    GoogleHealthConnectionNotice.network => l10n.googleHealthSyncNetworkError,
    GoogleHealthConnectionNotice.providerUnavailable =>
      l10n.googleHealthSyncProviderUnavailable,
    GoogleHealthConnectionNotice.disconnected =>
      l10n.googleHealthNoticeDisconnected,
    GoogleHealthConnectionNotice.disconnectFailed =>
      l10n.googleHealthNoticeDisconnectFailed,
  };
}

// Success notices are shown in the informational style, the rest as warnings.
bool googleHealthNoticeIsPositive(GoogleHealthConnectionNotice notice) {
  return notice == GoogleHealthConnectionNotice.connected ||
      notice == GoogleHealthConnectionNotice.disconnected;
}
