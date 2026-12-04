import 'package:flutter/painting.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/widgets/app_range_bar.dart';
import '../../../core/widgets/app_status_chip.dart';
import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';
import '../../ai_chat/presentation/controllers/chat_controller.dart';
import '../data/models/biomarker_response.dart';
import '../data/models/report_insight_response.dart';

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
