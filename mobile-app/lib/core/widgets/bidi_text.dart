import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

/// Unicode FIRST STRONG ISOLATE.
const String kFirstStrongIsolate = '\u2068';

/// Unicode POP DIRECTIONAL ISOLATE.
const String kPopDirectionalIsolate = '\u2069';

/// Unicode LEFT-TO-RIGHT ISOLATE.
const String kLeftToRightIsolate = '\u2066';

/// Wraps [text] in FSI (U+2068) … PDI (U+2069) so it keeps its own direction
/// inside a sentence of the opposite direction (e.g. `mg/dL`, `20/11/2026`, `HbA1c` or a number
/// inside Arabic text). Fixes reversed dates and misplaced numbers.
String bidiIsolate(String text) {
  if (text.isEmpty) return text;
  return '$kFirstStrongIsolate$text$kPopDirectionalIsolate';
}

/// Wraps [text] in LRI (U+2066) … PDI (U+2069): always left-to-right, also
/// inside Arabic text. Use for numeric runs without strong letters, such as a
/// range (`2.9 – 4.2 %`) or a comparator (`≥ 60`), which FSI would otherwise
/// leave to the surrounding paragraph's direction.
String bidiLtrIsolate(String text) {
  if (text.isEmpty) return text;
  return '$kLeftToRightIsolate$text$kPopDirectionalIsolate';
}

/// One piece of a [BidiText].
@immutable
class BidiSegment {
  /// Plain text that follows the paragraph direction.
  const BidiSegment(this.text, {this.style}) : isolate = false;

  /// A fragment (biomarker name, unit, number, date) isolated with
  /// [bidiIsolate] so it renders in its own direction.
  const BidiSegment.isolated(this.text, {this.style}) : isolate = true;

  final String text;
  final bool isolate;
  final TextStyle? style;

  String get rendered => isolate ? bidiIsolate(text) : text;
}

/// Renders mixed Arabic/English/number text as a single [Text.rich] where the
/// isolated segments keep their internal order in both RTL and LTR.
///
/// ```dart
/// BidiText([
///   BidiSegment(l10n.lastUpdated),
///   BidiSegment(' '),
///   BidiSegment.isolated('20/11/2026'),
/// ])
/// ```
class BidiText extends StatelessWidget {
  const BidiText(
    this.segments, {
    this.style,
    this.textAlign,
    this.maxLines,
    this.overflow,
    super.key,
  });

  final List<BidiSegment> segments;
  final TextStyle? style;
  final TextAlign? textAlign;
  final int? maxLines;
  final TextOverflow? overflow;

  /// The plain string this widget renders (with isolate marks).
  String get plainText => segments.map((s) => s.rendered).join();

  @override
  Widget build(BuildContext context) {
    return Text.rich(
      TextSpan(
        children: [
          for (final segment in segments)
            TextSpan(text: segment.rendered, style: segment.style),
        ],
      ),
      style: style,
      textAlign: textAlign,
      maxLines: maxLines,
      overflow: overflow,
    );
  }
}

/// Unicode LEFT-TO-RIGHT MARK.
const String kLeftToRightMark = '‎';

/// Wraps [text] as a left-to-right run for use inside a sentence of either
/// direction: LRI, LRM, [text], LRM, PDI. The isolate keeps the run apart
/// from the sentence; the two strong LTR marks keep its order (`12.3%`,
/// `33 g/dL`) even where a text engine does not honour isolates, so a value
/// never shows as `%12.3` or `g/dL 33` inside Arabic.
String bidiLtrRun(String text) {
  if (text.isEmpty) return text;
  return '$kLeftToRightIsolate$kLeftToRightMark$text'
      '$kLeftToRightMark$kPopDirectionalIsolate';
}

/// Units that attach to the number without a space (`98%`, `33.5°`).
const _tightUnits = {'%', '°', '°C', '°F'};

/// A value and its unit as plain text, without bidi marks: `98%`,
/// `36 mg/dL`, or just the value.
String bidiValueUnitText(String value, String? unit) {
  final u = unit?.trim();
  final hasUnit = u != null && u.isNotEmpty;
  final gap = hasUnit && !_tightUnits.contains(u) ? ' ' : '';
  return hasUnit ? '$value$gap$u' : value;
}

/// A measured value and its unit as one LTR-isolated run (LRI … PDI), so it
/// always reads "36 mg/dL" (value first, then the unit), in Arabic too.
///
/// Rendering the value and the unit as two separate isolates, or as plain
/// text in an RTL paragraph, is what produced "mg/dL36".
String bidiValueUnit(String value, String? unit) {
  return '$kLeftToRightIsolate${bidiValueUnitText(value, unit)}'
      '$kPopDirectionalIsolate';
}

/// Widget form of [bidiValueUnit]: the value and the unit keep their own
/// styles but render as one left-to-right run in both directions.
class BidiValueUnit extends StatelessWidget {
  const BidiValueUnit({
    required this.value,
    this.unit,
    this.valueStyle,
    this.unitStyle,
    this.textAlign,
    this.maxLines = 1,
    this.overflow = TextOverflow.ellipsis,
    super.key,
  });

  final String value;
  final String? unit;
  final TextStyle? valueStyle;
  final TextStyle? unitStyle;
  final TextAlign? textAlign;
  final int? maxLines;
  final TextOverflow? overflow;

  /// The plain string rendered (with isolate marks).
  String get plainText => bidiValueUnit(value, unit);

  @override
  Widget build(BuildContext context) {
    final u = unit?.trim();
    final hasUnit = u != null && u.isNotEmpty;
    final gap = hasUnit && !_tightUnits.contains(u) ? ' ' : '';
    return Text.rich(
      TextSpan(
        children: [
          const TextSpan(text: kLeftToRightIsolate),
          TextSpan(text: value),
          if (hasUnit) TextSpan(text: '$gap$u', style: unitStyle),
          const TextSpan(text: kPopDirectionalIsolate),
        ],
      ),
      style: valueStyle,
      textAlign: textAlign,
      maxLines: maxLines,
      overflow: overflow,
    );
  }
}

/// Paragraph direction of a standalone name or code: right to left only when
/// its first strong letter is RTL (an Arabic name), otherwise left to right
/// (`Mean Corpuscular Hemoglobin`, `HbA1c`).
TextDirection bidiNameDirection(String text) {
  return intl.Bidi.startsWithRtl(text) ? TextDirection.rtl : TextDirection.ltr;
}

/// Letters of right-to-left scripts (Hebrew, Arabic, Syriac, Thaana, N'Ko and
/// the Arabic presentation forms).
final _rtlLetter = RegExp(
  r'[\u0590-\u05FF\u0600-\u06FF\u0700-\u08FF\uFB1D-\uFDFF\uFE70-\uFEFF]',
);

/// Any letter (Unicode category L).
final _letter = RegExp(r'\p{L}', unicode: true);

/// Paragraph direction of free text such as a chat message, decided by its
/// first strong character: right to left when it is Arabic (or another RTL
/// script), left to right when it is any other letter (Latin…). Digits,
/// punctuation, emoji and Markdown syntax are skipped. Text without any
/// letter gets [fallback] (usually the app direction).
///
/// Unlike the app locale, this keeps an English answer left to right inside
/// the Arabic UI and an Arabic answer right to left inside the English UI.
TextDirection bidiContentDirection(
  String text, {
  required TextDirection fallback,
}) {
  for (final rune in text.runes) {
    final char = String.fromCharCode(rune);
    // Arabic-Indic digits and Arabic punctuation are not letters: skipped.
    if (!_letter.hasMatch(char)) continue;
    return _rtlLetter.hasMatch(char) ? TextDirection.rtl : TextDirection.ltr;
  }
  return fallback;
}

/// A name shown as its own paragraph in its own direction
/// ([bidiNameDirection]), so a long English name is cut at its end
/// ("Mean Corpuscular Hemoglobin Con…"), also in Arabic. Aligned to the start
/// of the surrounding layout unless [textAlign] is given.
class BidiNameText extends StatelessWidget {
  const BidiNameText(
    this.text, {
    this.style,
    this.maxLines = 1,
    this.textAlign,
    super.key,
  });

  final String text;
  final TextStyle? style;
  final int maxLines;
  final TextAlign? textAlign;

  @override
  Widget build(BuildContext context) {
    final rtlLayout = Directionality.of(context) == TextDirection.rtl;
    return Text(
      text,
      textDirection: bidiNameDirection(text),
      textAlign: textAlign ?? (rtlLayout ? TextAlign.right : TextAlign.left),
      maxLines: maxLines,
      overflow: TextOverflow.ellipsis,
      style: style,
    );
  }
}

/// A label in the paragraph direction followed by a value laid out left to
/// right in its own [Text], such as a reference range (`81 – 101`) or a
/// comparator (`≥ 40`). Unlike an isolate inside one string, the value cannot
/// be reordered by an Arabic label ("النطاق المرجعي: 81 – 101"). The value
/// moves to the next line when both do not fit on one.
class BidiLabeledValue extends StatelessWidget {
  const BidiLabeledValue({
    required this.label,
    required this.value,
    this.style,
    this.labelMaxLines = 2,
    this.valueKey,
    super.key,
  });

  final String label;
  final String value;
  final TextStyle? style;
  final int labelMaxLines;

  /// Key on the value's [Text].
  final Key? valueKey;

  /// Gap between the label and the value (about one space).
  static const double gap = 4;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: gap,
      children: [
        Text(
          label,
          maxLines: labelMaxLines,
          overflow: TextOverflow.ellipsis,
          style: style,
        ),
        Text(
          value,
          key: valueKey,
          textDirection: TextDirection.ltr,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: style,
        ),
      ],
    );
  }
}

/// Unicode NO-BREAK SPACE.
const String kNoBreakSpace = '\u00A0';

/// Unicode WORD JOINER: no line break at its position.
const String kWordJoiner = '\u2060';

const _number = r'\d+(?:[.,]\d+)?';

/// A unit right after a number: `%`, `‰`, `°`, `°C`, or Latin / µ letters
/// with optional `/` parts and powers (`fL`, `g/dL`, `mg/dL`, `mmol/L`,
/// `x10^9/L`, `×10⁹/L`, `mL/min/1.73m²`).
const _unit =
    r'(?:%|‰|°[CF]?|(?:[x×] ?10(?:\^-?\d+|[⁰¹²³⁴⁵⁶⁷⁸⁹⁻]+))?/?[A-Za-zµμ][A-Za-zµμ0-9^²³]*(?:/(?:[A-Za-zµμ0-9^²³]|\.(?=\d))+)*)';

/// A measurement run: a numeric range (`81–101`, `13 - 17 g/dL`), a ratio
/// with a unit (`120/80 mmHg`) or a value with a unit (`37.5 g/dL`, `98%`).
/// Not inside a word, a longer number or a date (`HbA1c`, `2026-11-20`).
final _measurement = RegExp(
  '(?<![A-Za-zµμ\\p{N}.,/^_–—-])'
  '(?:$_number[ $kNoBreakSpace]*[-–—][ $kNoBreakSpace]*$_number'
  '(?:[ $kNoBreakSpace]?$_unit)?'
  '|$_number/$_number[ $kNoBreakSpace]?$_unit'
  '|$_number[ $kNoBreakSpace]?$_unit)'
  '(?![A-Za-zµμ\\p{N}^/]|[.,]\\d|[ $kNoBreakSpace]*[-–—][ $kNoBreakSpace]*\\d)',
  unicode: true,
);

/// Markdown that must stay byte-for-byte: code fences, code spans, link
/// destinations, autolinks and bare URLs.
final _verbatim = RegExp(
  r'(```|~~~)[\s\S]*?(?:\1|$)|`+[^`\n]*`+|\]\([^)]*\)|<[A-Za-z][^>\s]*>|https?://\S+',
);

/// Characters skipped when looking at a measurement's neighbours: spaces
/// and Markdown emphasis marks.
final _neighbourSkip = RegExp('[ \\t$kNoBreakSpace*_~]');

/// Display-only bidi fix for free text such as AI answers: every numeric
/// range and value + unit is kept in reading order and on one line.
///
/// - Spaces inside the run become no-break spaces and a word joiner follows
///   each `/` and dash, so `g/dL`, `37.5 g/dL` and `81 – 101` never wrap.
/// - The run is wrapped in LRI … PDI ([kLeftToRightIsolate]) unless it
///   touches Latin text (`Hb 13 g/dL`), which already keeps it left to right
///   and which an isolate would reorder inside an Arabic sentence. So
///   "(المرجع 81–101)" never shows "101–81" and "(13-17 g/dL)" never shows
///   "g/dL 17-13".
///
/// Code fences, code spans, link targets and URLs are left untouched, so the
/// Markdown still parses the same. Use it only for display: never on stored
/// or copied text.
String bidiIsolateMeasurements(String text) {
  if (!text.contains(RegExp(r'\d'))) return text;
  final out = StringBuffer();
  var last = 0;
  for (final verbatim in _verbatim.allMatches(text)) {
    _writeMeasurements(out, text, last, verbatim.start);
    out.write(verbatim[0]);
    last = verbatim.end;
  }
  _writeMeasurements(out, text, last, text.length);
  return out.toString();
}

void _writeMeasurements(StringBuffer out, String text, int start, int end) {
  final part = text.substring(start, end);
  var last = 0;
  for (final m in _measurement.allMatches(part)) {
    out.write(part.substring(last, m.start));
    final run = m[0]!
        .replaceAll(' ', kNoBreakSpace)
        .replaceAllMapped(RegExp('[/–—-]'), (d) => '${d[0]}$kWordJoiner');
    final latinBefore = _isLatin(_neighbour(text, start + m.start, -1));
    final latinAfter = _isLatin(_neighbour(text, start + m.end, 1));
    out.write(
      latinBefore || latinAfter
          ? run
          : '$kLeftToRightIsolate$run$kPopDirectionalIsolate',
    );
    last = m.end;
  }
  out.write(part.substring(last));
}

/// The nearest character before (`step` −1) or from (`step` 1) [index],
/// skipping spaces and emphasis marks; null at the text's edge.
String? _neighbour(String text, int index, int step) {
  var i = step < 0 ? index - 1 : index;
  while (i >= 0 && i < text.length) {
    final char = text[i];
    if (!_neighbourSkip.hasMatch(char)) return char;
    i += step;
  }
  return null;
}

bool _isLatin(String? char) =>
    char != null && _letter.hasMatch(char) && !_rtlLetter.hasMatch(char);
