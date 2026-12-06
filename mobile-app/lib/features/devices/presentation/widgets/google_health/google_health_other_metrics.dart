import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_list_group.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/google_health_models.dart';
import '../../../domain/google_health_metrics.dart';
import '../google_health_formatting.dart';

/// Metrics without a value to show (no data yet, not shared, not synced…),
/// one compact row each with its availability in a neutral pill.
class GoogleHealthOtherMetrics extends StatelessWidget {
  const GoogleHealthOtherMetrics({
    required this.definitions,
    required this.status,
    super.key,
  });

  final List<GoogleHealthMetricDefinition> definitions;
  final GoogleHealthStatus status;

  /// Widest a pill may grow before its label is cut.
  static const double chipMaxWidth = 130;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppListGroup(
      key: const ValueKey('google-health-other-metrics'),
      children: [
        for (final definition in definitions)
          AppListRow(
            leading: Icon(
              googleHealthMetricIcon(definition.key),
              size: 20,
              color: AppColors.textSecondary,
            ),
            title: Text(
              googleHealthMetricLabel(definition.key, l10n),
              style: AppTextStyles.bodySmall,
            ),
            trailing: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: chipMaxWidth),
              child: _AvailabilityChip(
                metric: definition.key,
                availability: status.availabilityOf(definition.key),
              ),
            ),
          ),
      ],
    );
  }
}

class _AvailabilityChip extends StatelessWidget {
  const _AvailabilityChip({required this.metric, required this.availability});

  final String metric;
  final GoogleHealthAvailability availability;

  @override
  Widget build(BuildContext context) {
    return AppStatusChip(
      key: ValueKey('google-health-availability-$metric-${availability.name}'),
      tone: availability == GoogleHealthAvailability.error
          ? AppStatusTone.high
          : AppStatusTone.neutral,
      label: googleHealthAvailabilityLabel(
        availability,
        AppLocalizations.of(context),
      ),
      dense: true,
    );
  }
}
