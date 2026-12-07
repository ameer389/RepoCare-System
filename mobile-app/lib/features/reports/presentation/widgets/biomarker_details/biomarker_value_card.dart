import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_range_bar.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/biomarker_response.dart';
import '../../report_formatting.dart';
import '../../report_presentation.dart';
import 'biomarker_info_tile.dart';

/// Panel, big value + unit, flag chip, large range bar and the reference /
/// last-test tiles of one biomarker.
class BiomarkerValueCard extends StatelessWidget {
  const BiomarkerValueCard({required this.biomarker, super.key});

  final BiomarkerResponse biomarker;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final unit = biomarker.unit?.trim();
    final hasUnit = unit != null && unit.isNotEmpty;
    final flag = biomarker.flag;

    Widget value = BidiValueUnit(
      key: const ValueKey('biomarker-details-value'),
      value: biomarkerValueText(biomarker, l10n),
      unit: unit,
      valueStyle: AppTextStyles.metricHero.copyWith(
        color: reportValueColor(flag),
      ),
      unitStyle: AppTextStyles.bodySecondary,
    );
    if (hasUnit) {
      // The unit is a span of the same LTR run as the value; this keyed
      // subtree marks that a unit is shown.
      value = KeyedSubtree(
        key: const ValueKey('biomarker-details-unit'),
        child: value,
      );
    }

    return AppCard(
      key: const ValueKey('biomarker-details-value-card'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            bidiIsolate(reportPanelLabel(biomarker.panelType, l10n)),
            key: const ValueKey('biomarker-details-panel'),
            style: AppTextStyles.label.copyWith(color: AppColors.textSecondary),
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: value,
                ),
              ),
              if (flag != null) ...[
                const SizedBox(width: 12),
                AppStatusChip.fromFlag(
                  flag,
                  key: const ValueKey('biomarker-details-flag'),
                ),
              ],
            ],
          ),
          if (shouldShowRangeIndicator(biomarker)) ...[
            const SizedBox(height: 24),
            AppRangeBar.large(
              key: const ValueKey('biomarker-detail-range-indicator'),
              value: biomarker.value,
              referenceMin: biomarker.referenceMin,
              referenceMax: biomarker.referenceMax,
              referenceRule: biomarker.referenceRule,
              valueComparator: biomarker.valueComparator,
              flag: flag,
              lowerBoundLabel: formatReportNumber(biomarker.referenceMin!),
              upperBoundLabel: formatReportNumber(biomarker.referenceMax!),
            ),
          ],
          const SizedBox(height: 18),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: BiomarkerInfoTile(
                  title: l10n.reference,
                  value: isolatedReferenceTextWithUnit(biomarker, l10n),
                  valueKey: const ValueKey('biomarker-reference-value'),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: BiomarkerInfoTile(
                  title: l10n.lastTest,
                  value: l10n.notAvailable,
                  valueKey: const ValueKey('biomarker-last-test-value'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
