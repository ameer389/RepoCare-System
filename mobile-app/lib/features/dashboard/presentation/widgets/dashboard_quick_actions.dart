import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../meal_analysis/data/models/meal_analysis.dart';
import '../../../meal_analysis/presentation/providers/meal_providers.dart';

/// Estimated calories of the most recent meal in the history, or null when
/// there is no meal or it has no estimate.
int? dashboardLastMealCalories(List<MealAnalysis> meals) {
  if (meals.isEmpty) return null;
  final latest = meals.reduce(
    (a, b) => b.createdAt.isAfter(a.createdAt) ? b : a,
  );
  return latest.estimatedCalories;
}

/// Two side-by-side actions: upload a report (brand gradient) and analyze a
/// meal (white). Ask lives in the bottom navigation and the score hero.
class DashboardQuickActions extends ConsumerWidget {
  const DashboardQuickActions({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final uid = ref.watch(mealUserIdProvider);
    // Meal history loads independently; while loading or on failure the
    // card keeps its generic subtitle.
    final meals = uid == null ? null : ref.watch(mealHistoryProvider(uid));
    final calories = meals == null || meals.hasError
        ? null
        : meals.value == null
        ? null
        : dashboardLastMealCalories(meals.value!);
    final mealSubtitle = calories == null
        ? l10n.dashboardMealSubtitle
        : l10n.dashboardMealLastCalories(
            bidiIsolate(
              intl.NumberFormat.decimalPattern(
                l10n.localeName,
              ).format(calories),
            ),
          );

    return IntrinsicHeight(
      key: const ValueKey('dashboard-quick-actions'),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(
            child: _UploadAction(
              title: l10n.dashboardUploadTitle,
              subtitle: l10n.dashboardUploadSubtitle,
              onTap: () => context.push(AppRoutes.reportsUpload),
            ),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: AppCard(
              key: const ValueKey('dashboard-quick-meal'),
              onTap: () => context.push(AppRoutes.meals),
              child: _ActionContent(
                icon: Icons.photo_camera_outlined,
                iconColor: AppColors.normal,
                title: l10n.dashboardMealTitle,
                titleColor: AppColors.ink,
                subtitle: mealSubtitle,
                subtitleColor: AppColors.textSecondary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _UploadAction extends StatelessWidget {
  const _UploadAction({
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(AppRadius.lg);
    return DecoratedBox(
      key: const ValueKey('dashboard-quick-upload'),
      decoration: BoxDecoration(
        gradient: AppGradients.brandButton,
        borderRadius: radius,
        boxShadow: AppShadows.card,
      ),
      child: Material(
        type: MaterialType.transparency,
        child: InkWell(
          onTap: onTap,
          borderRadius: radius,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: _ActionContent(
              icon: Icons.upload_rounded,
              iconColor: AppColors.onDark,
              title: title,
              titleColor: AppColors.onDark,
              subtitle: subtitle,
              subtitleColor: AppColors.onDarkBody,
            ),
          ),
        ),
      ),
    );
  }
}

class _ActionContent extends StatelessWidget {
  const _ActionContent({
    required this.icon,
    required this.iconColor,
    required this.title,
    required this.titleColor,
    required this.subtitle,
    required this.subtitleColor,
  });

  final IconData icon;
  final Color iconColor;
  final String title;
  final Color titleColor;
  final String subtitle;
  final Color subtitleColor;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Icon(icon, size: 24, color: iconColor),
        const SizedBox(height: 14),
        Text(
          title,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: AppTextStyles.cardTitle.copyWith(color: titleColor),
        ),
        Text(
          subtitle,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: AppTextStyles.caption.copyWith(color: subtitleColor),
        ),
      ],
    );
  }
}
