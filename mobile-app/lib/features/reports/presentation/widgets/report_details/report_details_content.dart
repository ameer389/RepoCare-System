import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../controllers/report_details_controller.dart';
import '../../providers/reports_providers.dart';
import 'report_actions_row.dart';
import 'report_details_header.dart';
import 'report_insight_hero.dart';
import 'report_results_section.dart';
import 'report_status_card.dart';
import 'report_summary_card.dart';

/// The loaded report: header, summary, insight hero, results (or the status
/// card while the report is not completed) and the footer actions.
///
/// Owns the local UI state of the results — the selected tab and which
/// out-of-range cards are expanded — so it is kept while scrolling and
/// across pull-to-refresh / polling updates.
class ReportDetailsContent extends ConsumerStatefulWidget {
  const ReportDetailsContent({required this.state, super.key});

  final ReportDetailsState state;

  @override
  ConsumerState<ReportDetailsContent> createState() =>
      _ReportDetailsContentState();
}

class _ReportDetailsContentState extends ConsumerState<ReportDetailsContent> {
  /// Null until the user picks a tab: the default then follows the data.
  ReportResultsTab? _tab;

  /// Null until the user expands or collapses a card: only the first
  /// out-of-range card starts expanded.
  Set<String>? _expanded;

  @override
  Widget build(BuildContext context) {
    final state = widget.state;
    final report = state.report;
    final reportId = report.reportId;
    final results = ReportResults.from(report.biomarkers);
    final showsStatusCard = ReportStatusCard.handles(report.status);
    final tab = _tab ?? results.defaultTab;
    final first = results.firstOutOfRangeCode;
    final expanded = _expanded ?? {?first};

    return RefreshIndicator(
      onRefresh: () => ref
          .read(reportDetailsControllerProvider(reportId).notifier)
          .refresh(),
      child: ListView(
        key: const ValueKey('report-details-list'),
        physics: const AlwaysScrollableScrollPhysics(),
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          AppSpacing.md,
          AppSpacing.screenPadding,
          DashboardBottomNavigation.scrollClearance(context),
        ),
        children: [
          const ReportDetailsHeader(),
          const SizedBox(height: AppSpacing.sectionGap),
          ReportSummaryCard(report: report),
          const SizedBox(height: AppSpacing.sectionGap),
          ReportInsightHero(
            reportId: reportId,
            status: state.insightStatus,
            insight: state.insight,
          ),
          if (showsStatusCard) ...[
            const SizedBox(height: AppSpacing.sectionGap),
            ReportStatusCard(state: state),
          ] else if (!results.isEmpty) ...[
            const SizedBox(height: AppSpacing.sectionGap),
            ReportResultsSection(
              reportId: reportId,
              results: results,
              selectedTab: tab,
              onTabChanged: (value) => setState(() => _tab = value),
              expandedCodes: expanded,
              onToggleExpanded: (code) => setState(() {
                final next = {...expanded};
                if (!next.remove(code)) next.add(code);
                _expanded = next;
              }),
              insightStatus: state.insightStatus,
              insight: state.insight,
            ),
          ],
          const SizedBox(height: AppSpacing.sectionGap),
          ReportActionsRow(state: state),
        ],
      ),
    );
  }
}
