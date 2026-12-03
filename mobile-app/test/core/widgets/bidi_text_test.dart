import 'package:flutter/material.dart';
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
}
