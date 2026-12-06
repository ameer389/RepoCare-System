import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/dev/design_system_preview_page.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_score_rings.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  Future<void> pumpPreview(WidgetTester tester, Locale locale) async {
    tester.view.physicalSize = const Size(400, 900);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await tester.pumpWidget(
      ProviderScope(
        child: MaterialApp(
          locale: locale,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: const DesignSystemPreviewPage(),
        ),
      ),
    );
    // Skeletons pulse forever, so pump frames instead of pumpAndSettle.
    await tester.pump(const Duration(milliseconds: 700));
  }

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets('preview renders and scrolls without errors ($locale)', (
      tester,
    ) async {
      await pumpPreview(tester, locale);
      expect(tester.takeException(), isNull);

      await tester.drag(find.byType(ListView), const Offset(0, -20000));
      await tester.pump(const Duration(milliseconds: 300));
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('dark and light ring previews show the same data', (
    tester,
  ) async {
    await pumpPreview(tester, const Locale('ar'));
    Future<AppScoreRings> ringsByKey(String key) async {
      final finder = find.byKey(ValueKey(key));
      await tester.scrollUntilVisible(
        finder,
        300,
        scrollable: find.byType(Scrollable).first,
      );
      return tester.widget<AppScoreRings>(finder);
    }

    final dark = await ringsByKey('preview-rings-dark');
    final light = await ringsByKey('preview-rings-light');

    expect(dark.score, 73);
    expect(light.score, dark.score);
    expect(light.rings, dark.rings);
    expect(light.rings.map((r) => r.fraction), [1, 0.2, 1]);
    expect(light.onDark, isFalse);
  });

  testWidgets('RTL/LTR toggle flips the page direction', (tester) async {
    await pumpPreview(tester, const Locale('en'));
    expect(find.text('Direction: LTR'), findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Toggle RTL / LTR'));
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.text('Direction: RTL'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('route is registered only in debug builds', (tester) async {
    final paths = appRouter.configuration.routes
        .whereType<GoRoute>()
        .map((r) => r.path)
        .toList();
    expect(paths.contains(AppRoutes.devDesignSystem), kDebugMode);
  });
}
