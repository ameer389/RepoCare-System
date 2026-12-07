import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/bidi_text.dart';

import 'widget_test_harness.dart';

void main() {
  group('bidiContentDirection', () {
    const rtl = TextDirection.rtl;
    const ltr = TextDirection.ltr;

    test('first strong character decides', () {
      expect(
        bidiContentDirection('Your result is normal.', fallback: rtl),
        ltr,
      );
      expect(bidiContentDirection('نتيجتك طبيعية.', fallback: ltr), rtl);
      expect(bidiContentDirection('ما معنى LDL؟', fallback: ltr), rtl);
      expect(
        bidiContentDirection('LDL هو الكوليسترول الضار', fallback: rtl),
        ltr,
      );
    });

    test('digits, punctuation, emoji and Markdown syntax are skipped', () {
      expect(bidiContentDirection('**1. الخلاصة**', fallback: ltr), rtl);
      expect(bidiContentDirection('## 80 fL — low', fallback: rtl), ltr);
      expect(bidiContentDirection('٣٫٥ 👍 - Normal', fallback: rtl), ltr);
      expect(bidiContentDirection('> «مرحبًا»', fallback: ltr), rtl);
    });

    test('text without letters gets the fallback', () {
      expect(bidiContentDirection('', fallback: rtl), rtl);
      expect(bidiContentDirection('120/80 ✓', fallback: ltr), ltr);
      expect(bidiContentDirection('٤٥٠', fallback: ltr), ltr);
    });

    test('other scripts: Hebrew is RTL, accented Latin is LTR', () {
      expect(bidiContentDirection('שלום', fallback: ltr), rtl);
      expect(bidiContentDirection('Élevé', fallback: rtl), ltr);
    });
  });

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

  test('bidiLtrRun wraps text in LRI LRM … LRM PDI', () {
    expect(bidiLtrRun('12.3%'), '\u2066\u200E12.3%\u200E\u2069');
    expect(bidiLtrRun(''), '');
  });

  test(
    'bidiValueUnitText joins without marks; tight units without a space',
    () {
      expect(bidiValueUnitText('12.3', '%'), '12.3%');
      expect(bidiValueUnitText('33', 'g/dL'), '33 g/dL');
      expect(bidiValueUnitText('7', null), '7');
      expect(bidiValueUnit('33', 'g/dL'), '\u206633 g/dL\u2069');
    },
  );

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

  group('bidiIsolateMeasurements', () {
    String lri(String run) => '$kLeftToRightIsolate$run$kPopDirectionalIsolate';
    const nb = kNoBreakSpace;
    const wj = kWordJoiner;

    test('the device-review examples', () {
      expect(
        bidiIsolateMeasurements('(المرجع 81–101)'),
        '(المرجع ${lri('81–${wj}101')})',
      );
      expect(
        bidiIsolateMeasurements('(13-17 g/dL)'),
        '(${lri('13-${wj}17${nb}g/${wj}dL')})',
      );
      expect(
        bidiIsolateMeasurements('الهيموغلوبين 37.5 g/dL'),
        'الهيموغلوبين ${lri('37.5${nb}g/${wj}dL')}',
      );
    });

    test('ranges with spaces, any dash and an optional unit', () {
      expect(
        bidiIsolateMeasurements('المدى 81 – 101 fL'),
        'المدى ${lri('81$nb–$wj${nb}101${nb}fL')}',
      );
      expect(
        bidiIsolateMeasurements('بين 4—6% تقريبا'),
        'بين ${lri('4—${wj}6%')} تقريبا',
      );
      expect(
        bidiIsolateMeasurements('من 3.5-5.0 فقط'),
        'من ${lri('3.5-${wj}5.0')} فقط',
      );
    });

    test('values with units', () {
      final cases = {
        '82 fL': '82${nb}fL',
        '110 mg/dL': '110${nb}mg/${wj}dL',
        '5.2 mmol/L': '5.2${nb}mmol/${wj}L',
        '7.1 x10^9/L': '7.1${nb}x10^9/${wj}L',
        '98%': '98%',
        '37 °C': '37$nb°C',
        '90 µmol/L': '90$nbµmol/${wj}L',
        '120/80 mmHg': '120/${wj}80${nb}mmHg',
        '60 mL/min/1.73m²': '60${nb}mL/${wj}min/${wj}1.73m²',
      };
      cases.forEach((input, run) {
        expect(
          bidiIsolateMeasurements('القيمة $input اليوم'),
          'القيمة ${lri(run)} اليوم',
          reason: input,
        );
      });
    });

    test('a sentence-ending period stays outside the run', () {
      expect(
        bidiIsolateMeasurements('القيمة 37.5 g/dL.'),
        'القيمة ${lri('37.5${nb}g/${wj}dL')}.',
      );
    });

    test('runs next to Latin text keep no-break joins but no isolate', () {
      expect(
        bidiIsolateMeasurements('Hb 13.2 g/dL is normal'),
        'Hb 13.2${nb}g/${wj}dL is normal',
      );
      expect(
        bidiIsolateMeasurements('قيمة Hb 13 g/dL جيدة'),
        'قيمة Hb 13${nb}g/${wj}dL جيدة',
      );
    });

    test('leaves words, dates, plain numbers and digit-free text alone', () {
      for (final text in [
        'HbA1c 6%',
        'التاريخ 2026-11-20',
        'عمرك 45 سنة',
        'الإصدار v2',
        'نتيجتك طبيعية',
        '',
      ]) {
        expect(bidiIsolateMeasurements(text), text);
      }
    });

    test('Markdown syntax is preserved and code is never touched', () {
      expect(
        bidiIsolateMeasurements('النتيجة **37.5 g/dL**'),
        'النتيجة **${lri('37.5${nb}g/${wj}dL')}**',
      );
      expect(
        bidiIsolateMeasurements('- المرجع 13-17 g/dL\n1. الجرعة 5 mg'),
        '- المرجع ${lri('13-${wj}17${nb}g/${wj}dL')}\n'
        '1. الجرعة ${lri('5${nb}mg')}',
      );
      expect(
        bidiIsolateMeasurements('انظر `37.5 g/dL` و 37.5 g/dL'),
        'انظر `37.5 g/dL` و ${lri('37.5${nb}g/${wj}dL')}',
      );
      const fence = '```\n13-17 g/dL\n```';
      expect(bidiIsolateMeasurements(fence), fence);
      expect(
        bidiIsolateMeasurements('[المرجع 13-17](https://a.org/13-17mg)'),
        '[المرجع ${lri('13-${wj}17')}](https://a.org/13-17mg)',
      );
      const url = 'راجع https://example.com/x/5-10mg';
      expect(bidiIsolateMeasurements(url), url);
    });

    group('renders in reading order inside RTL text', () {
      Future<Finder> pumpRtl(WidgetTester tester, String raw) async {
        await pumpComponent(
          tester,
          Text(
            bidiIsolateMeasurements(raw),
            key: const ValueKey('text'),
            textDirection: TextDirection.rtl,
          ),
          direction: TextDirection.rtl,
        );
        return find.byKey(const ValueKey('text'));
      }

      double leftOf(WidgetTester tester, Finder text, String part) {
        final data = tester.widget<Text>(text).data!;
        final start = data.indexOf(part);
        expect(start, isNonNegative, reason: part);
        return textRangeX(tester, text, start, start + 1).$1;
      }

      testWidgets('(المرجع 81–101) reads 81–101', (tester) async {
        final text = await pumpRtl(tester, '(المرجع 81–101)');
        expect(
          leftOf(tester, text, '81'),
          lessThan(leftOf(tester, text, '101')),
        );
      });

      testWidgets('(13-17 g/dL) reads 13-17 g/dL', (tester) async {
        final text = await pumpRtl(tester, 'الطبيعي (13-17 g/dL) للرجال');
        final thirteen = leftOf(tester, text, '13');
        final seventeen = leftOf(tester, text, '17');
        final g = leftOf(tester, text, 'g/');
        expect(thirteen, lessThan(seventeen));
        expect(seventeen, lessThan(g));
      });

      testWidgets('37.5 g/dL reads 37.5 g/dL', (tester) async {
        final text = await pumpRtl(tester, 'الهيموغلوبين 37.5 g/dL');
        final value = leftOf(tester, text, '37');
        final g = leftOf(tester, text, 'g/');
        final dl = leftOf(tester, text, 'dL');
        expect(value, lessThan(g));
        expect(g, lessThan(dl));
      });

      testWidgets(
        'a range or value with a unit never wraps when it fits a line',
        (tester) async {
          const raw =
              'نتيجة الهيموغلوبين لديك 37.5 g/dL وهي ضمن المعدل 13-17 g/dL';
          final shown = bidiIsolateMeasurements(raw);
          // Every width at which the longest run (10 glyphs of 14 px in the
          // test font) fits on a line.
          for (var width = 154.0; width <= 420; width += 3) {
            await pumpComponent(
              tester,
              SizedBox(
                width: width,
                child: Text(
                  shown,
                  key: const ValueKey('text'),
                  textDirection: TextDirection.rtl,
                ),
              ),
              direction: TextDirection.rtl,
            );
            final paragraph = tester.renderObject<RenderParagraph>(
              find.byKey(const ValueKey('text')),
            );
            for (final run in [
              '37.5${nb}g/${wj}dL',
              '13-${wj}17${nb}g/${wj}dL',
            ]) {
              final start = shown.indexOf(run);
              final tops = paragraph
                  .getBoxesForSelection(
                    TextSelection(
                      baseOffset: start,
                      extentOffset: start + run.length,
                    ),
                  )
                  .map((box) => box.top)
                  .toSet();
              expect(tops, hasLength(1), reason: 'width $width: $run');
            }
          }
        },
      );
    });
  });
}
