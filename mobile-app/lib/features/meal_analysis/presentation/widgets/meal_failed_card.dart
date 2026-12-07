import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../l10n/app_localizations.dart';

/// A failed analysis (the backend saved it as FAILED): the existing
/// explanation and "Try again", which goes back to the photo capture.
class MealFailedCard extends StatelessWidget {
  const MealFailedCard({required this.onRetry, super.key});

  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppCard(
      key: const ValueKey('meal-failed-card'),
      child: AppEmptyState(
        dense: true,
        icon: Icons.no_food_outlined,
        iconColor: AppColors.textSecondary,
        iconTint: AppColors.neutralTint,
        title: l10n.mealFailed,
        message: l10n.mealFailedHint,
        actionLabel: l10n.mealTryAgain,
        actionIcon: Icons.photo_camera_outlined,
        actionKey: const ValueKey('meal-try-again'),
        onAction: onRetry,
      ),
    );
  }
}
