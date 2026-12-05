import 'dart:io';

import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';

/// The picked meal photo, rounded, with an optional "Change" pill at its
/// top-end corner.
class MealPhoto extends StatelessWidget {
  const MealPhoto({required this.file, this.onChange, super.key});

  final File file;

  /// Shows the "Change" pill; null hides it.
  final VoidCallback? onChange;

  static const double aspectRatio = 1.25;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ClipRRect(
      borderRadius: BorderRadius.circular(AppRadius.xl),
      child: AspectRatio(
        aspectRatio: aspectRatio,
        child: Stack(
          fit: StackFit.expand,
          children: [
            _PhotoImage(file: file),
            if (onChange != null)
              PositionedDirectional(
                top: 12,
                end: 12,
                child: Material(
                  color: AppColors.surface,
                  shape: const StadiumBorder(),
                  child: InkWell(
                    key: const ValueKey('meal-photo-change'),
                    onTap: onChange,
                    customBorder: const StadiumBorder(),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 7,
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          const Icon(
                            Icons.image_outlined,
                            size: 16,
                            color: AppColors.ink,
                          ),
                          const SizedBox(width: 6),
                          Text(l10n.mealChange, style: AppTextStyles.label),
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
}

/// The photo itself, with a neutral placeholder when it cannot be read.
class _PhotoImage extends StatelessWidget {
  const _PhotoImage({required this.file});

  final File file;

  @override
  Widget build(BuildContext context) {
    return Image.file(
      file,
      fit: BoxFit.cover,
      errorBuilder: (_, _, _) => const ColoredBox(
        color: AppColors.neutralTint,
        child: Icon(
          Icons.broken_image_outlined,
          size: 40,
          color: AppColors.neutralMark,
        ),
      ),
    );
  }
}
