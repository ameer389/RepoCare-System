import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_empty_state.dart';
import '../../../../../core/widgets/app_metric_tile.dart';
import '../../../../../core/widgets/app_section_header.dart';
import '../../../../../core/widgets/app_stacked_bar.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/medtronic_models.dart';
import '../medtronic_formatting.dart';

/// Statistics of the selected period as reported by the backend: lowest,
/// average and highest (mg/dL), and the share of readings below, inside and
/// above the range as one stacked bar with a legend. Nothing is computed
/// here.
class MedtronicStatisticsCard extends StatelessWidget {
  const MedtronicStatisticsCard({required this.statistics, super.key});

  final GlucoseStatistics? statistics;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final stats = statistics;
    final empty = stats == null || stats.count == 0;

    String mg(double? value) => value == null ? '—' : formatMgDl(value, locale);

    return AppCard(
      key: const ValueKey('medtronic-statistics'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppSectionHeader(
            title: l10n.medtronicStatsTitle,
            trailingText: empty ? null : bidiIsolate(glucoseUnit),
          ),
          const SizedBox(height: 12),
          if (stats == null || stats.count == 0)
            AppEmptyState(
              key: const ValueKey('medtronic-statistics-empty'),
              title: l10n.medtronicStatsNone,
              icon: Icons.insights_rounded,
              dense: true,
            )
          else ...[
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                for (final (key, label, value) in [
                  ('medtronic-stat-min', l10n.medtronicStatsMin, stats.min),
                  (
                    'medtronic-stat-average',
                    l10n.medtronicStatsAverage,
                    stats.average,
                  ),
                  ('medtronic-stat-max', l10n.medtronicStatsMax, stats.max),
                ]) ...[
                  if (key != 'medtronic-stat-min')
                    const SizedBox(width: AppSpacing.sm),
                  Expanded(
                    child: AppMetricTile(
                      key: ValueKey(key),
                      label: label,
                      value: mg(value),
                      valueStyle: AppTextStyles.metricS,
                    ),
                  ),
                ],
              ],
            ),
            const SizedBox(height: AppSpacing.md),
            const Divider(height: 1, thickness: 1, color: AppColors.divider),
            const SizedBox(height: AppSpacing.md),
            Text(
              l10n.medtronicStatsRangeTitle,
              style: AppTextStyles.subheading,
            ),
            const SizedBox(height: 10),
            _RangeBreakdown(stats: stats),
            const SizedBox(height: 12),
            Text(
              l10n.medtronicStatsRangeNote,
              key: const ValueKey('medtronic-range-note'),
              style: AppTextStyles.micro,
            ),
            if (stats.coveragePercent case final coverage?) ...[
              const SizedBox(height: AppSpacing.xs),
              Text(
                l10n.medtronicStatsCoverage(formatPercent(coverage, locale)),
                key: const ValueKey('medtronic-coverage'),
                style: AppTextStyles.micro,
              ),
            ],
          ],
        ],
      ),
    );
  }
}

/// Below / in range / above: the stacked bar and its legend rows, each with
/// its colour, range and percentage.
class _RangeBreakdown extends StatelessWidget {
  const _RangeBreakdown({required this.stats});

  final GlucoseStatistics stats;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final parts = [
      (
        key: 'medtronic-stat-below',
        label: l10n.medtronicStatsBelow(stats.rangeLowMgDl),
        value: stats.belowRangePercent,
        color: AppColors.low,
      ),
      (
        key: 'medtronic-stat-in-range',
        label: bidiLtrIsolate(
          l10n.medtronicStatsInRange(stats.rangeLowMgDl, stats.rangeHighMgDl),
        ),
        value: stats.inRangePercent,
        color: AppColors.normal,
      ),
      (
        key: 'medtronic-stat-above',
        label: l10n.medtronicStatsAbove(stats.rangeHighMgDl),
        value: stats.aboveRangePercent,
        color: AppColors.high,
      ),
    ];
    String percent(double? value) => value == null
        ? '—'
        : bidiValueUnitText(formatPercent(value, locale), '%');

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppStackedBar(
          key: const ValueKey('medtronic-range-bar'),
          semanticLabel: [
            for (final part in parts) '${part.label}: ${percent(part.value)}',
          ].join(', '),
          segments: [
            for (final part in parts)
              AppStackedBarSegment(
                key: ValueKey('${part.key}-bar'),
                value: part.value ?? 0,
                color: part.color,
              ),
          ],
        ),
        const SizedBox(height: 12),
        for (final part in parts)
          Padding(
            padding: const EdgeInsets.only(bottom: 6),
            child: Semantics(
              container: true,
              label: '${part.label}: ${percent(part.value)}',
              excludeSemantics: true,
              child: Row(
                key: ValueKey(part.key),
                children: [
                  Container(
                    width: 10,
                    height: 10,
                    decoration: BoxDecoration(
                      color: part.color,
                      shape: BoxShape.circle,
                    ),
                  ),
                  const SizedBox(width: AppSpacing.sm),
                  Expanded(
                    child: Text(
                      part.label,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.bodySmall,
                    ),
                  ),
                  const SizedBox(width: AppSpacing.sm),
                  part.value == null
                      ? Text('—', style: AppTextStyles.label)
                      : BidiValueUnit(
                          value: formatPercent(part.value!, locale),
                          unit: '%',
                          valueStyle: AppTextStyles.label.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                ],
              ),
            ),
          ),
      ],
    );
  }
}
