import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/presentation/trend_presentation.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../../core/widgets/widget_test_harness.dart';

final ar = lookupAppLocalizations(const Locale('ar'));

Trend _trend(String unit, double first, double last) => Trend(
  trendId: 'biomarker:X',
  category: 'BIOMARKER',
  name: 'X',
  code: 'X',
  unit: unit,
  direction: TrendDirection.stable,
  points: [
    for (final (value, date) in [
      (first, DateTime(2026, 8, 20)),
      (last, DateTime(2026, 9, 20)),
    ])
      TrendPoint(
        value: value,
        unit: unit,
        recordedDate: date,
        sourceType: 'MEDICAL_REPORT',
        sourceId: null,
        flag: null,
        quality: null,
      ),
  ],
  summary: const TrendSummary(title: 't', message: 'm'),
);

/// Left edge of [part]'s first occurrence at or after [from] in the laid-out
/// paragraph [finder] renders [text] into.
double _left(
  WidgetTester tester,
  Finder finder,
  String text,
  String part, [
  int from = 0,
]) {
  final start = text.indexOf(part, from);
  expect(start, isNonNegative, reason: '"$part" not in sentence');
  return textRangeX(tester, finder, start, start + part.length).$1;
}

void main() {
  setUpAll(() => initializeDateFormatting('ar'));

  // With the isolates (normal engines) and without them (engines that drop
  // isolate controls): the LTR marks keep the order either way.
  for (final stripIsolates in [false, true]) {
    final label = stripIsolates ? ' (isolates ignored)' : '';

    testWidgets('"من 12.3% إلى 12%" keeps each value in order$label', (
      tester,
    ) async {
      var text = trendChangeSentence(_trend('%', 12.3, 12), ar);
      if (stripIsolates) text = text.replaceAll(RegExp('[\u2066\u2069]'), '');
      const key = ValueKey('sentence');
      await pumpComponent(
        tester,
        Text(text, key: key),
        direction: TextDirection.rtl,
      );
      final f = find.byKey(key);
      final firstValue = text.indexOf('12.3');
      final secondValue = text.indexOf('12%', firstValue + 4);
      // "12.3%": the number left of its "%".
      expect(
        _left(tester, f, text, '12.3'),
        lessThan(_left(tester, f, text, '%', firstValue)),
      );
      // "12%": the number left of its "%".
      expect(
        textRangeX(tester, f, secondValue, secondValue + 2).$1,
        lessThan(textRangeX(tester, f, secondValue + 2, secondValue + 3).$1),
      );
      // RTL sentence: the first value is read first, i.e. further right.
      expect(
        _left(tester, f, text, '12.3'),
        greaterThan(textRangeX(tester, f, secondValue, secondValue + 2).$1),
      );
    });

    testWidgets('"من 33 g/dL إلى 37.5 g/dL" keeps each value in order$label', (
      tester,
    ) async {
      var text = trendChangeSentence(_trend('g/dL', 33, 37.5), ar);
      if (stripIsolates) text = text.replaceAll(RegExp('[\u2066\u2069]'), '');
      const key = ValueKey('sentence');
      await pumpComponent(
        tester,
        Text(text, key: key),
        direction: TextDirection.rtl,
      );
      final f = find.byKey(key);
      final first = text.indexOf('33');
      final second = text.indexOf('37.5');
      expect(
        _left(tester, f, text, '33'),
        lessThan(_left(tester, f, text, 'g/dL', first)),
      );
      expect(
        _left(tester, f, text, '37.5'),
        lessThan(_left(tester, f, text, 'g/dL', second)),
      );
      expect(
        _left(tester, f, text, '33'),
        greaterThan(_left(tester, f, text, 'g/dL', second)),
      );
    });
  }
}
