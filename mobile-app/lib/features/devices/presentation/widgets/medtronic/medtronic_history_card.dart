import 'package:flutter/material.dart';

import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_empty_state.dart';
import '../../../../../core/widgets/app_error_state.dart';
import '../../../../../core/widgets/app_section_header.dart';
import '../../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../../core/widgets/app_skeleton.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/medtronic_models.dart';
import '../../controllers/medtronic_controller.dart';
import '../glucose_chart.dart';

/// Glucose history for a chosen period (3/6/12/24 h): the chart of real
/// readings, or a loading, error or empty state for that period.
class MedtronicHistoryCard extends StatelessWidget {
  const MedtronicHistoryCard({
    required this.state,
    required this.now,
    required this.onSelect,
    required this.onRetry,
    super.key,
  });

  final MedtronicState state;
  final DateTime now;
  final ValueChanged<GlucosePeriod> onSelect;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = state.history;
    const periods = GlucosePeriod.values;

    final Widget body;
    if (state.historyLoading) {
      body = const SizedBox(
        key: ValueKey('medtronic-history-loading'),
        height: GlucoseChart.chartHeight,
        child: AppSkeleton.box(
          width: double.infinity,
          height: GlucoseChart.chartHeight,
          radius: AppRadius.md,
        ),
      );
    } else if (state.historyFailed || history == null) {
      body = AppErrorState(
        key: const ValueKey('medtronic-history-error'),
        title: l10n.medtronicHistoryError,
        retryLabel: l10n.medtronicRetry,
        retryKey: const ValueKey('medtronic-history-retry'),
        icon: Icons.cloud_off_rounded,
        onRetry: onRetry,
        dense: true,
      );
    } else if (history.readings.isEmpty) {
      body = AppEmptyState(
        key: const ValueKey('medtronic-history-empty'),
        title: l10n.medtronicHistoryEmpty,
        icon: Icons.show_chart_rounded,
        dense: true,
      );
    } else {
      body = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          GlucoseChart(history: history, now: now),
          const SizedBox(height: AppSpacing.sm),
          Text(l10n.medtronicChartGapNote, style: AppTextStyles.micro),
          Text(l10n.medtronicChartRangeNote, style: AppTextStyles.micro),
        ],
      );
    }

    return AppCard(
      key: const ValueKey('medtronic-history'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppSectionHeader(title: l10n.medtronicHistoryTitle),
          const SizedBox(height: 10),
          AppSegmentedTabs(
            labels: [
              for (final period in periods)
                l10n.medtronicPeriodHours(period.duration.inHours),
            ],
            segmentKeys: [
              for (final period in periods)
                ValueKey('medtronic-period-${period.apiValue}'),
            ],
            selectedIndex: periods.indexOf(state.period),
            enabled: !state.historyLoading,
            onChanged: (index) => onSelect(periods[index]),
          ),
          const SizedBox(height: AppSpacing.md),
          body,
        ],
      ),
    );
  }
}
