import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_meal_models.dart';

// Display rules for meal intelligence. Sentences are fixed templates filled
// with backend facts: they state what was recorded and observed, never a
// cause, a prediction or anything about doses.

String formatGrams(double grams, AppLocalizations l10n) =>
    l10n.mealsGrams(intl.NumberFormat('0', l10n.localeName).format(grams));

String formatMgDl(double value, AppLocalizations l10n) =>
    intl.NumberFormat('0', l10n.localeName).format(value);

String formatSigned(double value, AppLocalizations l10n) {
  final text = intl.NumberFormat('0', l10n.localeName).format(value.abs());
  if (text == intl.NumberFormat('0', l10n.localeName).format(0)) {
    return text;
  }
  return value > 0 ? '+$text' : '−$text';
}

String formatUnits(double units, AppLocalizations l10n) =>
    intl.NumberFormat('0.0#', l10n.localeName).format(units);

String formatClock(DateTime instant, AppLocalizations l10n) =>
    intl.DateFormat.jm(l10n.localeName).format(instant.toLocal());

String formatDateTime(DateTime instant, AppLocalizations l10n) =>
    intl.DateFormat.MMMd(l10n.localeName).add_jm().format(instant.toLocal());

String formatAgo(DateTime instant, DateTime now, AppLocalizations l10n) {
  final minutes = now.difference(instant).inMinutes;
  if (minutes < 1) {
    return l10n.mealsJustNow;
  }
  if (minutes < 120) {
    return l10n.mealsMinutesAgo(minutes);
  }
  return l10n.mealsHoursAgo(minutes ~/ 60);
}

String providerName(String? provider, AppLocalizations l10n) =>
    switch (provider) {
      'NIGHTSCOUT' => l10n.glucoseSourceNightscout,
      'CARELINK_CSV' => l10n.glucoseSourceCareLinkImport,
      _ => '—',
    };

String measurementLabel(String status, AppLocalizations l10n) =>
    switch (status) {
      'AWAITING_DATA' => l10n.mealsMeasurementAwaiting,
      'PARTIAL' => l10n.mealsMeasurementPartial,
      'AVAILABLE' => l10n.mealsMeasurementAvailable,
      _ => l10n.mealsMeasurementInsufficient,
    };

String? contextSentence(MealResponse response, AppLocalizations l10n) {
  switch (response.context) {
    case 'KNOWN_OVERLAP':
      return response.unknownTimeIntake
          ? l10n.mealsContextUnknownTime
          : response.priorIntake
          ? l10n.mealsContextPriorMeal
          : l10n.mealsContextOverlap;
    case 'UNKNOWN_CONTEXT':
      return l10n.mealsContextUnknown;
    case 'USER_REPORTED_FACTORS':
      return l10n.mealsContextFactors;
  }
  if (response.userReportedNoAdditionalFood) {
    return l10n.mealsContextNoFood;
  }
  return l10n.mealsContextUnverified;
}

String exclusionLabel(String? exclusion, AppLocalizations l10n) =>
    switch (exclusion) {
      null => l10n.mealsMilestoneComparable,
      'PENDING' => l10n.mealsMilestonePending,
      'MISSING' => l10n.mealsMilestoneMissing,
      'NO_BASELINE' => l10n.mealsMilestoneNoBaseline,
      'LOW_COVERAGE' => l10n.mealsMilestoneLowCoverage,
      'PRIOR_INTAKE' => l10n.mealsMilestonePrior,
      'AFTER_NEXT_INTAKE' => l10n.mealsMilestoneOverlap,
      'REPORTED_FACTOR' => l10n.mealsMilestoneFactor,
      _ => l10n.mealsMilestoneUnknown,
    };

// The factual summary of one occurrence.
List<String> insightSentences(MealResponse response, AppLocalizations l10n) {
  final log = response.log;
  final name = log.mealName ?? l10n.mealsUnnamed;
  final sentences = <String>[
    log.carbsGrams == null
        ? l10n.mealsInsightRecorded(name)
        : l10n.mealsInsightRecordedCarbs(
            name,
            formatGrams(log.carbsGrams!, l10n),
          ),
  ];
  final baseline = response.baseline;
  final usable = response.usable;
  final segment = usable ?? response.full;
  final peak = segment?.peak;
  if (baseline != null &&
      peak != null &&
      response.measurement != 'AWAITING_DATA') {
    final minutes = segment!.minutes.round();
    sentences.add(
      usable != null
          ? l10n.mealsInsightPeakBeforeNext(
              formatMgDl(baseline.mgDl, l10n),
              formatMgDl(peak.mgDl, l10n),
              minutes,
            )
          : l10n.mealsInsightPeak(
              formatMgDl(baseline.mgDl, l10n),
              formatMgDl(peak.mgDl, l10n),
              minutes,
            ),
    );
  }
  for (final insulin in response.insulin) {
    if (insulin.mealLinkedBoluses > 0) {
      sentences.add(
        l10n.mealsInsightMealBolus(
          insulin.mealLinkedBoluses,
          formatUnits(insulin.mealLinkedUnits, l10n),
          providerName(insulin.provider, l10n),
        ),
      );
    }
  }
  if (response.userReportedNoAdditionalFood) {
    sentences.add(l10n.mealsInsightNoFood);
  }
  return sentences;
}

// States the numerator, the denominator, the observation horizon and how many
// occasions were left out of the denominator.
String recurrenceSentence(MealRecurrence recurrence, AppLocalizations l10n) {
  final notCounted = recurrence.notEligible > 0
      ? ' ${l10n.mealsRecurrenceNotCounted(recurrence.notEligible)}'
      : '';
  final hours = recurrence.horizonHours;
  switch (recurrence.status) {
    case 'RECURRING':
      final base = recurrence.high
          ? l10n.mealsRecurringHigh(
              recurrence.affected,
              recurrence.eligible,
              hours,
            )
          : l10n.mealsRecurringLow(
              recurrence.affected,
              recurrence.eligible,
              hours,
            );
      // Only when it is true for every counted occasion.
      return recurrence.noAdditionalFoodReported == recurrence.affected
          ? '$base ${l10n.mealsRecurringNoFood}$notCounted'
          : '$base$notCounted';
    case 'NOT_RECURRING':
      return (recurrence.high
              ? l10n.mealsNotRecurringHigh(recurrence.eligible, hours)
              : l10n.mealsNotRecurringLow(recurrence.eligible, hours)) +
          notCounted;
  }
  return l10n.mealsRecurrenceInsufficient + notCounted;
}

TextStyle? mealBodyStyle(BuildContext context) =>
    Theme.of(context).textTheme.bodyMedium?.copyWith(
      color: AppColors.textPrimary,
      fontWeight: FontWeight.w600,
      height: 1.3,
    );

TextStyle? mealCaptionStyle(BuildContext context) =>
    Theme.of(context).textTheme.bodySmall?.copyWith(
      color: AppColors.textSecondary,
      fontWeight: FontWeight.w600,
      height: 1.3,
    );

TextStyle? mealTitleStyle(BuildContext context) => Theme.of(context)
    .textTheme
    .titleSmall
    ?.copyWith(color: AppColors.textPrimary, fontWeight: FontWeight.w800);
