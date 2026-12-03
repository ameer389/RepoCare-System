import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_ask_bar.dart';
import '../../../../core/widgets/app_hero_card.dart';
import '../../../../core/widgets/app_score_rings.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../ai_chat/presentation/controllers/chat_controller.dart';
import '../../data/models/health_summary_model.dart';
import 'health_score_presentation.dart';

/// One score component as shown on the hero (ring + legend row).
@immutable
class DashboardScoreComponent {
  const DashboardScoreComponent({
    required this.component,
    required this.color,
    required this.points,
  });

  /// Backend component code: `BMI`, `LIPIDS` or `GLUCOSE`.
  final String component;
  final Color color;

  /// Backend points, or null when the component is unavailable.
  final num? points;

  bool get isAvailable => points != null;

  /// Ring fraction (`points / 100`), null when unavailable (track only).
  double? get fraction => points == null ? null : points! / 100;
}

/// Ring order, outer → inner, and colour per component.
const dashboardScoreComponentOrder = <(String, Color)>[
  ('BMI', AppColors.ringBmi),
  ('LIPIDS', AppColors.ringLipids),
  ('GLUCOSE', AppColors.ringGlucose),
];

/// Maps `scoreBasis` onto the three fixed rings. A component missing from the
/// basis is shown as unavailable. Nothing is computed: points are as returned.
List<DashboardScoreComponent> dashboardScoreComponents(
  List<ScoreBasisItemModel> basis,
) {
  return [
    for (final (code, color) in dashboardScoreComponentOrder)
      DashboardScoreComponent(
        component: code,
        color: color,
        points: basis
            .where((item) => item.component.trim().toUpperCase() == code)
            .firstOrNull
            ?.points,
      ),
  ];
}

/// The available component with the fewest points (first in ring order on a
/// tie), or null when none is available. Display choice only.
DashboardScoreComponent? dashboardLowestComponent(
  List<DashboardScoreComponent> components,
) {
  DashboardScoreComponent? lowest;
  for (final component in components) {
    if (!component.isAvailable) continue;
    if (lowest == null || component.points! < lowest.points!) {
      lowest = component;
    }
  }
  return lowest;
}

/// The lowest available component when it is below 100 points — the one the
/// hero highlights and asks about — otherwise null.
DashboardScoreComponent? dashboardFocusComponent(
  List<DashboardScoreComponent> components,
) {
  final lowest = dashboardLowestComponent(components);
  return lowest != null && lowest.points! < 100 ? lowest : null;
}

/// Chat intent opened from the hero's ask bar.
ChatLaunchIntent dashboardScoreChatIntent(
  AppLocalizations l10n,
  DashboardScoreComponent? focus,
) {
  return ChatLaunchIntent(
    question: focus == null
        ? l10n.dashboardHeroQuestionGeneral
        : l10n.dashboardHeroQuestionLowest(
            heartComponentLabel(l10n, focus.component),
          ),
    contextType: 'HEALTH_SUMMARY',
  );
}

/// The navy score "moment": component rings, legend and an ask bar.
class DashboardScoreHero extends StatelessWidget {
  const DashboardScoreHero({required this.summary, super.key});

  final HealthSummaryModel summary;

  static const double ringSize = 150;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final components = dashboardScoreComponents(summary.scoreBasis);
    final focus = dashboardFocusComponent(components);
    final incomplete = summary.healthScore == null;

    return AppHeroCard(
      key: const ValueKey('heart-score-card'),
      onTap: () => context.push(AppRoutes.healthScoreDetails),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Semantics(
                  header: true,
                  child: Text(
                    l10n.dashboardHeroTitle,
                    style: AppTextStyles.cardTitle.copyWith(
                      color: Colors.white,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              _FactorCountPill(count: summary.scoreBasis.length),
            ],
          ),
          const SizedBox(height: 16),
          LayoutBuilder(
            builder: (context, constraints) {
              final size = math.min(ringSize, constraints.maxWidth * 0.48);
              return Row(
                children: [
                  AppScoreRings(
                    key: const ValueKey('dashboard-score-rings'),
                    rings: [
                      for (final c in components)
                        AppScoreRing(fraction: c.fraction, color: c.color),
                    ],
                    score: summary.healthScore,
                    size: size,
                  ),
                  const SizedBox(width: 18),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        for (var i = 0; i < components.length; i++) ...[
                          if (i > 0) const SizedBox(height: 12),
                          _LegendRow(
                            component: components[i],
                            // The warm tint replaces any wording; in the
                            // incomplete state the explanation is shown
                            // instead.
                            highlighted:
                                !incomplete && identical(components[i], focus),
                          ),
                        ],
                      ],
                    ),
                  ),
                ],
              );
            },
          ),
          if (incomplete) ...[
            const SizedBox(height: 14),
            const _IncompleteExplanation(),
          ],
          const SizedBox(height: 16),
          AppAskBar(
            key: const ValueKey('dashboard-score-ask'),
            text: focus == null
                ? l10n.dashboardHeroAskGeneral
                : l10n.dashboardHeroAskLowest(
                    heartComponentLabel(l10n, focus.component),
                  ),
            onAsk: () => context.push(
              AppRoutes.aiChat,
              extra: dashboardScoreChatIntent(l10n, focus),
            ),
          ),
        ],
      ),
    );
  }
}

class _FactorCountPill extends StatelessWidget {
  const _FactorCountPill({required this.count});

  final int count;

  @override
  Widget build(BuildContext context) {
    return Container(
      key: const ValueKey('dashboard-score-factors'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadius.sm),
        border: Border.all(color: Colors.white.withValues(alpha: 0.18)),
      ),
      child: Text(
        AppLocalizations.of(context).dashboardHeroFactorCount(count),
        style: AppTextStyles.micro.copyWith(color: AppColors.onDarkSecondary),
      ),
    );
  }
}

class _LegendRow extends StatelessWidget {
  const _LegendRow({required this.component, required this.highlighted});

  final DashboardScoreComponent component;
  final bool highlighted;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final points = component.points;
    final value = points == null ? '—' : _formatPoints(points);

    return Column(
      key: ValueKey('dashboard-score-legend-${component.component}'),
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Row(
          children: [
            Container(
              width: 8,
              height: 8,
              decoration: BoxDecoration(
                color: component.color,
                shape: BoxShape.circle,
              ),
            ),
            const SizedBox(width: 6),
            Flexible(
              child: Text(
                heartComponentLabel(l10n, component.component),
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: AppTextStyles.caption.copyWith(
                  color: AppColors.onDarkSecondary,
                ),
              ),
            ),
          ],
        ),
        const SizedBox(height: 2),
        Text(
          value,
          key: ValueKey('dashboard-score-points-${component.component}'),
          style: AppTextStyles.title.copyWith(
            fontWeight: FontWeight.w500,
            color: highlighted ? AppColors.onDarkWarning : Colors.white,
          ),
        ),
      ],
    );
  }

  static String _formatPoints(num points) {
    return points == points.roundToDouble()
        ? points.round().toString()
        : points.toString();
  }
}

/// Shown when the backend returns no score; reuses the existing
/// "score unavailable" and score-scope copy.
class _IncompleteExplanation extends StatelessWidget {
  const _IncompleteExplanation();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      key: const ValueKey('dashboard-score-incomplete'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(
          Icons.info_outline_rounded,
          size: 18,
          color: AppColors.onDarkMuted,
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.heartScoreUnavailable,
                style: AppTextStyles.label.copyWith(color: Colors.white),
              ),
              const SizedBox(height: 2),
              Text(
                l10n.heartScoreScope,
                style: AppTextStyles.caption.copyWith(
                  color: AppColors.onDarkSecondary,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
