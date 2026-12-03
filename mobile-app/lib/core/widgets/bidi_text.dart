import 'package:flutter/material.dart';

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

/// Units that attach to the number without a space (`98%`, `33.5°`).
const _tightUnits = {'%', '°', '°C', '°F'};

/// A measured value and its unit as one LTR-isolated run (LRI … PDI), so it
/// always reads "36 mg/dL" (value first, then the unit), in Arabic too.
///
/// Rendering the value and the unit as two separate isolates, or as plain
/// text in an RTL paragraph, is what produced "mg/dL36".
String bidiValueUnit(String value, String? unit) {
  final u = unit?.trim();
  final hasUnit = u != null && u.isNotEmpty;
  final gap = hasUnit && !_tightUnits.contains(u) ? ' ' : '';
  final suffix = hasUnit ? '$gap$u' : '';
  return '$kLeftToRightIsolate$value$suffix$kPopDirectionalIsolate';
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
