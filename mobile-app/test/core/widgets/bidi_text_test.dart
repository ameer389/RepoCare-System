import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/bidi_text.dart';

import 'widget_test_harness.dart';

void main() {
  test('bidiIsolate wraps text in FSI … PDI', () {
    expect(
      bidiIsolate('mg/dL'),
      '${kFirstStrongIsolate}mg/dL$kPopDirectionalIsolate',
    );
    expect(bidiIsolate('20/11/2026').codeUnits.first, 0x2068);
    expect(bidiIsolate('20/11/2026').codeUnits.last, 0x2069);
  });

  test('bidiLtrIsolate wraps text in LRI … PDI', () {
    expect(bidiLtrIsolate('2.9 – 4.2 %'), '\u20662.9 – 4.2 %\u2069');
    expect(bidiLtrIsolate(''), '');
  });

  test('bidiIsolate leaves empty strings alone', () {
    expect(bidiIsolate(''), '');
  });

  test('BidiSegment isolates only isolated segments', () {
    const text = BidiText([
      BidiSegment('مرتفع: '),
      BidiSegment.isolated('1315 mg/dL'),
    ]);
    expect(
      text.plainText,
      'مرتفع: ${kFirstStrongIsolate}1315 mg/dL$kPopDirectionalIsolate',
    );
  });

  for (final direction in bothDirections) {
    testWidgets('BidiText renders isolated spans in ${direction.name}', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const BidiText([
          BidiSegment('آخر تحديث '),
          BidiSegment.isolated('20/11/2026'),
        ]),
        direction: direction,
      );

      final rich = tester.widget<RichText>(find.byType(RichText).last);
      expect(
        rich.text.toPlainText(),
        'آخر تحديث ${kFirstStrongIsolate}20/11/2026$kPopDirectionalIsolate',
      );
      expect(tester.takeException(), isNull);
    });
  }

  test('bidiNameDirection: LTR unless the name starts with an RTL letter', () {
    expect(bidiNameDirection('Hemoglobin'), TextDirection.ltr);
    expect(bidiNameDirection('HbA1c'), TextDirection.ltr);
    expect(bidiNameDirection('25-OH Vitamin D'), TextDirection.ltr);
    expect(bidiNameDirection('الهيموغلوبين'), TextDirection.rtl);
  });

  for (final direction in bothDirections) {
    testWidgets('BidiNameText: LTR name aligned to the start '
        '(${direction.name})', (tester) async {
      const name = 'Mean Corpuscular Hemoglobin Concentration Calculated';
      await pumpComponent(
        tester,
        const SizedBox(
          width: 200,
          child: BidiNameText(name, key: ValueKey('name'), maxLines: 2),
        ),
        direction: direction,
      );
      final finder = find.descendant(
        of: find.byKey(const ValueKey('name')),
        matching: find.byType(Text),
      );
      final text = tester.widget<Text>(finder);
      expect(text.textDirection, TextDirection.ltr);
      expect(
        text.textAlign,
        direction == TextDirection.rtl ? TextAlign.right : TextAlign.left,
      );
      expect(text.maxLines, 2);
      expect(text.overflow, TextOverflow.ellipsis);
      final paragraph = tester.renderObject<RenderParagraph>(finder);
      expect(paragraph.didExceedMaxLines, isTrue);
    });
  }

  testWidgets('BidiNameText: an Arabic name stays RTL', (tester) async {
    await pumpComponent(
      tester,
      const BidiNameText('الهيموغلوبين', key: ValueKey('name')),
      direction: TextDirection.rtl,
    );
    final text = tester.widget<Text>(
      find.descendant(
        of: find.byKey(const ValueKey('name')),
        matching: find.byType(Text),
      ),
    );
    expect(text.textDirection, TextDirection.rtl);
  });

  for (final direction in bothDirections) {
    testWidgets('BidiLabeledValue: range never reverses after the label '
        '(${direction.name})', (tester) async {
      final label = direction == TextDirection.rtl
          ? 'النطاق المرجعي:'
          : 'Reference range:';
      await pumpComponent(
        tester,
        BidiLabeledValue(
          label: label,
          value: '81 – 101',
          valueKey: const ValueKey('value'),
        ),
        direction: direction,
      );
      final value = find.byKey(const ValueKey('value'));
      expect(tester.widget<Text>(value).textDirection, TextDirection.ltr);
      expect(tester.widget<Text>(value).data, '81 – 101');
      final (eightLeft, _) = textRangeX(tester, value, 0, 1);
      final (oneLeft, _) = textRangeX(tester, value, 5, 6);
      expect(eightLeft, lessThan(oneLeft));

      // The value follows the label in reading order.
      final labelRect = tester.getRect(find.text(label));
      final valueRect = tester.getRect(value);
      if (direction == TextDirection.rtl) {
        expect(valueRect.right, lessThanOrEqualTo(labelRect.left));
      } else {
        expect(valueRect.left, greaterThanOrEqualTo(labelRect.right));
      }
      expect(tester.takeException(), isNull);
    });
  }
}
