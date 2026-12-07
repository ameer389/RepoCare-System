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
import '../../data/models/health_summary_model.dart';
import '../../data/models/latest_sensor_readings_response.dart';
import 'dashboard_formatting.dart';

/// Reading types shown in the metrics row, in order.
const dashboardReadingTypes = ['heartRate', 'spo2', 'bodyTemperature'];

/// Sensor trend code of the heart-rate trend (backend `readingType`).
const dashboardHeartRateTrendCode = 'heartRate';

/// One white card: latest heart rate / SpO₂ / temperature from the backend,
/// a real heart-rate sparkline from the Trends API, sync status and a link
/// to Trends.
class DashboardReadingsCard extends StatelessWidget {
  const DashboardReadingsCard({
    required this.summary,
    required this.readings,
    required this.readingsFailed,
    required this.onRetry,
    this.heartRateTrend = const [],
    this.now,
    super.key,
  });

  final HealthSummaryModel summary;
  final List<SensorReadingModel> readings;
  final bool readingsFailed;
  final VoidCallback onRetry;

  /// Daily heart-rate values from the Trends API, oldest → newest. Drawn only
  /// with two or more points.
  final List<double> heartRateTrend;

  /// Clock override for tests; defaults to [DateTime.now].
  final DateTime? now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final noDevice = summary.connectedDevices.isEmpty && readings.isEmpty;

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
              if (!noDevice) ...[
                const SizedBox(width: 8),
                Flexible(
                  child: _SyncStatus(summary: summary, now: now),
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
            const SizedBox(height: 12),
            if (readingsFailed)
              _ReadingsError(onRetry: onRetry)
            else
              _MetricsRow(readings: readings),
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

class _MetricsRow extends StatelessWidget {
  const _MetricsRow({required this.readings});

  final List<SensorReadingModel> readings;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final tiles = <Widget>[
      for (final type in dashboardReadingTypes)
        _tile(
          type,
          readings.where((r) => r.readingType == type).firstOrNull,
          l10n,
        ),
    ];

    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (var i = 0; i < tiles.length; i++) ...[
            if (i > 0) ...[
              const VerticalDivider(width: 1, thickness: 1),
              const SizedBox(width: 10),
            ],
            Expanded(child: tiles[i]),
          ],
        ],
      ),
    );
  }

  Widget _tile(
    String type,
    SensorReadingModel? reading,
    AppLocalizations l10n,
  ) {
    final label = switch (type) {
      'heartRate' => l10n.heartRateDashboard,
      'spo2' => l10n.spo2,
      _ => l10n.bodyTemperatureDashboard,
    };
    final value = reading?.value;
    return AppMetricTile(
      key: ValueKey('dashboard-metric-$type'),
      label: label,
      value: value == null ? '—' : _displayValue(value),
      unit: value == null ? null : _displayUnit(reading!.unit),
    );
  }

  static String _displayValue(Object value) {
    if (value is num) {
      return value % 1 == 0 ? value.toInt().toString() : value.toString();
    }
    return value.toString();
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
