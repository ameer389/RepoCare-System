import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_ask_bar.dart';
import '../../../../core/widgets/app_hero_card.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/trends_response.dart';
import '../trend_presentation.dart';
import 'trend_card.dart';
import 'trend_chart.dart';

/// The navy "Biggest change" card: the highlighted lab trend's name, latest
/// value, what changed, its chart and an ask bar.
class TrendHighlightCard extends StatelessWidget {
  const TrendHighlightCard({required this.trend, super.key});

  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = trendDisplayName(trend, l10n);
    return AppHeroCard(
      key: const ValueKey('trends-highlight'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(18),
      onTap: () => context.push(AppRoutes.trendDetails(trend.trendId)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.trendsBiggestChange,
                  style: AppTextStyles.caption.copyWith(
                    color: AppColors.onDarkMuted,
                  ),
                ),
              ),
              _DirectionPill(direction: trend.direction),
            ],
          ),
          const SizedBox(height: 12),
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    BidiNameText(
                      name,
                      maxLines: 2,
                      style: AppTextStyles.heroName.copyWith(
                        color: AppColors.onDark,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      trendCountAndRange(trend, l10n),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.caption.copyWith(
                        color: AppColors.onDarkMuted,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 12),
              TrendLatestValue(
                trend: trend,
                valueStyle: AppTextStyles.metricXL.copyWith(
                  color: AppColors.onDark,
                ),
                unitStyle: AppTextStyles.unit.copyWith(
                  color: AppColors.onDarkMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Text(
            trendChangeSentence(trend, l10n),
            key: const ValueKey('trends-highlight-sentence'),
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.onDarkBody,
            ),
          ),
          const SizedBox(height: 12),
          TrendChart(trend: trend, variant: TrendChartVariant.hero),
          const SizedBox(height: 14),
          AppAskBar(
            key: const ValueKey('trends-highlight-ask'),
            text: trendChatQuestion(trend, l10n),
            onAsk: () => context.push(
              AppRoutes.aiChat,
              extra: trendChatIntent(trend, l10n),
            ),
          ),
        ],
      ),
    );
  }
}

/// Neutral glass pill with the direction (same style for every direction).
class _DirectionPill extends StatelessWidget {
  const _DirectionPill({required this.direction});

  final TrendDirection direction;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const color = AppColors.onDark;
    return Container(
      key: const ValueKey('trends-highlight-direction'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: AppColors.onDarkGlass,
        borderRadius: BorderRadius.circular(AppRadius.sm),
        border: Border.all(color: AppColors.onDarkGlassBorder),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(trendDirectionIcon(direction), size: 14, color: color),
          const SizedBox(width: 4),
          Text(
            trendDirectionChipLabel(direction, l10n),
            style: AppTextStyles.caption.copyWith(color: color),
          ),
        ],
      ),
    );
  }
}
