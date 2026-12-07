import 'package:intl/intl.dart' as intl;

import '../../l10n/app_localizations.dart';
import '../widgets/bidi_text.dart';
import 'date_grouping.dart';

// Localized headings of the recency sections built by `groupByRecency`
// (chat history, alerts, recent meals).

/// Title of a recency section: Today · Yesterday · Previous 7 days · the
/// month (`November 2026`, isolated) · No date.
String recencyGroupTitle(RecencyGroup<Object?> group, AppLocalizations l10n) {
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

/// Stable id of a recency section for widget keys (`today`, `yesterday`,
/// `previous7Days`, `month-2026-11`, `undated`).
String recencyGroupId(RecencyGroup<Object?> group) {
  final month = group.month;
  return month == null
      ? group.bucket.name
      : 'month-${month.year}-${month.month.toString().padLeft(2, '0')}';
}
