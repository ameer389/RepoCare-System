import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_ask_bar.dart';
import 'package:mobile/core/widgets/app_hero_card.dart';
import 'package:mobile/core/widgets/app_score_rings.dart';
import 'package:mobile/features/ai_chat/presentation/controllers/chat_controller.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_score_hero.dart';
import 'package:mobile/features/dashboard/presentation/widgets/health_score_presentation.dart';

import 'dashboard_test_support.dart';

void main() {
  AppScoreRings rings(WidgetTester tester) =>
      tester.widget<AppScoreRings>(find.byType(AppScoreRings));

  Color? pointsColor(WidgetTester tester, String component) => tester
      .widget<Text>(find.byKey(ValueKey('dashboard-score-points-$component')))
      .style
      ?.color;

  String askText(WidgetTester tester) =>
      tester.widget<AppAskBar>(find.byType(AppAskBar)).text;

  test('maps scoreBasis to fixed rings and finds the lowest component', () {
    final components = dashboardScoreComponents(defaultScoreBasis);
    expect(components.map((c) => c.component), ['BMI', 'LIPIDS', 'GLUCOSE']);
    expect(components.map((c) => c.fraction), [1.0, 0.2, 1.0]);
    expect(dashboardFocusComponent(components)?.component, 'LIPIDS');

    // Tie → first in ring order; all 100 → no focus.
    final tie = dashboardScoreComponents(const [
      ScoreBasisItemModel(component: 'GLUCOSE', status: 'USED', points: 40),
      ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 40),
    ]);
    expect(dashboardLowestComponent(tie)?.component, 'BMI');
    final full = dashboardScoreComponents(const [
      ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 100),
    ]);
    expect(dashboardFocusComponent(full), isNull);
  });

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets(
      'rings, colours and legend from scoreBasis (${locale.languageCode})',
      (tester) async {
        await pumpDashboardSection(
          tester,
          DashboardScoreHero(summary: dashboardSummary()),
          locale: locale,
        );

        expect(rings(tester).score, 73);
        expect(rings(tester).rings, const [
          AppScoreRing(fraction: 1, color: AppColors.ringBmi),
          AppScoreRing(fraction: 0.2, color: AppColors.ringLipids),
          AppScoreRing(fraction: 1, color: AppColors.ringGlucose),
        ]);
        expect(find.text('73'), findsOneWidget);
        expect(
          find.text(locale.languageCode == 'ar' ? '3 عوامل' : '3 factors'),
          findsOneWidget,
        );
        expect(
          find.text(locale.languageCode == 'ar' ? 'صحة قلبك' : 'Heart health'),
          findsOneWidget,
        );
        // Lowest available component is tinted warm, without extra wording.
        expect(pointsColor(tester, 'LIPIDS'), AppColors.onDarkWarning);
        expect(pointsColor(tester, 'BMI'), Colors.white);
        expect(pointsColor(tester, 'GLUCOSE'), Colors.white);
        expect(find.text('20'), findsOneWidget);
        expect(
          find.byKey(const ValueKey('dashboard-score-incomplete')),
          findsNothing,
        );
        expect(tester.takeException(), isNull);
      },
    );
  }

  testWidgets('null score shows "—" and the incomplete explanation', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(healthScore: null, overallStatus: 'GOOD'),
      ),
    );

    expect(rings(tester).score, isNull);
    expect(
      find.descendant(of: find.byType(AppScoreRings), matching: find.text('—')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('dashboard-score-incomplete')),
      findsOneWidget,
    );
    expect(find.text("Your score can't be calculated yet"), findsOneWidget);
    // Every factor has points: nothing listed as missing, no action.
    expect(find.byKey(ScoreIncompleteExplanation.missingKey), findsNothing);
    expect(find.byKey(ScoreIncompleteExplanation.actionKey), findsNothing);
    // No warm highlight in the incomplete state.
    expect(pointsColor(tester, 'LIPIDS'), Colors.white);
    // Hero stays tappable and keeps its key.
    expect(find.byKey(const ValueKey('heart-score-card')), findsOneWidget);
  });

  testWidgets('null score: why, what is missing and an upload button (ar)', (
    tester,
  ) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(
          healthScore: null,
          overallStatus: 'ATTENTION',
          scoreBasis: const [
            ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 100),
            ScoreBasisItemModel(
              component: 'LIPIDS',
              status: 'USED',
              points: 60,
            ),
            ScoreBasisItemModel(
              component: 'GLUCOSE',
              status: 'UNAVAILABLE',
              reason: 'NO_RECENT_RESULT',
            ),
          ],
        ),
      ),
      locale: const Locale('ar'),
    );
    final block = find.byKey(const ValueKey('dashboard-score-incomplete'));
    expect(
      find.descendant(
        of: block,
        matching: find.text('لا يمكن حساب الدرجة بعد'),
      ),
      findsOneWidget,
    );
    expect(
      find.descendant(of: block, matching: find.text('ينقصها: سكر الدم')),
      findsOneWidget,
    );
    expect(find.text('الدرجة غير متاحة'), findsNothing);
    final action = find.byKey(ScoreIncompleteExplanation.actionKey);
    expect(
      find.descendant(of: action, matching: find.text('ارفع تقريرًا')),
      findsOneWidget,
    );
    await tester.tap(action);
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.reportsUpload);
  });

  testWidgets('null score with nothing scored lists all factors', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(healthScore: null, scoreBasis: const []),
      ),
      locale: const Locale('ar'),
    );
    expect(
      find.text('ينقصها: مؤشر كتلة الجسم، دهون الدم، سكر الدم'),
      findsOneWidget,
    );
    expect(find.text('ارفع تقريرًا'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('a null component shows only its track and "—"', (tester) async {
    await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(
          scoreBasis: const [
            ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 100),
            ScoreBasisItemModel(
              component: 'LIPIDS',
              status: 'UNAVAILABLE',
              reason: 'NO_RECENT_RESULT',
            ),
            ScoreBasisItemModel(
              component: 'GLUCOSE',
              status: 'USED',
              points: 60,
            ),
          ],
        ),
      ),
    );

    expect(rings(tester).rings[1].fraction, isNull);
    expect(rings(tester).rings[2].fraction, 0.6);
    final lipids = tester.widget<Text>(
      find.byKey(const ValueKey('dashboard-score-points-LIPIDS')),
    );
    expect(lipids.data, '—');
    expect(pointsColor(tester, 'GLUCOSE'), AppColors.onDarkWarning);
  });

  testWidgets('ask text names the lowest available component', (tester) async {
    await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(
          scoreBasis: const [
            ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 60),
            ScoreBasisItemModel(component: 'LIPIDS', status: 'UNAVAILABLE'),
            ScoreBasisItemModel(
              component: 'GLUCOSE',
              status: 'USED',
              points: 80,
            ),
          ],
        ),
      ),
    );
    expect(
      askText(tester),
      'BMI is affecting your score the most. Want to understand why?',
    );
  });

  testWidgets('ask text is generic when nothing is below 100 or available', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(
          scoreBasis: const [
            ScoreBasisItemModel(component: 'BMI', status: 'USED', points: 100),
            ScoreBasisItemModel(
              component: 'GLUCOSE',
              status: 'USED',
              points: 100,
            ),
          ],
        ),
      ),
    );
    expect(askText(tester), 'Want to understand your heart health score?');
    expect(pointsColor(tester, 'BMI'), Colors.white);

    await pumpDashboardSection(
      tester,
      DashboardScoreHero(
        summary: dashboardSummary(healthScore: null, scoreBasis: const []),
      ),
      locale: const Locale('ar'),
    );
    expect(askText(tester), 'هل تريد أن تفهم نتيجتك الصحية؟');
    expect(find.text('لا توجد عوامل'), findsOneWidget);
  });

  testWidgets('tapping the hero opens Health Score details', (tester) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardScoreHero(summary: dashboardSummary()),
    );
    // No decorative pulse line behind the title row.
    expect(
      tester
          .widget<AppHeroCard>(find.byKey(const ValueKey('heart-score-card')))
          .overlay,
      isNull,
    );
    expect(find.byType(AppHeroPulseLine), findsNothing);
    await tester.tap(find.byKey(const ValueKey('heart-score-card')));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.healthScoreDetails);
  });

  testWidgets('ask opens chat with a HEALTH_SUMMARY intent', (tester) async {
    final log = await pumpDashboardSection(
      tester,
      DashboardScoreHero(summary: dashboardSummary()),
    );
    await tester.tap(find.byType(AppAskBar));
    await tester.pumpAndSettle();

    expect(log.last, AppRoutes.aiChat);
    final intent = log.lastExtra! as ChatLaunchIntent;
    expect(intent.contextType, 'HEALTH_SUMMARY');
    expect(intent.contextId, isNull);
    expect(intent.reportId, isNull);
    expect(intent.biomarkerCode, isNull);
    expect(
      intent.question,
      'Please explain why Blood Lipids is affecting my health score the most.',
    );
  });

  testWidgets('narrow phone with large text does not overflow', (tester) async {
    tester.platformDispatcher.textScaleFactorTestValue = 1.3;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await pumpDashboardSection(
      tester,
      DashboardScoreHero(summary: dashboardSummary()),
      locale: const Locale('ar'),
      surface: const Size(320, 900),
    );
    expect(tester.takeException(), isNull);
  });
}
