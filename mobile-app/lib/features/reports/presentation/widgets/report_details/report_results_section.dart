import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_empty_state.dart';
import '../../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/biomarker_response.dart';
import '../../../data/models/report_insight_response.dart';
import '../../controllers/report_details_controller.dart';
import '../../report_formatting.dart';
import '../../report_presentation.dart';
import 'compact_results_list.dart';
import 'out_of_range_result_card.dart';

/// Results tabs, in display order.
enum ReportResultsTab { outOfRange, normal, all }

/// The displayed results of a report split the way the results tabs show
/// them. Built from the backend flags only.
@immutable
class ReportResults {
  const ReportResults._({
    required this.outOfRangeByPanel,
    required this.normal,
    required this.unflagged,
  });

  factory ReportResults.from(List<BiomarkerResponse> biomarkers) {
    final outOfRange = <String, List<BiomarkerResponse>>{};
    final normal = <BiomarkerResponse>[];
    final unflagged = <BiomarkerResponse>[];
    for (final entry in groupBiomarkersByPanel(biomarkers).entries) {
      for (final biomarker in entry.value) {
        switch (reportResultCategory(biomarker)) {
          case ReportResultCategory.outOfRange:
            outOfRange.putIfAbsent(entry.key, () => []).add(biomarker);
          case ReportResultCategory.normal:
            normal.add(biomarker);
          case ReportResultCategory.unflagged:
            unflagged.add(biomarker);
        }
      }
    }
    return ReportResults._(
      outOfRangeByPanel: outOfRange,
      normal: normal,
      unflagged: unflagged,
    );
  }

  /// Out-of-range results grouped by panel, in display order.
  final Map<String, List<BiomarkerResponse>> outOfRangeByPanel;
  final List<BiomarkerResponse> normal;

  /// Results without a usable flag: listed only under "All".
  final List<BiomarkerResponse> unflagged;

  int get outOfRangeCount =>
      outOfRangeByPanel.values.fold(0, (sum, group) => sum + group.length);
  int get totalCount => outOfRangeCount + normal.length + unflagged.length;
  bool get isEmpty => totalCount == 0;

  /// "Out of range" when there is any, otherwise "All".
  ReportResultsTab get defaultTab =>
      outOfRangeCount > 0 ? ReportResultsTab.outOfRange : ReportResultsTab.all;

  /// Code of the first out-of-range card (the one expanded initially).
  String? get firstOutOfRangeCode =>
      outOfRangeByPanel.values.firstOrNull?.firstOrNull?.code;
}

/// Segmented results tabs and the selected list. The selection and the
/// expanded cards are owned by the caller so they survive scrolling and
/// refreshes.
class ReportResultsSection extends StatelessWidget {
  const ReportResultsSection({
    required this.reportId,
    required this.results,
    required this.selectedTab,
    required this.onTabChanged,
    required this.expandedCodes,
    required this.onToggleExpanded,
    required this.insightStatus,
    this.insight,
    super.key,
  });

  final String reportId;
  final ReportResults results;
  final ReportResultsTab selectedTab;
  final ValueChanged<ReportResultsTab> onTabChanged;
  final Set<String> expandedCodes;
  final ValueChanged<String> onToggleExpanded;
  final ReportInsightStatus insightStatus;
  final ReportInsightResponse? insight;

  static const double itemGap = 10;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    final List<Widget> content = switch (selectedTab) {
      ReportResultsTab.outOfRange =>
        results.outOfRangeCount == 0
            ? [_EmptyResults(message: l10n.reportNoOutOfRangeResults)]
            : _outOfRangeGroups(context),
      ReportResultsTab.normal =>
        results.normal.isEmpty
            ? [_EmptyResults(message: l10n.reportNoNormalResults)]
            : _compactGroup(l10n.reportWithinRange, results.normal, 'normal'),
      ReportResultsTab.all => [
        ..._outOfRangeGroups(context),
        if (results.normal.isNotEmpty)
          ..._compactGroup(l10n.reportWithinRange, results.normal, 'normal'),
        if (results.unflagged.isNotEmpty)
          ..._compactGroup(
            l10n.reportOtherResults,
            results.unflagged,
            'unflagged',
          ),
      ],
    };

    return Column(
      key: const ValueKey('report-results-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSegmentedTabs(
          key: const ValueKey('report-results-tabs'),
          labels: [
            l10n.reportTabOutOfRange(results.outOfRangeCount),
            l10n.reportTabNormal(results.normal.length),
            l10n.reportTabAll(results.totalCount),
          ],
          selectedIndex: selectedTab.index,
          onChanged: (index) => onTabChanged(ReportResultsTab.values[index]),
        ),
        for (final widget in content) ...[
          const SizedBox(height: itemGap),
          widget,
        ],
      ],
    );
  }

  List<Widget> _outOfRangeGroups(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final findings = distinctFindingsByCode(insight);
    return [
      for (final entry in results.outOfRangeByPanel.entries) ...[
        _GroupHeading(
          key: ValueKey('report-panel-heading-${entry.key}'),
          text: reportPanelLabel(entry.key, l10n),
        ),
        for (final biomarker in entry.value)
          OutOfRangeResultCard(
            reportId: reportId,
            biomarker: biomarker,
            insightStatus: insightStatus,
            expanded: expandedCodes.contains(biomarker.code),
            onToggle: () => onToggleExpanded(biomarker.code),
            explanation: matchingExplanation(insight, biomarker.code),
            distinctFinding: findings[biomarker.code],
            insightLanguage: insight?.language,
          ),
      ],
    ];
  }

  List<Widget> _compactGroup(
    String heading,
    List<BiomarkerResponse> biomarkers,
    String id,
  ) {
    return [
      _GroupHeading(key: ValueKey('report-list-heading-$id'), text: heading),
      CompactResultsList(
        key: ValueKey('report-compact-list-$id'),
        reportId: reportId,
        biomarkers: biomarkers,
      ),
    ];
  }
}

class _GroupHeading extends StatelessWidget {
  const _GroupHeading({required this.text, super.key});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsetsDirectional.only(top: 6, start: 2),
      child: Semantics(
        header: true,
        child: Text(
          bidiIsolate(text),
          style: AppTextStyles.label.copyWith(color: AppColors.textSecondary),
        ),
      ),
    );
  }
}

class _EmptyResults extends StatelessWidget {
  const _EmptyResults({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    return AppCard(
      key: const ValueKey('report-results-empty'),
      child: AppEmptyState(
        title: message,
        icon: Icons.checklist_rounded,
        dense: true,
      ),
    );
  }
}
