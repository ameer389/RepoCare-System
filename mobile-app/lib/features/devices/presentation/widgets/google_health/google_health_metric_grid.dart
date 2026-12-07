import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_metric_tile.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/google_health_models.dart';
import '../../../domain/google_health_metrics.dart';
import '../google_health_formatting.dart';

/// The latest value of every metric with data, two tiles per row.
class GoogleHealthMetricGrid extends StatelessWidget {
  const GoogleHealthMetricGrid({
    required this.definitions,
    required this.latest,
    required this.failed,
    required this.now,
    super.key,
  });

  final List<GoogleHealthMetricDefinition> definitions;
  final Map<String, HealthLatestValue> latest;
  final Set<String> failed;
  final DateTime now;

  static const double gap = 12;

  @override
  Widget build(BuildContext context) {
    Widget tile(GoogleHealthMetricDefinition definition) {
      return GoogleHealthMetricTile(
        definition: definition,
        latest: latest[definition.key],
        failed: failed.contains(definition.key),
        now: now,
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < definitions.length; i += 2) ...[
          if (i > 0) const SizedBox(height: gap),
          IntrinsicHeight(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(child: tile(definitions[i])),
                const SizedBox(width: gap),
                Expanded(
                  child: i + 1 < definitions.length
                      ? tile(definitions[i + 1])
                      : const SizedBox.shrink(),
                ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}

/// One metric: vital icon, name, the latest value with its unit, when it was
/// measured and where it came from. A value that could not be loaded, or
/// that is not recent, says so; it is never shown as zero.
class GoogleHealthMetricTile extends StatelessWidget {
  const GoogleHealthMetricTile({
    required this.definition,
    required this.latest,
    required this.failed,
    required this.now,
    super.key,
  });

  final GoogleHealthMetricDefinition definition;
  final HealthLatestValue? latest;
  final bool failed;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final value = latest;
    final display = value == null
        ? null
        : googleHealthDisplayValue(definition.key, value, l10n, now);
    final label = googleHealthMetricLabel(definition.key, l10n);
    final icon = googleHealthMetricIcon(definition.key);
    final color = googleHealthMetricColor(definition);

    return AppCard(
      key: ValueKey('google-health-metric-${definition.key}'),
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (display != null && value != null) ...[
            AppMetricTile(
              label: label,
              value: display.value,
              unit: display.unit,
              icon: icon,
              iconColor: color,
              labelMaxLines: 2,
              // A duration ("8 h 0 min") is localized words: it follows the
              // paragraph direction instead of a left-to-right run.
              isolateValue: display.unit != null,
            ),
            const SizedBox(height: AppSpacing.sm),
            Wrap(
              spacing: 6,
              runSpacing: AppSpacing.xs,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                Text(display.caption, style: AppTextStyles.micro),
                GoogleHealthOriginChip(
                  origin: value.origin,
                  metric: definition.key,
                ),
              ],
            ),
          ] else ...[
            Row(
              children: [
                Icon(icon, size: 15, color: color),
                const SizedBox(width: 6),
                Flexible(
                  child: Text(
                    label,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.caption,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),
            Text(
              failed
                  ? l10n.googleHealthValueUnavailable
                  : l10n.googleHealthNoRecentValue,
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// Where a value came from, in plain words. Manual entries are marked in
/// amber, apart from measured data; only wearable data gets the watch icon.
class GoogleHealthOriginChip extends StatelessWidget {
  const GoogleHealthOriginChip({
    required this.origin,
    required this.metric,
    super.key,
  });

  final HealthDataOrigin origin;
  final String metric;

  @override
  Widget build(BuildContext context) {
    return AppStatusChip(
      key: ValueKey('google-health-origin-$metric-${origin.name}'),
      tone: origin == HealthDataOrigin.manual
          ? AppStatusTone.low
          : AppStatusTone.info,
      label: healthOriginLabel(origin, AppLocalizations.of(context)),
      icon: switch (origin) {
        HealthDataOrigin.wearable => Icons.watch_outlined,
        HealthDataOrigin.manual => Icons.edit_outlined,
        HealthDataOrigin.phone => Icons.smartphone_outlined,
        HealthDataOrigin.derived ||
        HealthDataOrigin.other => Icons.cloud_outlined,
      },
      dense: true,
    );
  }
}
