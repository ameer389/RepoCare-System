import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/reports/presentation/widgets/report_details/report_details_skeleton.dart';

import 'report_details_test_support.dart';

// A report opened again in the same session comes from memory: no skeleton,
// and a quiet refresh in the background.
void main() {
  testWidgets('reopened report shows the cached results and insight at once, '
      'then refreshes in the background', (tester) async {
    await useTallSurface(tester);
    final repository = FakeReportsRepository(
      report: completedReport(),
      insightResult: insightResponse(),
    );
    final router = reportsTestRouter(
      initialLocation: AppRoutes.reportDetails('rep-1'),
    );
    addTearDown(router.dispose);
    await tester.pumpWidget(
      reportsTestApp(repository: repository, router: router),
    );
    await tester.pumpAndSettle();
    expect(repository.reportCallCount, 1);
    expect(find.text('Backend summary.'), findsOneWidget);

    router.go(AppRoutes.reports);
    await tester.pumpAndSettle();
    expect(find.text('History'), findsOneWidget);

    router.go(AppRoutes.reportDetails('rep-1'));
    await tester.pump();
    // First frame of the reopened page (still entering, so offstage): the
    // cached report, never the skeleton.
    expect(
      find.byType(ReportDetailsSkeleton, skipOffstage: false),
      findsNothing,
    );
    expect(
      find.byKey(const ValueKey('report-summary-title'), skipOffstage: false),
      findsOneWidget,
    );
    expect(find.text('Backend summary.', skipOffstage: false), findsOneWidget);

    await tester.pumpAndSettle();
    expect(repository.reportCallCount, 2);
    expect(find.text('Backend summary.'), findsOneWidget);
  });

  testWidgets('a failed background refresh keeps the cached report', (
    tester,
  ) async {
    await useTallSurface(tester);
    final repository = FakeReportsRepository(
      report: completedReport(),
      insightResult: insightResponse(),
    );
    final router = reportsTestRouter(
      initialLocation: AppRoutes.reportDetails('rep-1'),
    );
    addTearDown(router.dispose);
    await tester.pumpWidget(
      reportsTestApp(repository: repository, router: router),
    );
    await tester.pumpAndSettle();

    router.go(AppRoutes.reports);
    await tester.pumpAndSettle();
    repository.failReports = true;
    router.go(AppRoutes.reportDetails('rep-1'));
    await tester.pumpAndSettle();

    expect(repository.reportCallCount, 2);
    expect(find.byKey(const ValueKey('retry-report-button')), findsNothing);
    expect(find.byKey(const ValueKey('report-summary-title')), findsOneWidget);
    expect(find.text('Backend summary.'), findsOneWidget);
  });
}
