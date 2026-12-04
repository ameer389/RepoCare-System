import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../core/theme/app_colors.dart';
import '../../../core/utils/date_grouping.dart';
import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';
import '../data/models/chat_models.dart';
import 'controllers/chat_controller.dart';
import 'providers/chat_hints_provider.dart';

/// Context types that point at one medical report.
const chatReportContextTypes = {'MEDICAL_REPORT', 'REPORT_INSIGHT'};

/// Icon of a context reference chip, by its `contextType`.
IconData chatContextIcon(String contextType) {
  return switch (contextType.toUpperCase()) {
    'MEDICAL_REPORT' || 'REPORT_INSIGHT' => Icons.description_outlined,
    'HEALTH_SUMMARY' => Icons.favorite_border_rounded,
    'MEAL_ANALYSIS' => Icons.restaurant_rounded,
    'HEALTH_ALERT' => Icons.notifications_none_rounded,
    _ => Icons.link_rounded,
  };
}

/// The user and assistant messages of [state] (system/tool rows dropped).
List<ChatMessage> chatVisibleMessages(ChatState state) {
  return state.session?.messages
          .where((m) => m.role == 'USER' || m.role == 'ASSISTANT')
          .toList(growable: false) ??
      const [];
}

/// The header subtitle when the conversation is based on a report, else
/// null (the default subtitle is shown).
///
/// The latest assistant message's report reference names the report. Before
/// any reply, a report context of the controller (set by a launch intent or
/// the "latest report" suggestion) names it through [hints], or generically.
String? chatReportContextLabel(
  ChatState state,
  ChatHints hints,
  AppLocalizations l10n,
) {
  final messages = chatVisibleMessages(state);
  final latestReply = messages.lastWhereOrNull((m) => m.role == 'ASSISTANT');
  final reference = latestReply?.contextReferences.firstWhereOrNull(
    (r) =>
        chatReportContextTypes.contains(r.contextType.toUpperCase()) &&
        r.label.trim().isNotEmpty,
  );
  if (reference != null) {
    return chatBasedOnReport(reference.label, l10n);
  }
  final id = state.contextId;
  if (chatReportContextTypes.contains(state.contextType) &&
      id != null &&
      id.isNotEmpty) {
    final name = hints.reportNames[id];
    return name == null
        ? l10n.chatContextReportGeneric
        : chatBasedOnReport(name, l10n);
  }
  return null;
}

/// A report name that already starts with the word "report" ("تقرير الدم
/// الكامل", "Report – lipids"): leading spaces and case are ignored.
final _startsWithReportWord = RegExp(
  r'^\s*(?:ال)?(?:تقرير|report)(?![\p{L}\p{N}])',
  caseSensitive: false,
  unicode: true,
);

/// How a report is named in the chat: "تقرير cbc4" / "Report cbc4", or the
/// name alone when it already starts with "تقرير" / "report", so it never
/// reads "تقرير تقرير الدم الكامل". The name is bidi-isolated.
String chatReportLabel(String name, AppLocalizations l10n) {
  final trimmed = name.trim();
  return _startsWithReportWord.hasMatch(trimmed)
      ? bidiIsolate(trimmed)
      : l10n.chatReportName(bidiIsolate(trimmed));
}

/// The header subtitle for a report: "يستند إلى تقرير cbc4" / "Based on
/// report cbc4", or "يستند إلى تقرير الدم الكامل" without a second "تقرير"
/// when the name already starts with it (same rule as [chatReportLabel]).
String chatBasedOnReport(String name, AppLocalizations l10n) {
  final trimmed = name.trim();
  return _startsWithReportWord.hasMatch(trimmed)
      ? l10n.chatContextBasedOn(bidiIsolate(trimmed))
      : l10n.chatContextBasedOnReport(bidiIsolate(trimmed));
}

/// One card of the "Try asking" grid.
@immutable
class ChatSuggestion {
  const ChatSuggestion({
    required this.question,
    required this.hint,
    required this.icon,
    required this.color,
    required this.tint,
    required this.border,
    required this.contextType,
    this.contextId,
  });

  /// Sent exactly as shown.
  final String question;
  final String hint;
  final IconData icon;
  final Color color;
  final Color tint;
  final Color border;
  final String contextType;
  final String? contextId;

  /// The launch intent that starts the chat with this question, the same
  /// path a [ChatLaunchIntent] from a report or the dashboard takes.
  ChatLaunchIntent toIntent() {
    final report = chatReportContextTypes.contains(contextType);
    return ChatLaunchIntent(
      question: question,
      contextType: contextType,
      contextId: contextId,
      reportId: report ? contextId : null,
    );
  }
}

/// The four suggestion cards, with hints from the user's data when
/// available and generic hints otherwise.
List<ChatSuggestion> chatSuggestions(AppLocalizations l10n, ChatHints hints) {
  final report = hints.latestReport;
  final score = hints.healthScore;
  final meal = hints.lastMeal;
  final calories = meal?.calories;
  return [
    ChatSuggestion(
      question: l10n.chatSuggestionReport,
      hint: report == null || report.name.isEmpty
          ? l10n.chatHintReportGeneric
          : [
              chatReportLabel(report.name, l10n),
              if (report.date != null)
                bidiIsolate(chatShortDate(report.date!, l10n.localeName)),
            ].join(' · '),
      icon: Icons.description_outlined,
      color: AppColors.brand,
      tint: AppColors.brandTint,
      border: AppColors.brandTintBorder,
      contextType: report == null ? 'GENERAL' : 'MEDICAL_REPORT',
      contextId: report?.reportId,
    ),
    ChatSuggestion(
      question: l10n.chatSuggestionScore,
      hint: score == null
          ? l10n.chatHintScoreGeneric
          : l10n.chatHintScore(score),
      icon: Icons.favorite_border_rounded,
      color: AppColors.high,
      tint: AppColors.highTint,
      border: AppColors.highTintBorder,
      contextType: 'HEALTH_SUMMARY',
    ),
    ChatSuggestion(
      question: l10n.chatSuggestionMeal,
      hint: calories == null
          ? l10n.chatHintMealGeneric
          : l10n.chatHintMeal(calories),
      icon: Icons.photo_camera_outlined,
      color: AppColors.normalText,
      tint: AppColors.normalTint,
      border: AppColors.normalTintBorder,
      contextType: meal == null ? 'GENERAL' : 'MEAL_ANALYSIS',
      contextId: meal?.mealId,
    ),
    ChatSuggestion(
      question: l10n.chatSuggestionHeartRate,
      hint: l10n.chatHintHeartRate,
      icon: Icons.monitor_heart_outlined,
      color: AppColors.fluctuating,
      tint: AppColors.fluctuatingTint,
      border: AppColors.fluctuatingTintBorder,
      contextType: 'GENERAL',
    ),
  ];
}

/// Day and month (`Sep 30`, `30 سبتمبر`); the year is added when it is not
/// the current one.
String chatShortDate(DateTime date, String localeName, {DateTime? now}) {
  final local = date.toLocal();
  final sameYear = local.year == (now ?? DateTime.now()).toLocal().year;
  return (sameYear
          ? intl.DateFormat.MMMd(localeName)
          : intl.DateFormat.yMMMd(localeName))
      .format(local);
}

/// Clock time (`3:58 PM`, `3:58 م`).
String chatTime(DateTime date, String localeName) {
  return intl.DateFormat.jm(localeName).format(date.toLocal());
}

/// The time of a history row: the clock time today, else a short date.
String chatHistoryTime(DateTime date, DateTime now, String localeName) {
  return calendarDaysAgo(date, now) <= 0
      ? chatTime(date, localeName)
      : chatShortDate(date, localeName, now: now);
}

/// The date a history session is listed under.
DateTime? chatSessionDate(ChatSessionSummary session) {
  return session.updatedAt ?? session.createdAt;
}

/// Title of a history section.
String chatRecencyTitle(RecencyGroup<Object?> group, AppLocalizations l10n) {
  return switch (group.bucket) {
    RecencyBucket.today => l10n.chatHistoryToday,
    RecencyBucket.yesterday => l10n.chatHistoryYesterday,
    RecencyBucket.previous7Days => l10n.chatHistoryPrevious7Days,
    RecencyBucket.month => bidiIsolate(
      intl.DateFormat.yMMMM(l10n.localeName).format(group.month!),
    ),
    RecencyBucket.undated => l10n.reportsNoDate,
  };
}

extension<T> on Iterable<T> {
  T? firstWhereOrNull(bool Function(T) test) {
    for (final e in this) {
      if (test(e)) return e;
    }
    return null;
  }

  T? lastWhereOrNull(bool Function(T) test) {
    T? found;
    for (final e in this) {
      if (test(e)) found = e;
    }
    return found;
  }
}

/// Titles the backend gives a session it has not named yet.
const _defaultChatTitles = {'', 'new chat', 'محادثة جديدة'};

/// Whether [title] is empty or a placeholder ("New chat" / "محادثة جديدة",
/// any case, surrounding spaces ignored) rather than a real name. Such a
/// title is never shown: the session's last message stands in for it.
bool isDefaultChatTitle(String title) => _defaultChatTitles.contains(
  title.trim().replaceAll(RegExp(r'\s+'), ' ').toLowerCase(),
);
