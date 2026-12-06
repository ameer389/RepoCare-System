import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/l10n/app_localizations.dart';

/// Directions every component must render correctly in.
const bothDirections = [TextDirection.rtl, TextDirection.ltr];

/// Pumps [child] inside a localized MaterialApp with an explicit direction.
/// Arabic for RTL, English for LTR, so l10n labels match the direction.
Future<void> pumpComponent(
  WidgetTester tester,
  Widget child, {
  TextDirection direction = TextDirection.ltr,
  Size surface = const Size(400, 900),
}) async {
  tester.view.physicalSize = surface;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  await tester.pumpWidget(
    MaterialApp(
      locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Directionality(
        textDirection: direction,
        child: Scaffold(
          body: SingleChildScrollView(
            padding: const EdgeInsets.all(16),
            child: child,
          ),
        ),
      ),
    ),
  );
}

/// Whether the [Icon] found by [icon] is drawn mirrored (Flutter wraps icons
/// with `matchTextDirection` in a `Transform` with x-scale −1 in RTL).
bool isIconMirrored(WidgetTester tester, Finder icon) {
  final transforms = tester.widgetList<Transform>(
    find.descendant(of: icon, matching: find.byType(Transform)),
  );
  return transforms.any((t) => t.transform.storage[0] < 0);
}

/// Horizontal on-screen span (left, right) of characters [start, end) in the
/// laid-out paragraph found by [text] — i.e. after bidi reordering.
(double, double) textRangeX(
  WidgetTester tester,
  Finder text,
  int start,
  int end,
) {
  final paragraph = tester.renderObject<RenderParagraph>(text);
  final boxes = paragraph.getBoxesForSelection(
    TextSelection(baseOffset: start, extentOffset: end),
  );
  final left = boxes.map((b) => b.left).reduce((a, b) => a < b ? a : b);
  final right = boxes.map((b) => b.right).reduce((a, b) => a > b ? a : b);
  return (left, right);
}
