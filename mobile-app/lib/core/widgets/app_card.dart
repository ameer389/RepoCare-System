import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';
import '../theme/app_shadows.dart';
import '../theme/app_spacing.dart';

/// White card surface for grouped content: 1px [AppColors.border] outline,
/// [AppRadius.lg] corners and the very subtle [AppShadows.card].
///
/// When [onTap] is set the card gets an ink ripple clipped to its radius.
class AppCard extends StatelessWidget {
  const AppCard({
    required this.child,
    this.padding,
    this.onTap,
    this.radius,
    this.color,
    this.borderColor,
    this.gradient,
    super.key,
  });

  final Widget child;

  /// Defaults to [AppSpacing.cardPadding] on all sides.
  final EdgeInsetsGeometry? padding;
  final VoidCallback? onTap;

  /// Defaults to [AppRadius.lg].
  final double? radius;

  /// Defaults to [AppColors.surface].
  final Color? color;

  /// Defaults to [AppColors.border].
  final Color? borderColor;

  /// Optional fill painted instead of [color] (e.g.
  /// `AppGradients.startEdgeTint`). Directional gradients follow the text
  /// direction.
  final Gradient? gradient;

  @override
  Widget build(BuildContext context) {
    final borderRadius = BorderRadius.circular(radius ?? AppRadius.lg);
    final content = Padding(
      padding: padding ?? const EdgeInsets.all(AppSpacing.cardPadding),
      child: child,
    );

    return DecoratedBox(
      decoration: BoxDecoration(
        borderRadius: borderRadius,
        boxShadow: AppShadows.card,
        gradient: gradient,
      ),
      child: Material(
        color: gradient != null
            ? Colors.transparent
            : color ?? AppColors.surface,
        surfaceTintColor: Colors.transparent,
        clipBehavior: onTap == null ? Clip.none : Clip.antiAlias,
        shape: RoundedRectangleBorder(
          borderRadius: borderRadius,
          side: BorderSide(color: borderColor ?? AppColors.border),
        ),
        child: onTap == null
            ? content
            : InkWell(onTap: onTap, borderRadius: borderRadius, child: content),
      ),
    );
  }
}
