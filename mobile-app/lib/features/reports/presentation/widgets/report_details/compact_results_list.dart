import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_list_group.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/biomarker_response.dart';
import '../../report_formatting.dart';
import '../../report_presentation.dart';

/// Compact list of results that need no card of their own: normal results
/// (green dot) or results without a flag (neutral dot). Each row opens the
/// biomarker details.
class CompactResultsList extends StatelessWidget {
  const CompactResultsList({
    required this.reportId,
    required this.biomarkers,
    super.key,
  });

  final String reportId;
  final List<BiomarkerResponse> biomarkers;

  @override
  Widget build(BuildContext context) {
    return AppListGroup(
      children: [
        for (final biomarker in biomarkers)
          _CompactResultRow(reportId: reportId, biomarker: biomarker),
      ],
    );
  }
}

class _CompactResultRow extends StatelessWidget {
  const _CompactResultRow({required this.reportId, required this.biomarker});

  final String reportId;
  final BiomarkerResponse biomarker;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final code = biomarker.code;
    final isNormal =
        reportResultCategory(biomarker) == ReportResultCategory.normal;
    final reference = biomarkerReferenceRange(biomarker);
    final panel = bidiIsolate(reportPanelLabel(biomarker.panelType, l10n));

    return AppListRow(
      key: ValueKey('biomarker-card-$code'),
      onTap: () =>
          context.push(AppRoutes.reportBiomarkerDetails(reportId, code)),
      leading: Container(
        key: ValueKey('biomarker-dot-$code'),
        width: 8,
        height: 8,
        decoration: BoxDecoration(
          color: isNormal ? AppColors.normal : AppColors.neutralMark,
          shape: BoxShape.circle,
        ),
      ),
      title: BidiNameText(
        biomarker.displayName,
        key: ValueKey('biomarker-name-$code'),
        maxLines: 2,
        style: AppTextStyles.body.copyWith(fontWeight: FontWeight.w500),
      ),
      subtitle: reference == null
          ? Text(
              panel,
              key: ValueKey('biomarker-subtitle-$code'),
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: AppTextStyles.caption,
            )
          : BidiLabeledValue(
              key: ValueKey('biomarker-subtitle-$code'),
              label: '$panel · ${l10n.referenceRange}',
              value: reference,
              valueKey: ValueKey('biomarker-subtitle-range-$code'),
              style: AppTextStyles.caption,
            ),
      trailing: BidiValueUnit(
        key: ValueKey('biomarker-value-$code'),
        value: biomarkerValueText(biomarker, l10n),
        unit: biomarker.unit,
        valueStyle: AppTextStyles.metricS,
        unitStyle: AppTextStyles.unit,
      ),
    );
  }
}
