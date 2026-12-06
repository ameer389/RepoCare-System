import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/utils/markdown_text.dart';

void main() {
  group('stripMarkdown (single line)', () {
    test('removes bold, italic and strike marks', () {
      expect(
        stripMarkdown('**Summary:** your __result__ is fine'),
        'Summary: your result is fine',
      );
      expect(
        stripMarkdown('an *important* and _gentle_ note'),
        'an important and gentle note',
      );
      expect(stripMarkdown('~~old~~ new'), 'old new');
      expect(
        stripMarkdown('**الخلاصة:** نتيجتك طبيعية'),
        'الخلاصة: نتيجتك طبيعية',
      );
    });

    test('keeps underscores and asterisks inside words and numbers', () {
      expect(stripMarkdown('snake_case_name'), 'snake_case_name');
      expect(stripMarkdown('2*3*4 = 24'), '2*3*4 = 24');
    });

    test('removes headings, quotes, rules and list markers', () {
      const input = '''
# What it measures
## Causes
> Note this
---
- Iron deficiency
* Thalassemia trait
+ Other
1. First
2) Second
''';
      expect(
        stripMarkdown(input),
        'What it measures Causes Note this Iron deficiency Thalassemia '
        'trait Other First Second',
      );
    });

    test('links and images become their text', () {
      expect(
        stripMarkdown(
          'See [NIH guidance](https://nih.gov/x) and ![chart](a.png)',
        ),
        'See NIH guidance and chart',
      );
      expect(stripMarkdown('<https://example.com>'), 'https://example.com');
    });

    test('backticks and fences go, code stays', () {
      expect(stripMarkdown('Use `HbA1c` here'), 'Use HbA1c here');
      expect(stripMarkdown('```dart\nprint(1);\n```'), 'print(1);');
      expect(stripMarkdown('`**not bold**`'), '**not bold**');
    });

    test('escapes become literal and stray marks of a cut preview go', () {
      expect(stripMarkdown(r'5 \* 2'), '5 * 2');
      expect(
        stripMarkdown('**Summary: your result is'),
        'Summary: your result is',
      );
    });

    test('collapses whitespace and line breaks', () {
      expect(stripMarkdown('  one\n\ntwo   three \n'), 'one two three');
      expect(stripMarkdown(''), '');
    });
  });

  group('stripMarkdown (multi-line)', () {
    test('keeps lines, turns bullets into • and keeps numbers', () {
      const input = '# Title\n\n**Bold** text\n\n\n\n- one\n- two\n1. first';
      expect(
        stripMarkdown(input, singleLine: false),
        'Title\n\nBold text\n\n• one\n• two\n1. first',
      );
    });
  });
}
