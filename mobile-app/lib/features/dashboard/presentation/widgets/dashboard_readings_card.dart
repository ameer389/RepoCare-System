import 'dart:async';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_metric_tile.dart';
import '../../../../core/widgets/app_sparkline.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../devices/presentation/widgets/google_health_formatting.dart';
import '../../data/models/health_summary_model.dart';
import '../../data/models/latest_sensor_readings_response.dart';
import '../../domain/dashboard_vitals.dart';
import 'dashboard_formatting.dart';

/// Sensor trend code of the heart-rate trend (backend `readingType`).
const dashboardHeartRateTrendCode = 'heartRate';

/// One white card: the latest recent heart rate / SpO₂ / temperature (band
/// or Google Health), sleep (Google Health) and glucose (Nightscout), each
/// with its source and age, a real heart-rate sparkline from the Trends API,
/// sync status and a link to Trends. A metric without a valid recent value
/// has no tile (see [selectDashboardVitals]).
class DashboardReadingsCard extends StatefulWidget {
  const DashboardReadingsCard({
    required this.summary,
    required this.readings,
    required this.readingsFailed,
    required this.onRetry,
    this.external = DashboardExternalReadings.none,
    this.heartRateTrend = const [],
    this.clock = DateTime.now,
    super.key,
  });

  final HealthSummaryModel summary;
  final List<SensorReadingModel> readings;
  final bool readingsFailed;
  final VoidCallback onRetry;

  /// Google Health and Nightscout values (none while they load or fail).
  final DashboardExternalReadings external;

  /// Daily heart-rate values from the Trends API, oldest → newest. Drawn only
  /// with two or more points.
  final List<double> heartRateTrend;

  /// Clock override for tests; defaults to [DateTime.now].
  final DateTime Function() clock;

  @override
  State<DashboardReadingsCard> createState() => _DashboardReadingsCardState();
}

class _DashboardReadingsCardState extends State<DashboardReadingsCard> {
  Timer? _expiryTimer;

  @override
  void dispose() {
    _expiryTimer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final clock = widget.clock();
    final summary = widget.summary;
    final readings = widget.readings;
    final external = widget.external;
    final readingsFailed = widget.readingsFailed;
    final heartRateTrend = widget.heartRateTrend;
    final bandLinked =
        summary.connectedDevices.isNotEmpty || readings.isNotEmpty;
    final noDevice = !bandLinked && !external.anySourceLinked;
    final vitals = selectDashboardVitals(
      sensorReadings: readings,
      external: external,
      now: clock,
    );
    _expiryTimer?.cancel();
    if (vitals.isNotEmpty) {
      final nextExpiry = vitals
          .map((vital) => vital.expiresAt)
          .reduce((first, second) => first.isBefore(second) ? first : second);
      final delay = nextExpiry.difference(clock);
      // Refresh eligibility locally even when there is no network refresh.
      _expiryTimer = Timer(
        delay < const Duration(milliseconds: 1)
            ? const Duration(milliseconds: 1)
            : delay,
        () => setState(() {}),
      );
    }

    return AppCard(
      key: const ValueKey('dashboard-readings-card'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Semantics(
                  header: true,
                  child: Text(
                    l10n.latestReadings,
                    style: AppTextStyles.cardTitle,
                  ),
                ),
              ),
              if (bandLinked) ...[
                const SizedBox(width: 8),
                Flexible(
                  child: _SyncStatus(summary: summary, now: clock),
                ),
              ],
            ],
          ),
          if (noDevice && !readingsFailed)
            _NoDeviceRow(onConnect: () => context.go(AppRoutes.devices))
          else ...[
            if (heartRateTrend.length >= 2) ...[
              const SizedBox(height: 12),
              ExcludeSemantics(
                child: AppSparkline(
                  key: const ValueKey('dashboard-heart-rate-sparkline'),
                  values: heartRateTrend,
                  color: AppColors.heartRate,
                  height: 44,
                  showDots: false,
                ),
              ),
            ],
            if (vitals.isNotEmpty) ...[
              const SizedBox(height: 12),
              _MetricsGrid(vitals: vitals, now: clock),
            ],
            if (readingsFailed) ...[
              const SizedBox(height: 12),
              _ReadingsError(onRetry: widget.onRetry),
            ] else if (vitals.isEmpty) ...[
              const SizedBox(height: 12),
              const _NoRecentReadings(),
            ],
          ],
          const SizedBox(height: 8),
          const Divider(height: 1),
          Align(
            alignment: AlignmentDirectional.centerEnd,
            child: TextButton.icon(
              key: const ValueKey('dashboard-readings-trends-link'),
              onPressed: () => context.push(AppRoutes.trends),
              iconAlignment: IconAlignment.end,
              icon: const Icon(Icons.arrow_forward_rounded, size: 16),
              label: Text(l10n.trends),
              style: TextButton.styleFrom(
                foregroundColor: AppColors.brand,
                padding: const EdgeInsets.symmetric(horizontal: 4),
                minimumSize: const Size(44, 40),
                tapTargetSize: MaterialTapTargetSize.shrinkWrap,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Compact "no device" row: device tile + one line of text at the start, a
/// soft "Connect device" button at the end.
class _NoDeviceRow extends StatelessWidget {
  const _NoDeviceRow({required this.onConnect});

  final VoidCallback onConnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      key: const ValueKey('dashboard-readings-empty'),
      padding: const EdgeInsets.only(top: 12),
      child: Row(
        children: [
          const AppIconTile(icon: Icons.watch_outlined, size: 40),
          const SizedBox(width: 12),
          Expanded(
            child: Text(
              l10n.noConnectedReadingsYet,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          ),
          const SizedBox(width: 8),
          AppButton(
            key: const ValueKey('dashboard-readings-connect'),
            label: l10n.connectDevice,
            onPressed: onConnect,
            variant: AppButtonVariant.soft,
            expand: false,
            height: 36,
          ),
        ],
      ),
    );
  }
}

/// Small dot (connected / not) plus the relative time of the last sync.
class _SyncStatus extends StatelessWidget {
  const _SyncStatus({required this.summary, required this.now});

  final HealthSummaryModel summary;
  final DateTime? now;

  static const _connectedStatuses = {'CONNECTED', 'SYNCED'};

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final connected = summary.connectedDevices.any(
      (device) =>
          _connectedStatuses.contains(device.status.trim().toUpperCase()),
    );
    final lastSync = _lastSync(summary);
    final label = lastSync == null
        ? (connected
              ? l10n.deviceStatusConnected
              : l10n.deviceStatusNotConnected)
        : dashboardRelativeTime(lastSync, now ?? DateTime.now(), l10n);
    final color = connected ? AppColors.normal : AppColors.neutralMark;

    return Row(
      key: ValueKey('dashboard-sync-status-${connected ? 'on' : 'off'}'),
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 8,
          height: 8,
          decoration: BoxDecoration(
            color: color,
            shape: BoxShape.circle,
            boxShadow: connected
                ? [
                    BoxShadow(
                      color: color.withValues(alpha: 0.18),
                      spreadRadius: 4,
                    ),
                  ]
                : null,
          ),
        ),
        const SizedBox(width: 8),
        Flexible(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: AppTextStyles.caption.copyWith(
              color: connected ? AppColors.normalText : AppColors.textSecondary,
            ),
          ),
        ),
      ],
    );
  }

  static DateTime? _lastSync(HealthSummaryModel summary) {
    final fromSummary = DateTime.tryParse(summary.lastSensorSync ?? '');
    if (fromSummary != null) return fromSummary;
    DateTime? latest;
    for (final device in summary.connectedDevices) {
      final synced = DateTime.tryParse(device.lastSyncAt);
      if (synced != null && (latest == null || synced.isAfter(latest))) {
        latest = synced;
      }
    }
    return latest;
  }
}

/// Tiles in rows of three (two on a very narrow card), separated by thin
/// vertical dividers like the original single row. Rows simply grow or
/// shrink with the number of available metrics.
class _MetricsGrid extends StatelessWidget {
  const _MetricsGrid({required this.vitals, required this.now});

  final List<DashboardVital> vitals;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        final columns = constraints.maxWidth < 260 ? 2 : 3;
        // Each divider takes 1 px plus a 10 px gap.
        final tileWidth = (constraints.maxWidth - (columns - 1) * 11) / columns;
        final rows = <List<DashboardVital>>[
          for (var i = 0; i < vitals.length; i += columns)
            vitals.sublist(i, (i + columns).clamp(0, vitals.length)),
        ];
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var r = 0; r < rows.length; r++) ...[
              if (r > 0) const SizedBox(height: 14),
              IntrinsicHeight(
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    for (var i = 0; i < columns; i++) ...[
                      if (i > 0) ...[
                        i < rows[r].length
                            ? const VerticalDivider(width: 1, thickness: 1)
                            : const SizedBox(width: 1),
                        const SizedBox(width: 10),
                      ],
                      Expanded(
                        child: i < rows[r].length
                            ? _VitalTile(
                                vital: rows[r][i],
                                now: now,
                                width: tileWidth,
                              )
                            : const SizedBox.shrink(),
                      ),
                    ],
                  ],
                ),
              ),
            ],
          ],
        );
      },
    );
  }
}

/// The shared metric tile plus two caption lines: where the value comes from,
/// and what it is (measurement age, hourly / daily average, sleep end).
class _VitalTile extends StatelessWidget {
  const _VitalTile({
    required this.vital,
    required this.now,
    required this.width,
  });

  final DashboardVital vital;
  final DateTime now;

  /// Width of the tile, measured by the grid.
  final double width;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final isSleep = vital.metric == DashboardVitalMetric.sleep;
    final value = _value(vital, l10n);
    final captionStyle = AppTextStyles.caption.copyWith(
      color: AppColors.textSecondary,
    );
    return Column(
      key: ValueKey('dashboard-metric-${_key(vital.metric)}'),
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        AppMetricTile(
          label: _label(vital.metric, l10n),
          labelMaxLines: 2,
          value: value,
          unit: isSleep ? null : _displayUnit(vital.unit),
          // A duration is localized words and follows the text direction.
          isolateValue: !isSleep,
          valueStyle: isSleep
              ? _sleepStyle(context, value, width)
              : AppTextStyles.metricM,
        ),
        const SizedBox(height: 4),
        Text(
          _source(vital, l10n),
          key: ValueKey('dashboard-metric-${_key(vital.metric)}-source'),
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: captionStyle,
        ),
        Text(
          _detail(vital, l10n),
          key: ValueKey('dashboard-metric-${_key(vital.metric)}-detail'),
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: captionStyle,
        ),
      ],
    );
  }

  // A long duration ("7 h 15 min") uses the smaller metric size instead of
  // being cut; one that fits keeps the size of the other tiles.
  static TextStyle _sleepStyle(
    BuildContext context,
    String value,
    double maxWidth,
  ) {
    final painter = TextPainter(
      text: TextSpan(text: value, style: AppTextStyles.metricM),
      textDirection: Directionality.of(context),
      textScaler: MediaQuery.textScalerOf(context),
      maxLines: 1,
    )..layout();
    final fits = painter.width <= maxWidth;
    painter.dispose();
    return fits ? AppTextStyles.metricM : AppTextStyles.metricS;
  }

  static String _key(DashboardVitalMetric metric) => switch (metric) {
    DashboardVitalMetric.heartRate => 'heartRate',
    DashboardVitalMetric.spo2 => 'spo2',
    DashboardVitalMetric.bodyTemperature => 'bodyTemperature',
    DashboardVitalMetric.sleep => 'sleep',
    DashboardVitalMetric.glucose => 'glucose',
  };

  static String _label(DashboardVitalMetric metric, AppLocalizations l10n) =>
      switch (metric) {
        DashboardVitalMetric.heartRate => l10n.heartRateDashboard,
        DashboardVitalMetric.spo2 => l10n.spo2,
        DashboardVitalMetric.bodyTemperature => l10n.bodyTemperatureDashboard,
        DashboardVitalMetric.sleep => l10n.dashboardSleepDuration,
        DashboardVitalMetric.glucose => l10n.glucose,
      };

  static String _value(DashboardVital vital, AppLocalizations l10n) {
    return switch (vital.kind) {
      DashboardVitalKind.sleepSession => googleHealthDuration(
        vital.value,
        l10n,
      ),
      // Band values are shown as received from the backend.
      DashboardVitalKind.measurement => _displayValue(vital.value),
      // Averages and glucose are shown as whole numbers.
      _ => vital.value.round().toString(),
    };
  }

  static String _source(DashboardVital vital, AppLocalizations l10n) {
    return switch (vital.source) {
      DashboardVitalSource.repoCareBand => l10n.repoCareBandTitle,
      DashboardVitalSource.googleHealth => l10n.googleHealthTitle,
      DashboardVitalSource.nightscout => l10n.glucoseSourceNightscout,
    };
  }

  String _detail(DashboardVital vital, AppLocalizations l10n) {
    final age = dashboardRelativeTime(vital.time, now, l10n);
    return switch (vital.kind) {
      DashboardVitalKind.measurement ||
      DashboardVitalKind.glucoseReading => age,
      DashboardVitalKind.hourlyAverage =>
        '${l10n.googleHealthHourlyAverage} · $age',
      DashboardVitalKind.dailyAverage =>
        '${l10n.dashboardDailyAverage} · '
            '${googleHealthDayLabel(vital.time, now, l10n)}',
      DashboardVitalKind.sleepSession => l10n.dashboardSleepEnded(age),
    };
  }

  static String _displayValue(num value) {
    return value % 1 == 0 ? value.toInt().toString() : value.toString();
  }

  // Unit display mapping only; values remain backend-provided.
  static String _displayUnit(String unit) {
    return switch (unit) {
      'percent' => '%',
      'celsius' => '°C',
      _ => unit,
    };
  }
}

/// A source is connected but has no valid recent reading to show.
class _NoRecentReadings extends StatelessWidget {
  const _NoRecentReadings();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      key: const ValueKey('dashboard-readings-none-recent'),
      children: [
        const Icon(
          Icons.schedule_rounded,
          size: 20,
          color: AppColors.textSecondary,
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Text(
            l10n.dashboardNoRecentReadings,
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
        ),
      ],
    );
  }
}

class _ReadingsError extends StatelessWidget {
  const _ReadingsError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      key: const ValueKey('dashboard-readings-error'),
      children: [
        const Icon(
          Icons.cloud_off_rounded,
          size: 20,
          color: AppColors.textSecondary,
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Text(
            l10n.unableToLoadLatestReadings,
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
        ),
        TextButton.icon(
          onPressed: onRetry,
          icon: const Icon(Icons.refresh_rounded, size: 18),
          label: Text(l10n.retry),
        ),
      ],
    );
  }
}
