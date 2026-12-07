import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_shadows.dart';
import 'package:mobile/core/theme/app_spacing.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/l10n/app_localizations.dart';

import 'widget_test_harness.dart';

Widget _navApp({
  DashboardBottomNavTab? activeTab = DashboardBottomNavTab.home,
  bool badge = false,
  TextDirection direction = TextDirection.ltr,
}) {
  Widget host(String marker) => Scaffold(
    body: Stack(
      children: [
        Center(child: Text(marker)),
        PositionedDirectional(
          start: AppSpacing.navHorizontalInset,
          end: AppSpacing.navHorizontalInset,
          bottom: AppSpacing.navBottomInset,
          child: DashboardBottomNavigation(
            activeTab: activeTab,
            showProfileBadge: badge,
          ),
        ),
      ],
    ),
  );

  final router = GoRouter(
    initialLocation: AppRoutes.dashboard,
    routes: [
      GoRoute(path: AppRoutes.dashboard, builder: (_, _) => host('home')),
      GoRoute(
        path: AppRoutes.aiChat,
        builder: (_, _) => const Text('chat destination'),
      ),
      GoRoute(
        path: AppRoutes.reports,
        builder: (_, _) => const Text('reports destination'),
      ),
    ],
  );

  return ProviderScope(
    child: MaterialApp.router(
      routerConfig: router,
      locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

void main() {
  testWidgets('renders 5 destinations with Ask in the centre', (tester) async {
    await tester.pumpWidget(_navApp());
    await tester.pumpAndSettle();

    for (final key in [
      'bottom-nav-home-true',
      'bottom-nav-reports-false',
      'bottom-nav-ask-false',
      'bottom-nav-devices-false',
      'bottom-nav-profile-false',
    ]) {
      expect(find.byKey(ValueKey(key)), findsOneWidget, reason: key);
    }
    // Four visible labels; Ask has no text label.
    expect(find.text('Home'), findsOneWidget);
    expect(find.text('Reports'), findsOneWidget);
    expect(find.text('Devices'), findsOneWidget);
    expect(find.text('Profile'), findsOneWidget);
    expect(find.text('Ask'), findsNothing);

    final nav = tester.getRect(find.byType(DashboardBottomNavigation));
    final ask = tester.getRect(
      find.byKey(const ValueKey('bottom-nav-ask-false')),
    );
    expect(ask.center.dx, closeTo(nav.center.dx, 0.5));
    // Raised above the bar.
    expect(ask.top, nav.top);
    expect(nav.height, DashboardBottomNavigation.totalHeight);
  });

  testWidgets('Ask button is labelled for accessibility and tappable', (
    tester,
  ) async {
    final semantics = tester.ensureSemantics();
    await tester.pumpWidget(_navApp());
    await tester.pumpAndSettle();

    final askSemantics = find.bySemanticsLabel('Ask');
    expect(askSemantics, findsOneWidget);
    expect(
      tester.getSemantics(askSemantics),
      matchesSemantics(
        label: 'Ask',
        isButton: true,
        hasTapAction: true,
        hasSelectedState: true,
      ),
    );

    // Tap the top edge of the raised button (the part above the bar).
    final ask = tester.getRect(
      find.byKey(const ValueKey('bottom-nav-ask-false')),
    );
    await tester.tapAt(ask.topCenter + const Offset(0, 8));
    await tester.pumpAndSettle();
    expect(find.text('chat destination'), findsOneWidget);
    semantics.dispose();
  });

  testWidgets('RTL mirrors the order: Home is at the right', (tester) async {
    await tester.pumpWidget(_navApp(direction: TextDirection.rtl));
    await tester.pumpAndSettle();

    final home = tester.getCenter(
      find.byKey(const ValueKey('bottom-nav-الرئيسية-true')),
    );
    final profile = tester.getCenter(
      find.byKey(const ValueKey('bottom-nav-الملف الشخصي-false')),
    );
    expect(home.dx, greaterThan(profile.dx));
  });

  testWidgets('profile badge and regular navigation', (tester) async {
    await tester.pumpWidget(_navApp(badge: true));
    await tester.pumpAndSettle();
    expect(
      find.byKey(const ValueKey('profile-optional-details-badge')),
      findsOneWidget,
    );

    await tester.tap(find.byKey(const ValueKey('bottom-nav-reports-false')));
    await tester.pumpAndSettle();
    expect(find.text('reports destination'), findsOneWidget);
  });

  testWidgets('active Ask tab does not navigate again', (tester) async {
    await tester.pumpWidget(_navApp(activeTab: DashboardBottomNavTab.ask));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('bottom-nav-ask-true')));
    await tester.pumpAndSettle();
    expect(find.text('chat destination'), findsNothing);
  });

  testWidgets('active Ask button gets the faint brand ring', (tester) async {
    List<BoxShadow> shadows(bool active) {
      final container = tester.widget<Container>(
        find.byKey(ValueKey('bottom-nav-ask-$active')),
      );
      return (container.decoration! as BoxDecoration).boxShadow!;
    }

    await tester.pumpWidget(_navApp(activeTab: DashboardBottomNavTab.ask));
    await tester.pumpAndSettle();
    expect(shadows(true), contains(AppShadows.askActiveRing));
    expect(AppShadows.askActiveRing.spreadRadius, 6);
    expect(AppShadows.askActiveRing.blurRadius, 0);

    await tester.pumpWidget(_navApp());
    await tester.pumpAndSettle();
    expect(shadows(false), isNot(contains(AppShadows.askActiveRing)));
  });

  for (final direction in bothDirections) {
    testWidgets('renders without overflow in ${direction.name} at 320dp', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const ProviderScope(
          child: DashboardBottomNavigation(showProfileBadge: true),
        ),
        direction: direction,
        surface: const Size(320, 400),
      );
      expect(tester.takeException(), isNull);
    });
  }
}
