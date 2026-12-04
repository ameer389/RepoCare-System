import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/widgets/app_range_bar.dart';
import '../../../core/widgets/app_status_chip.dart';
import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';
import '../../ai_chat/presentation/controllers/chat_controller.dart';
import '../data/models/biomarker_response.dart';
import '../data/models/get_medical_reports_response.dart';
import '../data/models/report_insight_response.dart';
import 'report_formatting.dart';

// Presentation rules shared by the report details and biomarker details
// screens. They decide only what is shown and where; every flag, range and
// status comes from the backend unchanged.

/// Whether a biomarker is shown at all: placeholders without a value are not.
bool shouldDisplayBiomarker(BiomarkerResponse biomarker) {
  return biomarker.value != null;
}

/// Whether the backend sent a reference the screens can print.
bool hasUsableReferenceInfo(BiomarkerResponse biomarker) {
  final min = biomarker.referenceMin;
  final max = biomarker.referenceMax;

  return switch (biomarker.referenceRule.toUpperCase()) {
    'RANGE' when min != null && max != null && max > min => true,
    'LT' || 'LTE' when max != null => true,
    'GT' || 'GTE' when min != null => true,
    _ => false,
  };
}

/// Whether a range bar may be drawn for this biomarker. The report screens
/// show the bar only when this is true (never a zones-only bar).
bool shouldShowRangeIndicator(BiomarkerResponse biomarker) {
  return AppRangeBarMath.canPlaceMarker(
    value: biomarker.value,
    referenceMin: biomarker.referenceMin,
    referenceMax: biomarker.referenceMax,
    referenceRule: biomarker.referenceRule,
    valueComparator: biomarker.valueComparator,
  );
}

/// Displayed biomarkers grouped by panel (in order of first appearance);
/// within a panel, results with a usable reference come first, then by the
/// backend `order`.
Map<String, List<BiomarkerResponse>> groupBiomarkersByPanel(
  List<BiomarkerResponse> biomarkers,
) {
  final grouped = <String, List<BiomarkerResponse>>{};

  for (final biomarker in biomarkers) {
    if (!shouldDisplayBiomarker(biomarker)) {
      continue;
    }

    grouped.putIfAbsent(biomarker.panelType, () => []).add(biomarker);
  }

  for (final group in grouped.values) {
    group.sort((a, b) {
      final aCategory = hasUsableReferenceInfo(a) ? 0 : 1;
      final bCategory = hasUsableReferenceInfo(b) ? 0 : 1;
      final categoryComparison = aCategory.compareTo(bCategory);

      if (categoryComparison != 0) {
        return categoryComparison;
      }

      return a.order.compareTo(b.order);
    });
  }

  return grouped;
}

/// The displayed biomarker with [biomarkerCode], or null.
BiomarkerResponse? findDisplayableBiomarker(
  List<BiomarkerResponse> biomarkers,
  String biomarkerCode,
) {
  for (final biomarker in biomarkers) {
    if (biomarker.code == biomarkerCode && shouldDisplayBiomarker(biomarker)) {
      return biomarker;
    }
  }

  return null;
}

/// The first backend abnormal finding for [biomarkerCode], or null.
AbnormalFindingResponse? matchingFinding(
  ReportInsightResponse? insight,
  String biomarkerCode,
) {
  if (insight == null) {
    return null;
  }

  for (final finding in insight.abnormalFindings) {
    if (finding.biomarkerCode == biomarkerCode) {
      return finding;
    }
  }

  return null;
}

/// The backend explanation for [biomarkerCode], or null.
BiomarkerExplanationResponse? matchingExplanation(
  ReportInsightResponse? insight,
  String biomarkerCode,
) {
  if (insight == null) return null;
  for (final explanation in insight.biomarkerExplanations) {
    if (explanation.code == biomarkerCode) return explanation;
  }
  return null;
}

/// Abnormal findings by biomarker code, leaving out a finding whose message
/// is already the matching explanation's meaning (so no text shows twice).
Map<String, AbnormalFindingResponse> distinctFindingsByCode(
  ReportInsightResponse? insight,
) {
  if (insight == null) return const {};
  return {
    for (final finding in insight.abnormalFindings)
      if (!insight.biomarkerExplanations.any(
        (explanation) =>
            explanation.code == finding.biomarkerCode &&
            explanation.meaning == finding.message,
      ))
        finding.biomarkerCode: finding,
  };
}

/// The "what your result may mean" text: the explanation's meaning when
/// present, otherwise the matching abnormal finding's message; null if none.
String? biomarkerInsightMessage({
  BiomarkerExplanationResponse? explanation,
  AbnormalFindingResponse? finding,
}) {
  final meaning = explanation?.meaning.trim();
  if (meaning != null && meaning.isNotEmpty) return meaning;
  final message = finding?.message.trim();
  return message != null && message.isNotEmpty ? message : null;
}

/// Counts of the three backend flags the summary shows. Any other flag
/// (or none) is not counted in a status.
typedef ReportFlagCounts = ({int normal, int high, int low});

ReportFlagCounts reportFlagCounts(Iterable<BiomarkerResponse> items) {
  var normal = 0;
  var high = 0;
  var low = 0;

  for (final item in items) {
    switch (item.flag?.toUpperCase()) {
      case 'NORMAL':
        normal += 1;
      case 'HIGH':
        high += 1;
      case 'LOW':
        low += 1;
    }
  }

  return (normal: normal, high: high, low: low);
}

/// Which results list a biomarker belongs to on the report screen.
enum ReportResultCategory {
  /// A backend flag other than NORMAL (HIGH, LOW, or any other value).
  outOfRange,

  /// Flag NORMAL.
  normal,

  /// No flag, an empty flag or `UNKNOWN`: shown only under "All".
  unflagged,
}

ReportResultCategory reportResultCategory(BiomarkerResponse biomarker) {
  final flag = biomarker.flag?.trim().toUpperCase();
  if (flag == null || flag.isEmpty || flag == 'UNKNOWN') {
    return ReportResultCategory.unflagged;
  }
  return flag == 'NORMAL'
      ? ReportResultCategory.normal
      : ReportResultCategory.outOfRange;
}

/// Value colour of a result: the flag's text tone, ink when neutral.
Color reportValueColor(String? flag) {
  return switch (AppStatusChip.toneForFlag(flag)) {
    AppStatusTone.high => AppColors.highText,
    AppStatusTone.low => AppColors.lowText,
    AppStatusTone.normal => AppColors.normalText,
    _ => AppColors.ink,
  };
}

/// Status chip tone of a backend report status.
AppStatusTone reportStatusTone(String status) {
  return switch (status.toUpperCase()) {
    'COMPLETED' => AppStatusTone.normal,
    'PROCESSING' => AppStatusTone.info,
    'FAILED' => AppStatusTone.high,
    'UNSUPPORTED' => AppStatusTone.low,
    _ => AppStatusTone.neutral,
  };
}

/// Chat opened from "Ask about this report".
ChatLaunchIntent reportChatIntent(AppLocalizations l10n, String reportId) {
  return ChatLaunchIntent(
    question: l10n.chatReportQuestion,
    contextType: 'MEDICAL_REPORT',
    contextId: reportId,
    reportId: reportId,
    biomarkerCode: '',
    biomarkerName: '',
  );
}

/// The short chat question for one biomarker, chosen by its backend flag
/// ("What does my high Hemoglobin result mean?"). The name is bidi-isolated
/// so an English name keeps its order inside an Arabic question.
String biomarkerChatQuestion(
  AppLocalizations l10n, {
  required String name,
  required String? flag,
}) {
  final isolated = bidiIsolate(name);
  return switch (AppStatusChip.toneForFlag(flag)) {
    AppStatusTone.high => l10n.chatBiomarkerHighQuestion(isolated),
    AppStatusTone.low => l10n.chatBiomarkerLowQuestion(isolated),
    _ => l10n.chatBiomarkerResultQuestion(isolated),
  };
}

/// Chat opened for one biomarker: the dashboard's "What does it mean?", the
/// out-of-range card's "Ask about this result" and the biomarker details'
/// "Ask about this". Asks [biomarkerChatQuestion] in the report insight
/// context when the insight is available, otherwise in the report context.
ChatLaunchIntent biomarkerChatIntent(
  AppLocalizations l10n, {
  required String reportId,
  required String code,
  required String displayName,
  required String? flag,
  required bool insightAvailable,
}) {
  final name = displayName.trim().isNotEmpty ? displayName : code;
  return ChatLaunchIntent(
    question: biomarkerChatQuestion(l10n, name: name, flag: flag),
    contextType: insightAvailable ? 'REPORT_INSIGHT' : 'MEDICAL_REPORT',
    contextId: reportId,
    reportId: reportId,
    biomarkerCode: code,
    biomarkerName: name,
  );
}

// ---- Panel identity (reports list, upload, any panel icon) ----

/// Icon and colours that identify one report / panel type on every screen
/// that shows a panel icon. Built only from [AppColors]; it says nothing
/// about the results themselves.
@immutable
class ReportPanelIdentity {
  const ReportPanelIdentity({
    required this.icon,
    required this.tint,
    required this.color,
  });

  final IconData icon;

  /// Icon tile background.
  final Color tint;

  /// Icon colour.
  final Color color;

  @override
  bool operator ==(Object other) =>
      other is ReportPanelIdentity &&
      other.icon == icon &&
      other.tint == tint &&
      other.color == color;

  @override
  int get hashCode => Object.hash(icon, tint, color);
}

/// The identity of a backend panel / report type. `MIXED`, empty and
/// unknown values share the neutral "layers" identity.
ReportPanelIdentity reportPanelIdentity(String panelType) {
  return switch (panelType.trim().toUpperCase()) {
    'CBC' => const ReportPanelIdentity(
      icon: Icons.bloodtype_outlined,
      tint: AppColors.highTint,
      color: AppColors.highText,
    ),
    'LIPID_PROFILE' => const ReportPanelIdentity(
      icon: Icons.monitor_heart_outlined,
      tint: AppColors.lowTint,
      color: AppColors.lowText,
    ),
    'BLOOD_GLUCOSE' || 'GLUCOSE' => const ReportPanelIdentity(
      icon: Icons.water_drop_outlined,
      tint: AppColors.fluctuatingTint,
      color: AppColors.fluctuatingText,
    ),
    'KFT' => const ReportPanelIdentity(
      icon: Icons.waves_outlined,
      tint: AppColors.brandTint,
      color: AppColors.brand,
    ),
    'LFT' => const ReportPanelIdentity(
      icon: Icons.science_outlined,
      tint: AppColors.normalTint,
      color: AppColors.normalText,
    ),
    _ => const ReportPanelIdentity(
      icon: Icons.layers_outlined,
      tint: AppColors.neutralTint,
      color: AppColors.textSecondary,
    ),
  };
}

// ---- Reports list ----

/// The panels a report covers, normalized (trimmed, upper case) and without
/// duplicates: the backend's detected panels (leaving out `MIXED`) when it
/// sent any, otherwise the report type chosen at upload. Empty only when
/// both are empty.
List<String> reportSummaryPanels(MedicalReportSummary report) {
  final detected = <String>[];
  for (final type in report.detectedReportTypes) {
    final normalized = type.trim().toUpperCase();
    if (normalized.isEmpty || normalized == 'MIXED') continue;
    if (!detected.contains(normalized)) detected.add(normalized);
  }
  if (detected.isNotEmpty) return detected;

  final type = report.reportType.trim().toUpperCase();
  return type.isEmpty ? const [] : [type];
}

/// The distinct panels of [reports], in order of first appearance.
List<String> reportListPanels(Iterable<MedicalReportSummary> reports) {
  final panels = <String>[];
  for (final report in reports) {
    for (final panel in reportSummaryPanels(report)) {
      if (!panels.contains(panel)) panels.add(panel);
    }
  }
  return panels;
}

/// Whether [report] matches the panel filter [panel] (null = all).
bool reportMatchesPanel(MedicalReportSummary report, String? panel) {
  if (panel == null) return true;
  return reportSummaryPanels(report).contains(panel);
}

/// The date a report is listed under: its report date, or the upload time
/// when the report date is missing or unparsable; null when neither parses.
/// Upload timestamps are converted to local time.
DateTime? reportListDate(MedicalReportSummary report) {
  final reportDate = DateTime.tryParse(report.reportDate.trim());
  if (reportDate != null) return reportDate;
  return DateTime.tryParse(report.uploadedAt.trim())?.toLocal();
}

/// One month of the reports list. [month] is the first day of the month, or
/// null for reports without a usable date.
@immutable
class ReportMonthGroup {
  const ReportMonthGroup({required this.month, required this.reports});

  final DateTime? month;
  final List<MedicalReportSummary> reports;
}

/// [reports] grouped by the month of [reportListDate], newest month first.
/// Inside a month, newer dates come first and reports with the same date
/// keep the backend order (so an already sorted list is unchanged).
/// Reports without a usable date come last, in backend order.
List<ReportMonthGroup> groupReportsByMonth(List<MedicalReportSummary> reports) {
  final dated = <({int index, DateTime date, MedicalReportSummary report})>[];
  final undated = <MedicalReportSummary>[];

  for (var i = 0; i < reports.length; i++) {
    final date = reportListDate(reports[i]);
    if (date == null) {
      undated.add(reports[i]);
    } else {
      dated.add((index: i, date: date, report: reports[i]));
    }
  }

  dated.sort((a, b) {
    final byDate = b.date.compareTo(a.date);
    return byDate != 0 ? byDate : a.index.compareTo(b.index);
  });

  final groups = <ReportMonthGroup>[];
  for (final entry in dated) {
    final month = DateTime(entry.date.year, entry.date.month);
    if (groups.isEmpty || groups.last.month != month) {
      groups.add(ReportMonthGroup(month: month, reports: []));
    }
    groups.last.reports.add(entry.report);
  }
  if (undated.isNotEmpty) {
    groups.add(ReportMonthGroup(month: null, reports: undated));
  }
  return groups;
}

/// The panels line under a report name in the list: the detected panels,
/// or the localized report type when none were detected (older reports).
/// Null when it would add nothing: an unsupported report, no panel, or a
/// single panel the name already states (its label anywhere in the name, or
/// its code as a whole word: "CBC report" states CBC, "cbc4" does not).
List<String>? reportListPanelLabels(
  MedicalReportSummary report,
  AppLocalizations l10n,
) {
  if (report.status.trim().toUpperCase() == 'UNSUPPORTED') return null;
  final panels = reportSummaryPanels(report);
  if (panels.isEmpty) return null;
  final labels = [for (final panel in panels) reportPanelLabel(panel, l10n)];
  if (panels.length > 1) return labels;

  final name = report.reportName.trim();
  if (name.isEmpty) return null;
  final label = labels.single.trim().toLowerCase();
  final saysIt =
      (label.isNotEmpty && name.toLowerCase().contains(label)) ||
      _containsWord(name, panels.single);
  return saysIt ? null : labels;
}

/// Whether [word] occurs in [text] (ignoring case) not directly next to
/// another letter or digit.
bool _containsWord(String text, String word) {
  if (word.isEmpty) return false;
  return RegExp(
    r'(?<![\p{L}\p{N}])' + RegExp.escape(word) + r'(?![\p{L}\p{N}])',
    caseSensitive: false,
    unicode: true,
  ).hasMatch(text);
}

/// The name shown for a report: the backend name, or its panel labels
/// joined with ` · ` when the name is empty.
String reportDisplayName(MedicalReportSummary report, AppLocalizations l10n) {
  final name = report.reportName.trim();
  if (name.isNotEmpty) return name;
  final panels = reportSummaryPanels(report);
  if (panels.isEmpty) return reportPanelLabel(report.reportType, l10n);
  return panels.map((panel) => reportPanelLabel(panel, l10n)).join(' · ');
}
