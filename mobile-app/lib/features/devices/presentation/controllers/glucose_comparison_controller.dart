import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/glucose_comparison_models.dart';
import '../providers/nightscout_providers.dart';

// The three in-feature views of Glucose Insights.
enum GlucoseInsightsTab { overview, trends, meals }

// The selected view; kept while the user opens details and comes back, and
// reset when another account signs in.
class GlucoseInsightsTabController extends Notifier<GlucoseInsightsTab> {
  @override
  GlucoseInsightsTab build() {
    ref.watch(nightscoutUserIdProvider);
    return GlucoseInsightsTab.overview;
  }

  void select(GlucoseInsightsTab tab) => state = tab;
}

// Custom periods may start at most this long ago (the backend limit).
const comparisonMaxAgeDays = 1095;
const comparisonDefaultDays = 7;

// What the user chose on the comparison screen.
class ComparisonSelection {
  const ComparisonSelection({
    this.days = comparisonDefaultDays,
    this.custom = false,
    this.aStart,
    this.bStart,
    this.source = 'AUTO',
    this.sourceId,
  });

  final int days;
  final bool custom;
  // Custom mode: first local dates of A (selected) and B (reference).
  final DateTime? aStart;
  final DateTime? bStart;
  // AUTO, NIGHTSCOUT or CARELINK_CSV, and optionally one exact source.
  final String source;
  final String? sourceId;

  DateTime? get aEnd => aStart?.add(Duration(days: days - 1));
  DateTime? get bEnd => bStart?.add(Duration(days: days - 1));

  ComparisonSelection copyWith({
    int? days,
    bool? custom,
    DateTime? aStart,
    DateTime? bStart,
    String? source,
    String? sourceId,
    bool clearSourceId = false,
  }) {
    return ComparisonSelection(
      days: days ?? this.days,
      custom: custom ?? this.custom,
      aStart: aStart ?? this.aStart,
      bStart: bStart ?? this.bStart,
      source: source ?? this.source,
      sourceId: clearSourceId ? null : sourceId ?? this.sourceId,
    );
  }

  // Why the custom dates cannot be compared yet; null when they can. The
  // backend checks the same rules in the requested zone.
  ComparisonProblem? problem(DateTime today) {
    if (!custom) {
      return null;
    }
    final a = aStart;
    final b = bStart;
    if (a == null || b == null) {
      return ComparisonProblem.missingDates;
    }
    final last = _day(today);
    if (_day(aEnd!).isAfter(last)) {
      return ComparisonProblem.aInFuture;
    }
    if (_day(bEnd!).isAfter(last)) {
      return ComparisonProblem.bInFuture;
    }
    if (!_day(aEnd!).isBefore(_day(b)) && !_day(bEnd!).isBefore(_day(a))) {
      return ComparisonProblem.overlap;
    }
    return null;
  }

  // The request for [timeZone], or null while the dates are not valid.
  GlucoseComparisonRequest? request(String timeZone, DateTime today) {
    if (problem(today) != null) {
      return null;
    }
    return GlucoseComparisonRequest(
      days: days,
      timeZone: timeZone,
      aStart: custom ? _day(aStart!) : null,
      bStart: custom ? _day(bStart!) : null,
      source: source,
      sourceId: source == 'AUTO' ? null : sourceId,
    );
  }
}

enum ComparisonProblem { missingDates, aInFuture, bInFuture, overlap }

DateTime _day(DateTime value) => DateTime(value.year, value.month, value.day);

class ComparisonSelectionController extends Notifier<ComparisonSelection> {
  @override
  ComparisonSelection build() {
    ref.watch(nightscoutUserIdProvider);
    return const ComparisonSelection();
  }

  // Opened from Trends: keep its period length and source.
  void useContext({required int days, required String source}) {
    state = ComparisonSelection(days: days, source: source);
  }

  void selectDays(int days, DateTime today) {
    var next = state.copyWith(days: days);
    if (next.custom) {
      // A start that would now end after today moves back to the last valid
      // start; it is never moved silently in any other way.
      final latest = _day(today).subtract(Duration(days: days - 1));
      next = next.copyWith(
        aStart: next.aStart != null && next.aStart!.isAfter(latest)
            ? latest
            : null,
        bStart: next.bStart != null && next.bStart!.isAfter(latest)
            ? latest
            : null,
      );
    }
    state = next;
  }

  // Custom mode starts from the automatic periods ending today.
  void setCustom(bool custom, DateTime today) {
    if (!custom) {
      state = state.copyWith(custom: false);
      return;
    }
    final a = _day(today).subtract(Duration(days: state.days - 1));
    state = state.copyWith(
      custom: true,
      aStart: state.aStart ?? a,
      bStart: state.bStart ?? a.subtract(Duration(days: state.days)),
    );
  }

  void setAStart(DateTime date) => state = state.copyWith(aStart: _day(date));

  void setBStart(DateTime date) => state = state.copyWith(bStart: _day(date));

  void selectSource(String source, {String? sourceId}) {
    state = state.copyWith(
      source: source,
      sourceId: sourceId,
      clearSourceId: sourceId == null,
    );
  }
}
