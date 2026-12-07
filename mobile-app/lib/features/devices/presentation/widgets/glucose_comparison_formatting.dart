import 'package:intl/intl.dart' as intl;

import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_comparison_models.dart';
import '../../data/models/glucose_data_models.dart';
import 'glucose_history_section.dart' show providerLabel;

// Display formatting of period comparisons. Every number comes from the
// backend; this only rounds and fills the localized templates. Changes are A
// minus B, percentages have one decimal and differences of percentages are
// percentage points, never relative percentages.
class ComparisonFormat {
  ComparisonFormat(this.l10n)
    : _one = intl.NumberFormat('0.0', l10n.localeName),
      _whole = intl.NumberFormat('0', l10n.localeName),
      _date = intl.DateFormat.yMMMd(l10n.localeName);

  final AppLocalizations l10n;
  final intl.NumberFormat _one;
  final intl.NumberFormat _whole;
  final intl.DateFormat _date;

  String percent(double value) => '${_one.format(value)}%';
  String whole(double value) => _whole.format(value);
  String oneDecimal(double value) => _one.format(value);
  String date(DateTime value) => _date.format(value);
  String range(DateTime start, DateTime end) =>
      l10n.glucoseAnalyticsPeriod(date(start), date(end));

  // "+8.0" / "−1.2" / "0.0".
  String signed(double value, {int decimals = 1}) {
    final format = decimals == 0 ? _whole : _one;
    final text = format.format(value.abs());
    if (text == format.format(0)) {
      return text;
    }
    return value > 0 ? '+$text' : '−$text';
  }

  String period(String? label) => label == 'A'
      ? l10n.glucoseCompareShortA
      : label == 'B'
      ? l10n.glucoseCompareShortB
      : l10n.glucoseCompareShortBoth;
}

// The factual sentence of one backend note, or null for an unknown code.
String? comparisonNoteText(ComparisonNote note, ComparisonFormat f) {
  final l10n = f.l10n;
  final a = note.a;
  final b = note.b;
  final d = note.difference;
  switch (note.code) {
    case 'TIR_ROSE' || 'TIR_FELL' || 'TIR_SIMILAR':
      if (a == null || b == null || d == null) {
        return null;
      }
      final args = (f.percent(b), f.percent(a), f.signed(d));
      return switch (note.code) {
        'TIR_ROSE' => l10n.glucoseCompareNoteTirRose(args.$1, args.$2, args.$3),
        'TIR_FELL' => l10n.glucoseCompareNoteTirFell(args.$1, args.$2, args.$3),
        _ => l10n.glucoseCompareNoteTirSimilar(args.$2, args.$1, args.$3),
      };
    case 'TBR_ROSE':
      return a == null || b == null
          ? null
          : l10n.glucoseCompareNoteTbrRose(f.percent(b), f.percent(a));
    case 'TBR_FELL':
      return a == null || b == null
          ? null
          : l10n.glucoseCompareNoteTbrFell(f.percent(b), f.percent(a));
    case 'VERY_LOW_ROSE':
      return a == null || b == null
          ? null
          : l10n.glucoseCompareNoteVeryLowRose(f.percent(b), f.percent(a));
    case 'NOT_REPRESENTATIVE':
      return note.period == null
          ? l10n.glucoseCompareLimitNotRepresentativeBoth
          : l10n.glucoseCompareLimitNotRepresentative(f.period(note.period));
    case 'LOW_COVERAGE':
      return a == null
          ? null
          : l10n.glucoseCompareLimitLowCoverage(
              f.period(note.period),
              f.percent(a),
            );
    case 'FEWER_DAYS_OBSERVED':
      return a == null || b == null
          ? null
          : l10n.glucoseCompareLimitFewerDays(
              f.period(note.period),
              f.oneDecimal(a),
              f.oneDecimal(b),
            );
    case 'COVERAGE_DIFFERS':
      return a == null || b == null
          ? null
          : l10n.glucoseCompareLimitCoverageDiffers(f.percent(a), f.percent(b));
    case 'PARTIAL_PERIOD':
      return l10n.glucoseCompareLimitPartial(f.period(note.period));
    case 'IRREGULAR_CADENCE':
      return l10n.glucoseCompareLimitIrregular(f.period(note.period));
  }
  return null;
}

// "Nightscout" / "CareLink CSV import", numbered when one account has
// several sources of the same provider.
String comparisonSourceLabel(
  GlucoseDataProvider provider,
  String? sourceId,
  List<GlucoseSourceSummary> sources,
  AppLocalizations l10n,
) {
  final label = providerLabel(provider, l10n);
  final same = sources.where((s) => s.provider == provider).toList();
  if (same.length < 2 || sourceId == null) {
    return label;
  }
  final index = same.indexWhere((s) => s.sourceId == sourceId);
  return index < 0
      ? label
      : l10n.glucoseCompareSourceNumbered(label, index + 1);
}

String hourLabel(int hour) => '${hour.toString().padLeft(2, '0')}:00';
