import 'dart:io';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/meal_analysis.dart';

class MealShell extends StatelessWidget {
  const MealShell({super.key, required this.children});
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Scaffold(
    extendBody: true,
    backgroundColor: AppColors.background,
    body: Stack(
      children: [
        Positioned.fill(
          child: SafeArea(
            child: Column(
              children: [
                const Padding(
                  padding: EdgeInsets.fromLTRB(
                    AppSpacing.lg,
                    AppSpacing.md,
                    AppSpacing.lg,
                    0,
                  ),
                  child: MealHeader(),
                ),
                Expanded(
                  child: ListView(
                    padding: const EdgeInsets.fromLTRB(
                      AppSpacing.lg,
                      AppSpacing.lg,
                      AppSpacing.lg,
                      148,
                    ),
                    children: children,
                  ),
                ),
              ],
            ),
          ),
        ),
        PositionedDirectional(
          start: AppSpacing.navHorizontalInset,
          end: AppSpacing.navHorizontalInset,
          bottom:
              MediaQuery.paddingOf(context).bottom + AppSpacing.navBottomInset,
          child: const DashboardBottomNavigation(activeTab: null),
        ),
      ],
    ),
  );
}

class MealHeader extends StatelessWidget {
  const MealHeader({super.key});
  @override
  Widget build(BuildContext context) => Container(
    height: 64,
    padding: const EdgeInsets.all(7),
    decoration: BoxDecoration(
      gradient: const LinearGradient(colors: [AppColors.sky, AppColors.blue]),
      borderRadius: BorderRadius.circular(36),
      boxShadow: AppShadows.card,
    ),
    child: Row(
      children: [
        Material(
          color: Colors.white.withValues(alpha: .18),
          shape: const CircleBorder(),
          child: IconButton(
            onPressed: () => context.canPop()
                ? context.pop()
                : context.go(AppRoutes.dashboard),
            icon: Icon(
              Directionality.of(context) == TextDirection.rtl
                  ? Icons.arrow_forward_ios_rounded
                  : Icons.arrow_back_ios_new_rounded,
              color: Colors.white,
              size: 18,
            ),
            tooltip: AppLocalizations.of(context).backTooltip,
          ),
        ),
        const SizedBox(width: 8),
        Text(
          AppLocalizations.of(context).mealAnalysis,
          style: const TextStyle(
            color: Colors.white,
            fontSize: 18,
            fontWeight: FontWeight.bold,
          ),
        ),
      ],
    ),
  );
}

class MealPhoto extends StatelessWidget {
  const MealPhoto({
    super.key,
    this.file,
    this.example = false,
    this.badge,
    this.onChange,
  });
  final File? file;
  final bool example;
  final String? badge;
  final VoidCallback? onChange;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ClipRRect(
      borderRadius: BorderRadius.circular(AppRadius.lg),
      child: AspectRatio(
        aspectRatio: 1.16,
        child: Stack(
          fit: StackFit.expand,
          children: [
            file == null
                ? Image.asset(
                    'assets/images/meal_example.jpg',
                    fit: BoxFit.cover,
                  )
                : Image.file(
                    file!,
                    fit: BoxFit.cover,
                    errorBuilder: (_, _, _) => const ColoredBox(
                      color: Color(0xFFE9F0F8),
                      child: Icon(Icons.broken_image_outlined, size: 44),
                    ),
                  ),
            if (example) ...[
              const DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.center,
                    end: Alignment.bottomCenter,
                    colors: [Colors.transparent, Color(0xB900172E)],
                  ),
                ),
              ),
              PositionedDirectional(
                top: 14,
                start: 14,
                child: _photoBadge(l10n.mealExample, dark: true),
              ),
              PositionedDirectional(
                start: 16,
                end: 16,
                bottom: 16,
                child: Text(
                  l10n.mealPhotoTip,
                  style: const TextStyle(
                    color: Colors.white,
                    fontWeight: FontWeight.bold,
                    fontSize: 15,
                  ),
                ),
              ),
            ],
            if (badge != null)
              PositionedDirectional(
                top: 14,
                end: 14,
                child: _photoBadge(badge!),
              ),
            if (onChange != null)
              PositionedDirectional(
                top: 14,
                end: 14,
                child: Material(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(30),
                  child: InkWell(
                    onTap: onChange,
                    borderRadius: BorderRadius.circular(30),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 14,
                        vertical: 9,
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          const Icon(Icons.image_outlined, size: 17),
                          const SizedBox(width: 6),
                          Text(l10n.mealChange),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }

  Widget _photoBadge(String label, {bool dark = false}) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
    decoration: BoxDecoration(
      color: dark ? const Color(0xA960758A) : Colors.white,
      borderRadius: BorderRadius.circular(20),
    ),
    child: Text(
      label,
      style: TextStyle(
        color: dark ? Colors.white : AppColors.ink,
        fontSize: 12,
        fontWeight: FontWeight.bold,
      ),
    ),
  );
}

class MealPrimaryButton extends StatelessWidget {
  const MealPrimaryButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.icon,
  });
  final String label;
  final VoidCallback? onPressed;
  final IconData? icon;
  @override
  Widget build(BuildContext context) => SizedBox(
    width: double.infinity,
    height: 58,
    child: FilledButton.icon(
      onPressed: onPressed,
      icon: Icon(icon ?? Icons.check),
      label: Text(label),
      style: FilledButton.styleFrom(
        backgroundColor: AppColors.blue,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
        textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold),
      ),
    ),
  );
}

class MealResults extends StatelessWidget {
  const MealResults({super.key, required this.meal, this.photo});
  final MealAnalysis meal;
  final File? photo;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = Localizations.localeOf(context).toString();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (photo != null) ...[
          MealPhoto(
            file: photo,
            badge: meal.failed ? l10n.mealFailed : l10n.mealComplete,
          ),
          const SizedBox(height: AppSpacing.md),
        ],
        if (photo == null) ...[
          _card(
            child: Row(
              children: [
                const Icon(
                  Icons.ramen_dining_rounded,
                  color: AppColors.blue,
                  size: 34,
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        _title(l10n),
                        style: const TextStyle(
                          fontSize: 20,
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                      Text(
                        intl.DateFormat.yMMMd(
                          locale,
                        ).add_jm().format(meal.createdAt.toLocal()),
                        style: const TextStyle(color: AppColors.textSecondary),
                      ),
                      Text(
                        meal.failed ? l10n.mealFailed : l10n.mealComplete,
                        style: TextStyle(
                          color: meal.failed ? AppColors.error : AppColors.teal,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),
          Text(
            l10n.mealSavedPhotoUnavailable,
            style: const TextStyle(
              color: AppColors.textSecondary,
              fontSize: 13,
            ),
          ),
        ] else ...[
          Text(
            _title(l10n),
            style: const TextStyle(fontSize: 22, fontWeight: FontWeight.bold),
          ),
          Text(
            intl.DateFormat.yMMMd(
              locale,
            ).add_jm().format(meal.createdAt.toLocal()),
            style: const TextStyle(color: AppColors.textSecondary),
          ),
        ],
        const SizedBox(height: AppSpacing.md),
        if (!meal.failed && meal.riskLevel == 'ATTENTION') ...[
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: Chip(
              avatar: const Icon(Icons.info_outline_rounded, size: 17),
              label: Text(l10n.mealAttention),
              backgroundColor: const Color(0xFFFFF2DC),
              side: const BorderSide(color: Color(0xFFEED8AD)),
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
        ],
        if (meal.failed) ...[
          _card(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.mealFailed,
                  style: const TextStyle(
                    color: AppColors.error,
                    fontSize: 18,
                    fontWeight: FontWeight.bold,
                  ),
                ),
                const SizedBox(height: 8),
                Text(l10n.mealFailedHint),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.md),
        ] else ...[
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(22),
            decoration: BoxDecoration(
              gradient: const LinearGradient(
                colors: [AppColors.sky, AppColors.deep],
              ),
              borderRadius: BorderRadius.circular(AppRadius.lg),
              boxShadow: AppShadows.card,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.mealCalories,
                  style: const TextStyle(
                    color: Colors.white,
                    fontWeight: FontWeight.bold,
                  ),
                ),
                Text(
                  meal.estimatedCalories == null
                      ? l10n.mealUnavailable
                      : '≈ ${intl.NumberFormat.decimalPattern(locale).format(meal.estimatedCalories)} kcal',
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 30,
                    fontWeight: FontWeight.bold,
                  ),
                ),
                Text(
                  l10n.mealEstimateNote,
                  style: const TextStyle(color: Colors.white),
                ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          _card(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        l10n.mealFoods,
                        style: const TextStyle(
                          fontSize: 18,
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                    ),
                    Text(
                      '${meal.detectedFoods.length} ${l10n.mealItems}',
                      style: const TextStyle(color: AppColors.textSecondary),
                    ),
                  ],
                ),
                const SizedBox(height: 12),
                if (meal.detectedFoods.isEmpty)
                  Text(l10n.mealNoFoods)
                else
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      for (final food in meal.detectedFoods)
                        Chip(
                          avatar: const Icon(
                            Icons.circle,
                            size: 10,
                            color: AppColors.blue,
                          ),
                          label: Column(
                            mainAxisSize: MainAxisSize.min,
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(food.name),
                              if (food.category != null)
                                Text(
                                  mealCategoryLabel(l10n, food.category!),
                                  style: const TextStyle(
                                    fontSize: 11,
                                    color: AppColors.textSecondary,
                                  ),
                                ),
                            ],
                          ),
                          backgroundColor: const Color(0xFFE6F1FF),
                          side: BorderSide.none,
                        ),
                    ],
                  ),
                const SizedBox(height: 8),
                Text(
                  l10n.mealFoodNote,
                  style: const TextStyle(
                    color: AppColors.textSecondary,
                    fontSize: 13,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.md),
        ],
        if (!meal.failed && meal.mealNotes.isNotEmpty) ...[
          Text(
            l10n.mealNotesTitle,
            style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 10),
          for (final note in meal.mealNotes) ...[
            _MealNoteCard(note: note),
            const SizedBox(height: 10),
          ],
        ],
        Container(
          width: double.infinity,
          padding: const EdgeInsets.all(20),
          decoration: BoxDecoration(
            color: const Color(0xFFE0F6F4),
            borderRadius: BorderRadius.circular(AppRadius.lg),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.mealNutrition,
                style: const TextStyle(
                  color: Color(0xFF075F5A),
                  fontSize: 16,
                  fontWeight: FontWeight.bold,
                ),
              ),
              const SizedBox(height: 12),
              Text(
                (meal.nutritionSummary?.trim().isNotEmpty ?? false)
                    ? meal.nutritionSummary!
                    : l10n.mealNoSummary,
                style: const TextStyle(color: Color(0xFF145A5A), height: 1.5),
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Center(
          child: Text(
            l10n.mealDisclaimer,
            textAlign: TextAlign.center,
            style: const TextStyle(
              color: AppColors.textSecondary,
              fontSize: 12,
            ),
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
      ],
    );
  }

  String _title(AppLocalizations l10n) =>
      meal.mealName?.trim().isNotEmpty == true
      ? meal.mealName!.trim()
      : l10n.mealAnalysis;
}

Widget _card({required Widget child}) => Container(
  width: double.infinity,
  padding: const EdgeInsets.all(18),
  decoration: BoxDecoration(
    color: Colors.white,
    borderRadius: BorderRadius.circular(AppRadius.lg),
    boxShadow: AppShadows.card,
  ),
  child: child,
);

class RecentMealCard extends StatelessWidget {
  const RecentMealCard({super.key, required this.meal});
  final MealAnalysis meal;
  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = Localizations.localeOf(context).toString();
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Material(
        color: Colors.white,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: InkWell(
          onTap: () => context.push(AppRoutes.mealDetails(meal.mealId)),
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: _card(
            child: Row(
              children: [
                Container(
                  width: 52,
                  height: 52,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: const Color(0xFFE3F4F7),
                    borderRadius: BorderRadius.circular(15),
                  ),
                  child: const Icon(
                    Icons.ramen_dining_rounded,
                    color: AppColors.blue,
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        meal.mealName?.trim().isNotEmpty == true
                            ? meal.mealName!.trim()
                            : l10n.mealAnalysis,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontWeight: FontWeight.bold),
                      ),
                      Text(
                        intl.DateFormat.yMMMd(
                          locale,
                        ).add_jm().format(meal.createdAt.toLocal()),
                        style: const TextStyle(
                          color: AppColors.textSecondary,
                          fontSize: 12,
                        ),
                      ),
                      if (!meal.failed && meal.riskLevel == 'ATTENTION')
                        Text(
                          l10n.mealAttention,
                          style: const TextStyle(
                            color: Color(0xFF86621E),
                            fontSize: 12,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                    ],
                  ),
                ),
                SizedBox(
                  width: 88,
                  child: Text(
                    meal.failed
                        ? l10n.mealFailed
                        : meal.estimatedCalories == null
                        ? l10n.mealUnavailable
                        : '≈ ${meal.estimatedCalories} kcal',
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    textAlign: TextAlign.end,
                    style: TextStyle(
                      fontSize: 12,
                      fontWeight: FontWeight.bold,
                      color: meal.failed ? AppColors.error : AppColors.ink,
                    ),
                  ),
                ),
                const SizedBox(width: 4),
                Icon(
                  Directionality.of(context) == TextDirection.rtl
                      ? Icons.chevron_left
                      : Icons.chevron_right,
                  color: AppColors.textSecondary,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _MealNoteCard extends StatelessWidget {
  const _MealNoteCard({required this.note});
  final MealNote note;

  @override
  Widget build(BuildContext context) {
    final positive = note.kind == 'POSITIVE';
    final accent = positive ? const Color(0xFF16847D) : const Color(0xFF9A7024);
    final tint = positive ? const Color(0xFFEAF8F5) : const Color(0xFFFFF7E8);
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        border: Border.all(color: tint),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            positive ? Icons.check_circle_outline : Icons.info_outline,
            color: accent,
            size: 21,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  note.text,
                  softWrap: true,
                  style: const TextStyle(height: 1.45),
                ),
                const SizedBox(height: 9),
                Text(
                  '${AppLocalizations.of(context).mealNoteSource}: ${note.source}',
                  style: const TextStyle(
                    color: AppColors.textSecondary,
                    fontSize: 12,
                    height: 1.3,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

String mealCategoryLabel(AppLocalizations l10n, String category) =>
    switch (category) {
      'SUGARY_DRINK' => l10n.mealCategorySUGARY_DRINK,
      'SWEETS_DESSERT' => l10n.mealCategorySWEETS_DESSERT,
      'DATES' => l10n.mealCategoryDATES,
      'FRIED_FOOD' => l10n.mealCategoryFRIED_FOOD,
      'PROCESSED_MEAT' => l10n.mealCategoryPROCESSED_MEAT,
      'RED_MEAT' => l10n.mealCategoryRED_MEAT,
      'POULTRY' => l10n.mealCategoryPOULTRY,
      'FISH_SEAFOOD' => l10n.mealCategoryFISH_SEAFOOD,
      'EGGS' => l10n.mealCategoryEGGS,
      'DAIRY' => l10n.mealCategoryDAIRY,
      'WHITE_RICE_REFINED_GRAINS' => l10n.mealCategoryWHITE_RICE_REFINED_GRAINS,
      'WHOLE_GRAINS' => l10n.mealCategoryWHOLE_GRAINS,
      'BREAD' => l10n.mealCategoryBREAD,
      'LEGUMES' => l10n.mealCategoryLEGUMES,
      'VEGETABLES' => l10n.mealCategoryVEGETABLES,
      'FRUIT' => l10n.mealCategoryFRUIT,
      'NUTS_SEEDS' => l10n.mealCategoryNUTS_SEEDS,
      'SALTY_SNACKS' => l10n.mealCategorySALTY_SNACKS,
      'FAST_FOOD' => l10n.mealCategoryFAST_FOOD,
      'UNSWEETENED_DRINK' => l10n.mealCategoryUNSWEETENED_DRINK,
      _ => l10n.mealCategoryOTHER,
    };
