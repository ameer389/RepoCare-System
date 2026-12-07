import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_info_note.dart';

// Bidi isolates and marks (LRI, RLI, FSI, PDI, LRM) that values and units
// carry so they keep their order inside Arabic text.
final _bidiMarks = RegExp(
  '[${String.fromCharCode(0x2066)}-${String.fromCharCode(0x2069)}'
  '${String.fromCharCode(0x200E)}]',
);

/// [text] without bidi isolates and marks.
String withoutBidiMarks(String text) => text.replaceAll(_bidiMarks, '');

/// Any rendered text (plain or rich) that reads [text] once its bidi marks
/// are removed, e.g. a `BidiValueUnit` "9,100 steps".
Finder findRendered(String text) => find.byWidgetPredicate(
  (widget) =>
      widget is RichText && withoutBidiMarks(widget.text.toPlainText()) == text,
);

/// Like [findRendered], for a part of the text.
Finder findRenderedContaining(String text) => find.byWidgetPredicate(
  (widget) =>
      widget is RichText &&
      withoutBidiMarks(widget.text.toPlainText()).contains(text),
);

/// The raw rendered string (with bidi marks) of the only [RichText] under
/// [finder].
String renderedText(WidgetTester tester, Finder finder) {
  final rich = find.descendant(
    of: finder,
    matching: find.byType(RichText),
    matchRoot: true,
  );
  return tester.widget<RichText>(rich.first).text.toPlainText();
}

/// Widgets whose `ValueKey<String>` starts with [prefix].
Finder findKeyPrefix(String prefix) => find.byWidgetPredicate(
  (widget) =>
      widget.key is ValueKey<String> &&
      (widget.key! as ValueKey<String>).value.startsWith(prefix),
);

/// The tone of the [AppInfoNote] with [key].
AppInfoNoteTone noteTone(WidgetTester tester, String key) =>
    tester.widget<AppInfoNote>(find.byKey(ValueKey(key))).tone;

/// The enabled state of the button inside the widget with [key].
bool buttonEnabled(WidgetTester tester, String key) {
  final button = tester.widget<ButtonStyleButton>(
    find.descendant(
      of: find.byKey(ValueKey(key)),
      matching: find.byWidgetPredicate((w) => w is ButtonStyleButton),
    ),
  );
  return button.onPressed != null;
}
