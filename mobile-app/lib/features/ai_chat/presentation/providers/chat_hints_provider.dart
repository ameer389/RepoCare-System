import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../../../dashboard/presentation/widgets/dashboard_home_header.dart';
import '../../../meal_analysis/presentation/providers/meal_providers.dart';
import '../../../reports/data/models/get_medical_reports_response.dart';
import '../../../reports/presentation/providers/reports_providers.dart';
import '../../../reports/presentation/report_presentation.dart';

/// First name for the chat greeting, from the same source as the Dashboard
/// header (the Firebase session's display name). Null when unknown; never
/// throws. Recomputed when the signed-in account changes.
final chatFirstNameProvider = Provider.autoDispose<String?>((ref) {
  ref.watch(authStateChangesProvider);
  try {
    return dashboardFirstName(
      ref.read(authRepositoryProvider).getCurrentFirebaseSession()?.displayName,
    );
  } catch (_) {
    return null;
  }
});

/// The user's latest analysed report, for the "latest report" suggestion.
@immutable
class ChatReportHint {
  const ChatReportHint({required this.reportId, required this.name, this.date});

  final String reportId;
  final String name;

  /// Report date (or upload date), local.
  final DateTime? date;
}

/// The user's latest analysed meal, for the "last meal" suggestion.
@immutable
class ChatMealHint {
  const ChatMealHint({required this.mealId, this.calories});

  final String mealId;
  final int? calories;
}

/// What the chat shows about the user's own data: the suggestion card hints
/// and the report name of the header subtitle. Every field is optional: a
/// missing value means "still loading, failed or none", and the chat then
/// shows a generic hint.
@immutable
class ChatHints {
  const ChatHints({
    this.latestReport,
    this.healthScore,
    this.lastMeal,
    this.reportNames = const {},
  });

  static const empty = ChatHints();

  final ChatReportHint? latestReport;
  final int? healthScore;
  final ChatMealHint? lastMeal;

  /// Report names by id (to name the report a conversation is based on).
  final Map<String, String> reportNames;
}

/// Reads (never changes) the reports list, the dashboard health summary and
/// the meals history. Each source is read on its own and guarded, so a
/// loading or failed source only drops its hint and never affects the chat.
final chatHintsProvider = Provider.autoDispose<ChatHints>((ref) {
  var reports = const <MedicalReportSummary>[];
  try {
    reports =
        ref.watch(reportsControllerProvider).asData?.value.reports ?? const [];
  } catch (_) {}

  int? score;
  try {
    score = ref
        .watch(dashboardControllerProvider)
        .asData
        ?.value
        .healthSummary
        .healthScore;
  } catch (_) {}

  ChatMealHint? meal;
  try {
    final uid = ref.watch(mealUserIdProvider);
    final meals = uid == null
        ? null
        : ref.watch(mealHistoryProvider(uid)).asData?.value;
    final analysed = [...?meals?.where((m) => !m.failed)]
      ..sort((a, b) => b.createdAt.compareTo(a.createdAt));
    if (analysed.isNotEmpty) {
      meal = ChatMealHint(
        mealId: analysed.first.mealId,
        calories: analysed.first.estimatedCalories,
      );
    }
  } catch (_) {}

  return ChatHints(
    latestReport: latestAnalysedReport(reports),
    healthScore: score,
    lastMeal: meal,
    reportNames: {
      for (final report in reports)
        if (report.reportName.trim().isNotEmpty)
          report.reportId: report.reportName.trim(),
    },
  );
});

/// The newest completed report (by [reportListDate]); null when none.
/// Reports still processing, failed or unsupported cannot be explained yet.
ChatReportHint? latestAnalysedReport(List<MedicalReportSummary> reports) {
  ChatReportHint? latest;
  for (final report in reports) {
    if (report.status.trim().toUpperCase() != 'COMPLETED') continue;
    if (report.reportId.trim().isEmpty) continue;
    final date = reportListDate(report);
    final newer =
        latest == null ||
        (date != null && (latest.date == null || date.isAfter(latest.date!)));
    if (newer) {
      latest = ChatReportHint(
        reportId: report.reportId,
        name: report.reportName.trim(),
        date: date,
      );
    }
  }
  return latest;
}
