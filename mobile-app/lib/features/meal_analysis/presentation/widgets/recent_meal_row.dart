import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';

/// One recent meal: restaurant tile · name and time · calories at the end,
/// with a "Linked to your reports" chip when the backend linked it to report
/// results, or a "Not recognized" chip when the analysis failed. Opens the
/// meal's details.
class RecentMealRow extends StatelessWidget {
  const RecentMealRow({required this.meal, required this.now, super.key});

  final MealAnalysis meal;

  /// Clock for the time format (time today, short date later).
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final id = meal.mealId;
    final calories = mealCaloriesText(meal, l10n);

    final Widget trailing;
    if (meal.failed) {
      trailing = AppStatusChip.neutral(
        key: ValueKey('recent-meal-failed-$id'),
        label: l10n.mealNotRecognized,
        dense: true,
      );
    } else {
      trailing = Column(
        crossAxisAlignment: CrossAxisAlignment.end,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            calories ?? l10n.mealUnavailable,
            key: ValueKey('recent-meal-calories-$id'),
            maxLines: 1,
            style: calories == null
                ? AppTextStyles.caption
                : AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
          ),
          if (mealIsLinkedToReports(meal)) ...[
            const SizedBox(height: 4),
            AppStatusChip(
              key: ValueKey('recent-meal-linked-$id'),
              tone: AppStatusTone.low,
              label: l10n.mealLinkedToReports,
              dense: true,
            ),
          ],
        ],
      );
    }

    return InkWell(
      key: ValueKey('recent-meal-$id'),
      onTap: () => context.push(AppRoutes.mealDetails(id)),
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
        child: Row(
          children: [
            const AppIconTile(
              icon: Icons.restaurant_rounded,
              color: AppColors.normalText,
              tint: AppColors.normalTint,
              size: 40,
              iconSize: 20,
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                mainAxisSize: MainAxisSize.min,
                children: [
                  BidiNameText(
                    mealDisplayName(meal, l10n),
                    key: ValueKey('recent-meal-name-$id'),
                    style: AppTextStyles.body.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    bidiIsolate(
                      mealListTime(meal.createdAt, now, l10n.localeName),
                    ),
                    key: ValueKey('recent-meal-time-$id'),
                    style: AppTextStyles.caption.copyWith(
                      color: AppColors.textTertiary,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 12),
            ConstrainedBox(
              constraints: BoxConstraints(
                maxWidth: MediaQuery.sizeOf(context).width * 0.42,
              ),
              child: trailing,
            ),
          ],
        ),
      ),
    );
  }
}
