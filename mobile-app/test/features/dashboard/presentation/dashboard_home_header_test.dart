import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_home_header.dart';

import 'dashboard_test_support.dart';

void main() {
  final evening = DateTime(2026, 11, 20, 19);

  test('first name is the first word of the display name', () {
    expect(dashboardFirstName('Abdullah Al Saud'), 'Abdullah');
    expect(dashboardFirstName('  '), isNull);
    expect(dashboardFirstName(null), isNull);
  });

  testWidgets('greeting, first name and avatar initial (Arabic)', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardHomeHeader(displayName: 'عبدالله محمد', now: evening),
      locale: const Locale('ar'),
    );
    expect(find.text('مساء الخير'), findsOneWidget);
    expect(find.text('عبدالله'), findsOneWidget);
    expect(find.text('ع'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('without a name the greeting stands alone', (tester) async {
    await pumpDashboardSection(
      tester,
      DashboardHomeHeader(displayName: '', now: DateTime(2026, 11, 20, 9)),
    );
    expect(find.text('Good morning'), findsOneWidget);
    expect(find.byKey(const ValueKey('dashboard-header-name')), findsNothing);
    expect(find.byIcon(Icons.person_outline_rounded), findsOneWidget);
  });

  testWidgets('bell opens Alerts and avatar opens Profile', (tester) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardHomeHeader(displayName: 'Ahmed', now: evening),
    );
    await tester.tap(find.byKey(const ValueKey('dashboard-alerts-button')));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.alerts);

    final second = await pumpDashboardSection(
      tester,
      DashboardHomeHeader(displayName: 'Ahmed', now: evening),
    );
    await tester.tap(find.byKey(const ValueKey('dashboard-avatar-button')));
    await tester.pumpAndSettle();
    expect(second.last, AppRoutes.profile);
  });
}
