import 'package:flutter/foundation.dart';

// Grouping of dated items into list sections (reports by month, chat
// sessions by recency). Pure functions: no locale, no widgets.
//
// Both groupings list the newest items first. Items with the same date keep
// their input order, so an already sorted list keeps its order. Items without
// a date (the date callback returns null) come last, in input order. Dates
// are compared in local time (`toLocal()`; a local date is unchanged).

/// One month section. [month] is the first day of the month (local), or null
/// for the items without a date.
@immutable
class MonthGroup<T> {
  const MonthGroup({required this.month, required this.items});

  final DateTime? month;
  final List<T> items;
}

/// [items] grouped by the month of [dateOf], newest month first.
List<MonthGroup<T>> groupByMonth<T>(
  Iterable<T> items,
  DateTime? Function(T item) dateOf,
) {
  final (:dated, :undated) = _sortNewestFirst(items, dateOf);
  final groups = <MonthGroup<T>>[];
  for (final entry in dated) {
    final month = DateTime(entry.date.year, entry.date.month);
    if (groups.isEmpty || groups.last.month != month) {
      groups.add(MonthGroup(month: month, items: <T>[]));
    }
    groups.last.items.add(entry.item);
  }
  if (undated.isNotEmpty) {
    groups.add(MonthGroup(month: null, items: undated));
  }
  return groups;
}

/// Recency sections of a history list, in display order.
enum RecencyBucket {
  /// Today (and, against clock skew, any future date).
  today,

  /// The calendar day before today.
  yesterday,

  /// Two to seven calendar days ago.
  previous7Days,

  /// Older than seven days: one section per month ([RecencyGroup.month]).
  month,

  /// Items without a date.
  undated,
}

/// One recency section. [month] is set only for [RecencyBucket.month].
@immutable
class RecencyGroup<T> {
  const RecencyGroup({required this.bucket, required this.items, this.month});

  final RecencyBucket bucket;
  final DateTime? month;
  final List<T> items;
}

/// Whole calendar days from [date] to [now] in local time: 0 for today, 1 for
/// yesterday, negative for future dates. Daylight-saving safe.
int calendarDaysAgo(DateTime date, DateTime now) {
  final d = date.toLocal();
  final n = now.toLocal();
  return DateTime.utc(
    n.year,
    n.month,
    n.day,
  ).difference(DateTime.utc(d.year, d.month, d.day)).inDays;
}

/// [items] grouped into Today · Yesterday · Previous 7 days · one section
/// per older month · undated, relative to [now]. Empty sections are omitted.
List<RecencyGroup<T>> groupByRecency<T>(
  Iterable<T> items,
  DateTime? Function(T item) dateOf, {
  required DateTime now,
}) {
  final (:dated, :undated) = _sortNewestFirst(items, dateOf);
  final groups = <RecencyGroup<T>>[];
  for (final entry in dated) {
    final days = calendarDaysAgo(entry.date, now);
    final bucket = switch (days) {
      <= 0 => RecencyBucket.today,
      1 => RecencyBucket.yesterday,
      <= 7 => RecencyBucket.previous7Days,
      _ => RecencyBucket.month,
    };
    final month = bucket == RecencyBucket.month
        ? DateTime(entry.date.year, entry.date.month)
        : null;
    final last = groups.isEmpty ? null : groups.last;
    if (last == null || last.bucket != bucket || last.month != month) {
      groups.add(RecencyGroup(bucket: bucket, month: month, items: <T>[]));
    }
    groups.last.items.add(entry.item);
  }
  if (undated.isNotEmpty) {
    groups.add(RecencyGroup(bucket: RecencyBucket.undated, items: undated));
  }
  return groups;
}

({List<({DateTime date, T item})> dated, List<T> undated}) _sortNewestFirst<T>(
  Iterable<T> items,
  DateTime? Function(T item) dateOf,
) {
  final dated = <({int index, DateTime date, T item})>[];
  final undated = <T>[];
  var index = 0;
  for (final item in items) {
    final date = dateOf(item)?.toLocal();
    if (date == null) {
      undated.add(item);
    } else {
      dated.add((index: index, date: date, item: item));
    }
    index++;
  }
  dated.sort((a, b) {
    final byDate = b.date.compareTo(a.date);
    return byDate != 0 ? byDate : a.index.compareTo(b.index);
  });
  return (
    dated: [for (final e in dated) (date: e.date, item: e.item)],
    undated: undated,
  );
}
