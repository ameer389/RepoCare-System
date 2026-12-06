import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_spacing.dart';
import 'package:mobile/core/widgets/app_action_bar.dart';
import 'package:mobile/core/widgets/app_detail_frame.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  const navKey = ValueKey('test-nav');
  const barKey = ValueKey('test-bar');
  const buttonKey = ValueKey('test-button');
  const screen = Size(400, 800);

  Future<void> pumpFrame(
    WidgetTester tester, {
    bool withBar = true,
    bool hideWhileTyping = true,
    TextDirection direction = TextDirection.ltr,
  }) async {
    tester.view.physicalSize = screen;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Directionality(
          textDirection: direction,
          child: AppDetailFrame(
            hideNavigationWhileTyping: hideWhileTyping,
            header: const Text('Header'),
            body: Builder(
              builder: (context) => ListView(
                key: const ValueKey('test-list'),
                padding: EdgeInsets.only(
                  bottom: AppDetailFrame.bodyBottomPadding(
                    context,
                    hasActionBar: withBar,
                  ),
                ),
                children: const [TextField(key: ValueKey('test-field'))],
              ),
            ),
            actionBar: withBar
                ? AppActionBar(
                    key: barKey,
                    children: [
                      FilledButton(
                        key: buttonKey,
                        onPressed: () {},
                        child: const Text('Save'),
                      ),
                    ],
                  )
                : null,
            navigation: const SizedBox(key: navKey, height: 70),
          ),
        ),
      ),
    );
  }

  testWidgets('action bar sits above the floating navigation', (tester) async {
    await pumpFrame(tester);

    expect(find.byKey(navKey), findsOneWidget);
    final bar = tester.getRect(find.byKey(barKey));
    final button = tester.getRect(find.byKey(buttonKey));
    final nav = tester.getRect(find.byKey(navKey));
    expect(bar.bottom, screen.height);
    expect(button.bottom, lessThan(nav.top));
    expect(bar.bottom - button.bottom, AppSpacing.navClearance);
    final list = tester.widget<ListView>(
      find.byKey(const ValueKey('test-list')),
    );
    expect((list.padding! as EdgeInsets).bottom, AppSpacing.lg);
  });

  testWidgets('navigation hides while typing; the bar moves above the '
      'keyboard', (tester) async {
    await pumpFrame(tester);
    tester.view.viewInsets = const FakeViewPadding(bottom: 300);
    addTearDown(tester.view.resetViewInsets);
    await tester.pumpAndSettle();

    expect(find.byKey(navKey), findsNothing);
    final bar = tester.getRect(find.byKey(barKey));
    expect(bar.bottom, screen.height - 300);
    expect(
      bar.bottom - tester.getRect(find.byKey(buttonKey)).bottom,
      AppActionBar.topPadding,
    );
  });

  testWidgets('without hideNavigationWhileTyping the navigation stays', (
    tester,
  ) async {
    await pumpFrame(tester, hideWhileTyping: false);
    tester.view.viewInsets = const FakeViewPadding(bottom: 300);
    addTearDown(tester.view.resetViewInsets);
    await tester.pumpAndSettle();

    expect(find.byKey(navKey), findsOneWidget);
    final bar = tester.getRect(find.byKey(barKey));
    expect(
      bar.bottom - tester.getRect(find.byKey(buttonKey)).bottom,
      AppSpacing.navClearance,
    );
  });

  testWidgets('without an action bar the body clears the navigation', (
    tester,
  ) async {
    await pumpFrame(tester, withBar: false, direction: TextDirection.rtl);

    final list = tester.widget<ListView>(
      find.byKey(const ValueKey('test-list')),
    );
    expect((list.padding! as EdgeInsets).bottom, AppSpacing.navClearance);
    expect(find.text('Header'), findsOneWidget);
  });

  testWidgets('keyboardOpenOf is false outside a frame', (tester) async {
    late bool open;
    await tester.pumpWidget(
      Builder(
        builder: (context) {
          open = AppDetailFrame.keyboardOpenOf(context);
          return const SizedBox();
        },
      ),
    );
    expect(open, isFalse);
  });
}
