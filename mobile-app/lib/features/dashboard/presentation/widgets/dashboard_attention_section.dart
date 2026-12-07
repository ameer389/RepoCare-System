import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_range_bar.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../ai_chat/presentation/controllers/chat_controller.dart';
import '../../../reports/presentation/report_presentation.dart';
import '../../data/models/health_summary_model.dart';
import '../providers/dashboard_report_details_provider.dart';
import 'dashboard_formatting.dart';

/// At most this many attention cards are shown.
const dashboardAttentionLimit = 3;

/// Latest biomarkers the backend flagged as not NORMAL, in backend order.
/// Items without a flag are not "needs attention" and are skipped.
List<BiomarkerHighlightModel> dashboardAttentionItems(
  HealthSummaryModel summary,
) {
  return summary.latestBiomarkers
      .where((b) {
        final flag = b.flag.trim().toUpperCase();
        return flag.isNotEmpty && flag != 'NORMAL';
      })
      .take(dashboardAttentionLimit)
      .toList(growable: false);
}

/// Chat intent for "What does it mean?": the same question the report
/// screens ask about a biomarker. The dashboard never loads the report
/// insight, so the chat uses the report context.
ChatLaunchIntent dashboardBiomarkerChatIntent(
  AppLocalizations l10n, {
  required String reportId,
  required BiomarkerHighlightModel biomarker,
}) {
  return biomarkerChatIntent(
    l10n,
    reportId: reportId,
    code: biomarker.code,
    displayName: biomarker.displayName,
    flag: biomarker.flag,
    insightAvailable: false,
  );
}

/// "From your reports · needs attention": the latest non-normal results.
class DashboardAttentionSection extends StatelessWidget {
  const DashboardAttentionSection({required this.summary, super.key});

  final HealthSummaryModel summary;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final latestReportId = (summary.latestReportId ?? '').trim();
    final hasReport = latestReportId.isNotEmpty;
    final items = dashboardAttentionItems(summary);

    final Widget body;
    if (items.isNotEmpty) {
      body = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (var i = 0; i < items.length; i++) ...[
            if (i > 0) const SizedBox(height: 10),
            _AttentionCard(
              biomarker: items[i],
              reportId: _reportIdFor(items[i], latestReportId),
              fallbackDate: summary.latestReportDate,
            ),
          ],
        ],
      );
    } else if (hasReport && summary.latestBiomarkers.isNotEmpty) {
      body = _CompactReportCard(
        key: const ValueKey('dashboard-attention-all-normal'),
        reportId: latestReportId,
        icon: Icons.check_circle_outline_rounded,
        iconColor: AppColors.normal,
        iconTint: AppColors.normalTint,
        text: l10n.dashboardAllInRange,
      );
    } else if (hasReport) {
      body = _CompactReportCard(
        key: const ValueKey('dashboard-attention-no-results'),
        reportId: latestReportId,
        icon: Icons.description_outlined,
        iconColor: AppColors.brand,
        iconTint: AppColors.brandTint,
        text: l10n.noInsightsYet,
      );
    } else {
      body = AppCard(
        key: const ValueKey('dashboard-attention-empty'),
        child: AppEmptyState(
          dense: true,
          icon: Icons.description_outlined,
          title: l10n.noReportsYet,
          message: l10n.uploadMedicalReportToSeeInsights,
          actionLabel: l10n.uploadReport,
          actionIcon: Icons.upload_rounded,
          onAction: () => context.push(AppRoutes.reportsUpload),
        ),
      );
    }

    return Column(
      key: const ValueKey('dashboard-attention-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(
          title: l10n.dashboardAttentionTitle,
          actionLabel: hasReport ? l10n.dashboardAttentionAll : null,
          onAction: hasReport
              ? () => context.push(AppRoutes.reportDetails(latestReportId))
              : null,
        ),
        const SizedBox(height: 10),
        body,
      ],
    );
  }

  static String _reportIdFor(
    BiomarkerHighlightModel biomarker,
    String latestReportId,
  ) {
    final source = biomarker.sourceReportId.trim();
    return source.isNotEmpty ? source : latestReportId;
  }
}

class _AttentionCard extends ConsumerWidget {
  const _AttentionCard({
    required this.biomarker,
    required this.reportId,
    required this.fallbackDate,
  });

  final BiomarkerHighlightModel biomarker;
  final String reportId;
  final String? fallbackDate;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final name = biomarker.displayName.isNotEmpty
        ? biomarker.displayName
        : biomarker.code;

    // Reference data comes from the report itself; while it loads, or if it
    // fails, the card simply has no range bar.
    final details = reportId.isEmpty
        ? null
        : ref.watch(dashboardReportBiomarkersProvider(reportId));
    final reportBiomarker = details == null || details.hasError
        ? null
        : details.value?[biomarker.code];
    final showRange =
        reportBiomarker != null &&
        AppRangeBarMath.canPlaceMarker(
          value: reportBiomarker.value,
          referenceMin: reportBiomarker.referenceMin,
          referenceMax: reportBiomarker.referenceMax,
          referenceRule: reportBiomarker.referenceRule,
          valueComparator: reportBiomarker.valueComparator,
        );

    final tone = AppStatusChip.toneForFlag(biomarker.flag);
    final valueColor = switch (tone) {
      AppStatusTone.high => AppColors.highText,
      AppStatusTone.low => AppColors.lowText,
      _ => AppColors.ink,
    };

    return AppCard(
      key: ValueKey('dashboard-attention-item-${biomarker.code}'),
      onTap: reportId.isEmpty
          ? null
          : () => context.push(
              AppRoutes.reportBiomarkerDetails(reportId, biomarker.code),
            ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    BidiNameText(
                      name,
                      key: ValueKey(
                        'dashboard-attention-name-${biomarker.code}',
                      ),
                      maxLines: 2,
                      style: AppTextStyles.itemTitle,
                    ),
                    const SizedBox(height: 2),
                    _Subline(
                      panelType: reportBiomarker?.panelType,
                      date: biomarker.reportDate.trim().isNotEmpty
                          ? biomarker.reportDate
                          : (fallbackDate ?? ''),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 12),
              BidiValueUnit(
                key: ValueKey('dashboard-attention-value-${biomarker.code}'),
                value: dashboardBiomarkerValue(
                  biomarker.value,
                  biomarker.valueComparator,
                ),
                unit: biomarker.unit,
                valueStyle: AppTextStyles.metricM.copyWith(color: valueColor),
                unitStyle: AppTextStyles.unit,
              ),
            ],
          ),
          if (showRange) ...[
            const SizedBox(height: 12),
            AppRangeBar(
              key: ValueKey('dashboard-attention-range-${biomarker.code}'),
              value: reportBiomarker.value,
              referenceMin: reportBiomarker.referenceMin,
              referenceMax: reportBiomarker.referenceMax,
              referenceRule: reportBiomarker.referenceRule,
              valueComparator: reportBiomarker.valueComparator,
              flag: biomarker.flag,
            ),
          ],
          const SizedBox(height: 12),
          Row(
            key: ValueKey('dashboard-attention-footer-${biomarker.code}'),
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Flexible(child: AppStatusChip.fromFlag(biomarker.flag)),
              Flexible(
                flex: 3,
                child: TextButton.icon(
                  key: ValueKey('dashboard-attention-ask-${biomarker.code}'),
                  onPressed: reportId.isEmpty
                      ? null
                      : () => context.push(
                          AppRoutes.aiChat,
                          extra: dashboardBiomarkerChatIntent(
                            l10n,
                            reportId: reportId,
                            biomarker: biomarker,
                          ),
                        ),
                  icon: const Icon(Icons.auto_awesome, size: 14),
                  label: Text(
                    l10n.dashboardWhatDoesItMean,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
                  style: TextButton.styleFrom(
                    foregroundColor: AppColors.brand,
                    // Leading gap to the chip lives in the button's padding.
                    padding: const EdgeInsetsDirectional.only(start: 8, end: 6),
                    minimumSize: const Size(44, 36),
                    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

/// "Panel · date" under the biomarker name; the date is bidi-isolated.
class _Subline extends StatelessWidget {
  const _Subline({required this.panelType, required this.date});

  final String? panelType;
  final String date;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final panel = panelType == null || panelType!.trim().isEmpty
        ? null
        : dashboardPanelLabel(panelType!, l10n);
    final formattedDate = date.trim().isEmpty
        ? null
        : dashboardReportDate(date, l10n.localeName);
    if (panel == null && formattedDate == null) return const SizedBox.shrink();

    return BidiText(
      [
        if (panel != null) BidiSegment.isolated(panel),
        if (panel != null && formattedDate != null) const BidiSegment(' · '),
        if (formattedDate != null) BidiSegment.isolated(formattedDate),
      ],
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
      style: AppTextStyles.caption,
    );
  }
}

/// One-line report card with a link to the latest report.
class _CompactReportCard extends StatelessWidget {
  const _CompactReportCard({
    required this.reportId,
    required this.icon,
    required this.iconColor,
    required this.iconTint,
    required this.text,
    super.key,
  });

  final String reportId;
  final IconData icon;
  final Color iconColor;
  final Color iconTint;
  final String text;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppCard(
      child: Row(
        children: [
          AppIconTile(icon: icon, color: iconColor, tint: iconTint, size: 40),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(text, style: AppTextStyles.bodySmall),
                TextButton(
                  onPressed: () =>
                      context.push(AppRoutes.reportDetails(reportId)),
                  style: TextButton.styleFrom(
                    foregroundColor: AppColors.brand,
                    padding: EdgeInsets.zero,
                    minimumSize: const Size(44, 36),
                    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                  ),
                  child: Text(l10n.viewReport),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
