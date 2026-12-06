import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_hero_card.dart';
import '../../../../l10n/app_localizations.dart';

/// The meal screen's brand moment: the example photo on the navy hero card
/// with an "Example" glass pill and the photo tip on a soft gradient, then
/// "Take a photo" (primary) and "From gallery" (secondary) side by side.
class MealCaptureCard extends StatelessWidget {
  const MealCaptureCard({
    required this.onCamera,
    required this.onGallery,
    super.key,
  });

  final VoidCallback? onCamera;
  final VoidCallback? onGallery;

  /// Bundled example photo.
  static const exampleAsset = 'assets/images/meal_example.jpg';

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      key: const ValueKey('meal-capture-card'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppHeroCard(
          padding: EdgeInsets.zero,
          radius: AppRadius.xl,
          child: AspectRatio(
            aspectRatio: 1.25,
            child: Stack(
              fit: StackFit.expand,
              children: [
                Image.asset(
                  exampleAsset,
                  fit: BoxFit.cover,
                  errorBuilder: (_, _, _) =>
                      const ColoredBox(color: AppColors.navy),
                ),
                DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      stops: const [0, 0.35, 1],
                      colors: [
                        AppColors.navy.withValues(alpha: 0.3),
                        AppColors.navy.withValues(alpha: 0),
                        AppColors.navy.withValues(alpha: 0.88),
                      ],
                    ),
                  ),
                ),
                PositionedDirectional(
                  top: 14,
                  start: 14,
                  child: _GlassPill(label: l10n.mealExample),
                ),
                PositionedDirectional(
                  start: 18,
                  end: 18,
                  bottom: 16,
                  child: Text(
                    l10n.mealPhotoTip,
                    key: const ValueKey('meal-photo-tip'),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.cardTitle.copyWith(
                      color: AppColors.onDark,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        Row(
          children: [
            Expanded(
              child: AppButton(
                key: const ValueKey('meal-capture-camera'),
                label: l10n.mealTakePhoto,
                icon: Icons.photo_camera_outlined,
                onPressed: onCamera,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: AppButton(
                key: const ValueKey('meal-capture-gallery'),
                label: l10n.mealFromGallery,
                icon: Icons.photo_library_outlined,
                variant: AppButtonVariant.secondary,
                onPressed: onGallery,
              ),
            ),
          ],
        ),
      ],
    );
  }
}

/// Small frosted pill on the photo ("Example").
class _GlassPill extends StatelessWidget {
  const _GlassPill({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Container(
      key: const ValueKey('meal-example-pill'),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
      decoration: BoxDecoration(
        color: AppColors.onDarkGlass,
        borderRadius: BorderRadius.circular(AppRadius.pill),
        border: Border.all(color: AppColors.onDarkGlassBorder),
      ),
      child: Text(
        label,
        style: AppTextStyles.caption.copyWith(
          color: AppColors.onDark,
          fontWeight: FontWeight.w600,
        ),
      ),
    );
  }
}
