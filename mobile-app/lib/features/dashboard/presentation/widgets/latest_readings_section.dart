import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/latest_sensor_readings_response.dart';
import 'dashboard_section_header.dart';

// Renders only the readings returned by the backend.
class LatestReadingsSection extends StatelessWidget {
  const LatestReadingsSection({
    required this.readings,
    required this.hasError,
    required this.onRetry,
    super.key,
  });

  final List<SensorReadingModel> readings;
  final bool hasError;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        DashboardSectionHeader(title: l10n.latestReadings),
        const SizedBox(height: AppSpacing.sm),
        if (hasError)
          _ReadingsMessageCard(
            title: l10n.unableToLoadLatestReadings,
            actionLabel: l10n.retry,
            onActionTap: onRetry,
          )
        else if (readings.isEmpty)
          _ReadingsMessageCard(
            title: l10n.noConnectedReadingsYet,
            body: l10n.connectDeviceToSeeLatestVitals,
          )
        else
          LayoutBuilder(
            builder: (context, constraints) {
              final spacing = constraints.maxWidth >= 360
                  ? AppSpacing.md
                  : AppSpacing.sm;
              final cardWidth = (constraints.maxWidth - spacing) / 2;
              final cards = _readingCards(context);

              return Wrap(
                spacing: spacing,
                runSpacing: spacing,
                children: [
                  for (final card in cards)
                    SizedBox(width: cardWidth, child: card),
                ],
              );
            },
          ),
      ],
    );
  }

  // Do not render missing readings as empty metric cards.
  List<Widget> _readingCards(BuildContext context) {
    final visibleReadings = readings.take(4).toList(growable: false);
    final cards = visibleReadings
        .map<Widget>((reading) => _ReadingCard(reading: reading))
        .toList();

    if (visibleReadings.length == 1 || visibleReadings.length == 3) {
      cards.add(const _ConnectMoreCard());
    }

    return cards;
  }
}

// Icons/colors identify reading types visually, not medically.
class _ReadingCard extends StatelessWidget {
  const _ReadingCard({required this.reading});

  final SensorReadingModel reading;

  @override
  Widget build(BuildContext context) {
    final colors = _readingColors(reading.readingType);
    final l10n = AppLocalizations.of(context);

    return Container(
      constraints: const BoxConstraints(minHeight: 152),
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: colors.background,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 36,
            height: 36,
            decoration: BoxDecoration(
              color: colors.accent.withValues(alpha: 0.13),
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: Icon(
              _readingIcon(reading.readingType),
              color: colors.accent,
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
          Text(
            _readingLabel(l10n, reading.readingType).toUpperCase(),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.labelSmall?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w800,
              letterSpacing: 0,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.end,
            spacing: AppSpacing.xs,
            runSpacing: AppSpacing.xs,
            children: [
              Text(
                _displayValue(reading.value),
                style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                  color: AppColors.textPrimary,
                  fontWeight: FontWeight.w900,
                ),
              ),
              Padding(
                padding: const EdgeInsets.only(bottom: 3),
                child: Text(
                  _displayUnit(reading.unit),
                  style: Theme.of(context).textTheme.labelLarge?.copyWith(
                    color: AppColors.textSecondary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
          if (reading.quality.trim().isNotEmpty) ...[
            const SizedBox(height: AppSpacing.sm),
            Align(
              alignment: AlignmentDirectional.centerStart,
              child: DecoratedBox(
                decoration: BoxDecoration(
                  color: colors.accent.withValues(alpha: 0.1),
                  borderRadius: BorderRadius.circular(AppRadius.lg),
                ),
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: AppSpacing.sm,
                    vertical: AppSpacing.xs,
                  ),
                  child: Text(
                    reading.quality,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: Theme.of(context).textTheme.labelSmall?.copyWith(
                      color: colors.accent,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }

  static String _displayValue(Object? value) {
    if (value == null) {
      return '--';
    }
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

  static String _readingLabel(AppLocalizations l10n, String readingType) {
    return switch (readingType) {
      'heartRate' => l10n.heartRateDashboard,
      'bodyTemperature' => l10n.bodyTemperatureDashboard,
      'glucose' => l10n.glucose,
      'spo2' => l10n.spo2,
      'stressLevel' => l10n.stressLevel,
      _ => readingType,
    };
  }

  static IconData _readingIcon(String readingType) {
    return switch (readingType) {
      'heartRate' => Icons.favorite_border_rounded,
      'glucose' => Icons.water_drop_outlined,
      'spo2' => Icons.air_rounded,
      'stressLevel' => Icons.monitor_heart_outlined,
      _ => Icons.sensors_rounded,
    };
  }

  static _ReadingColors _readingColors(String readingType) {
    return switch (readingType) {
      'heartRate' => const _ReadingColors(
        background: Color(0xFFFFF4F7),
        accent: Color(0xFFFF3366),
      ),
      'glucose' => const _ReadingColors(
        background: Color(0xFFF4F9FF),
        accent: AppColors.blue,
      ),
      'spo2' => const _ReadingColors(
        background: Color(0xFFFAF7FF),
        accent: Color(0xFF7C4DFF),
      ),
      'stressLevel' => const _ReadingColors(
        background: Color(0xFFF0FFFC),
        accent: AppColors.teal,
      ),
      _ => const _ReadingColors(
        background: AppColors.surface,
        accent: AppColors.textSecondary,
      ),
    };
  }
}

// Balances odd card counts without implying a missing metric.
class _ConnectMoreCard extends StatelessWidget {
  const _ConnectMoreCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return _ReadingsMessageCard(
      title: l10n.connectMoreDevices,
      body: l10n.connectDeviceToSeeLatestVitals,
      icon: Icons.add_link_rounded,
      compact: true,
    );
  }
}

class _ReadingsMessageCard extends StatelessWidget {
  const _ReadingsMessageCard({
    required this.title,
    this.body,
    this.actionLabel,
    this.onActionTap,
    this.icon = Icons.watch_rounded,
    this.compact = false,
  });

  final String title;
  final String? body;
  final String? actionLabel;
  final VoidCallback? onActionTap;
  final IconData icon;
  final bool compact;

  @override
  Widget build(BuildContext context) {
    return Container(
      constraints: BoxConstraints(minHeight: compact ? 152 : 0),
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(
              color: AppColors.blue.withValues(alpha: 0.1),
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: Icon(icon, color: AppColors.blue),
          ),
          const SizedBox(width: AppSpacing.md),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  title,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                if (body != null) ...[
                  const SizedBox(height: AppSpacing.xs),
                  Text(
                    body!,
                    style: Theme.of(context).textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
                if (actionLabel != null && onActionTap != null) ...[
                  const SizedBox(height: AppSpacing.sm),
                  TextButton.icon(
                    onPressed: onActionTap,
                    icon: const Icon(Icons.refresh_rounded, size: 18),
                    label: Text(actionLabel!),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _ReadingColors {
  const _ReadingColors({required this.background, required this.accent});

  final Color background;
  final Color accent;
}
