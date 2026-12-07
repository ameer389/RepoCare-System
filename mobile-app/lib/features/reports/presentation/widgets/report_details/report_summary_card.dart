import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/app_status_donut.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/biomarker_response.dart';
import '../../../data/models/get_medical_report_response.dart';
import '../../report_formatting.dart';
import '../../report_presentation.dart';

/// Top card: status + date, report name, detected panels and, for a
/// completed report with displayed results, the status donut and legend.
class ReportSummaryCard extends StatelessWidget {
  const ReportSummaryCard({required this.report, super.key});

  final GetMedicalReportResponse report;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = report.reportName.trim().isEmpty
        ? reportPanelLabel(report.reportType, l10n)
        : report.reportName.trim();
    final detected = report.detectedReportTypes
        .where((type) => type.trim().isNotEmpty)
        .map((type) => reportPanelLabel(type, l10n))
        .toList(growable: false);
    final panels = detected.isEmpty
        ? [reportPanelLabel(report.reportType, l10n)]
        : detected;
    final displayed = report.biomarkers
        .where(shouldDisplayBiomarker)
        .toList(growable: false);
    final showDonut =
        report.status.toUpperCase() == 'COMPLETED' && displayed.isNotEmpty;

    return AppCard(
      key: const ValueKey('report-summary-card'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: 6,
            runSpacing: 4,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              AppStatusChip(
                key: const ValueKey('report-status-chip'),
                tone: reportStatusTone(report.status),
                label: reportStatusLabel(report.status, l10n),
              ),
              Text(
                bidiIsolate(
                  formatReportDate(report.reportDate, l10n.localeName),
                ),
                key: const ValueKey('report-summary-date'),
                style: AppTextStyles.caption,
              ),
            ],
          ),
          const SizedBox(height: 6),
          Semantics(
            header: true,
            child: Text(
              bidiIsolate(name),
              key: const ValueKey('report-summary-title'),
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: AppTextStyles.headline,
            ),
          ),
          const SizedBox(height: 4),
          BidiText(
            key: const ValueKey('report-summary-panels'),
            [
              for (var i = 0; i < panels.length; i++) ...[
                if (i > 0) const BidiSegment(' · '),
                BidiSegment.isolated(panels[i]),
              ],
            ],
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
          if (showDonut) ...[
            const SizedBox(height: 16),
            _DonutWithLegend(results: displayed),
          ],
        ],
      ),
    );
  }
}

class _DonutWithLegend extends StatelessWidget {
  const _DonutWithLegend({required this.results});

  final List<BiomarkerResponse> results;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final counts = reportFlagCounts(results);
    final rows = [
      (
        key: 'NORMAL',
        label: l10n.normal,
        color: AppColors.normal,
        count: counts.normal,
      ),
      (
        key: 'HIGH',
        label: l10n.high,
        color: AppColors.high,
        count: counts.high,
      ),
      (key: 'LOW', label: l10n.low, color: AppColors.low, count: counts.low),
    ];
    final legend = rows.where((r) => r.count > 0).toList(growable: false);

    return Row(
      children: [
        AppStatusDonut(
          key: const ValueKey('report-summary-donut'),
          total: results.length,
          label: l10n.reportDonutResults,
          semanticLabel: l10n.reportResultsSummarySemantics(
            results.length,
            counts.normal,
            counts.high,
            counts.low,
          ),
          segments: [
            for (final row in rows)
              AppStatusDonutSegment(value: row.count, color: row.color),
          ],
        ),
        const SizedBox(width: 16),
        Expanded(
          child: ExcludeSemantics(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                for (var i = 0; i < legend.length; i++) ...[
                  if (i > 0) const SizedBox(height: 8),
                  _LegendRow(
                    key: ValueKey('report-summary-legend-${legend[i].key}'),
                    color: legend[i].color,
                    label: legend[i].label,
                    count: legend[i].count,
                  ),
                ],
              ],
            ),
          ),
        ),
      ],
    );
  }
}

class _LegendRow extends StatelessWidget {
  const _LegendRow({
    required this.color,
    required this.label,
    required this.count,
    super.key,
  });

  final Color color;
  final String label;
  final int count;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Container(
          width: 10,
          height: 10,
          decoration: BoxDecoration(
            color: color,
            borderRadius: BorderRadius.circular(AppRadius.xs),
          ),
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: AppTextStyles.bodySmall,
          ),
        ),
        const SizedBox(width: 8),
        Text(
          '$count',
          style: AppTextStyles.cardTitle.copyWith(fontWeight: FontWeight.w600),
        ),
      ],
    );
  }
}
