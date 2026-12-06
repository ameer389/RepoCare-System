import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_gradients.dart';
import '../../../../../core/theme/app_text_styles.dart';
import 'profile_display_format.dart';

/// Round avatar with the user's initial in white on the brand gradient
/// (there is no photo upload: it is always an initial).
class ProfileAvatar extends StatelessWidget {
  const ProfileAvatar({
    required this.fullName,
    this.size = defaultSize,
    this.onDark = false,
    super.key,
  });

  final String fullName;
  final double size;

  /// Adds a frosted outline so the circle stands out on the navy hero card.
  final bool onDark;

  static const double defaultSize = 64;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Container(
        width: size,
        height: size,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          gradient: AppGradients.brandButton,
          border: onDark
              ? Border.all(color: AppColors.onDarkGlassBorder, width: 2)
              : null,
        ),
        child: Text(
          profileInitial(fullName),
          style: AppTextStyles.metricL.copyWith(color: AppColors.onDark),
        ),
      ),
    );
  }
}
