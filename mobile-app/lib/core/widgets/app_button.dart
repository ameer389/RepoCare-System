import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_gradients.dart';
import '../theme/app_radius.dart';
import '../theme/app_text_styles.dart';

enum AppButtonVariant {
  /// Brand fill (optionally the brand gradient via `useGradient`).
  primary,

  /// White with a border, ink text.
  secondary,

  /// Brand-tint fill, brand text.
  soft,

  /// White square with a red-tinted border and a red icon. Requires
  /// `icon` and `semanticLabel`; the label is not rendered.
  destructiveIcon,

  /// White fill with brand-dark text, for actions on the navy hero card.
  onDark,

  /// Red fill with white text, for confirming an irreversible action
  /// (e.g. "Delete" in a confirmation dialog).
  destructive,

  /// Red-tint fill with red text, for offering an irreversible action at the
  /// bottom of a screen (e.g. "Delete analysis") before its confirmation.
  destructiveSoft,
}

enum AppButtonIconPosition { leading, trailing }

/// Reusable app button with loading, variant, and optional icon support.
class AppButton extends StatelessWidget {
  const AppButton({
    required this.label,
    required this.onPressed,
    this.isLoading = false,
    this.variant = AppButtonVariant.primary,
    this.icon,
    this.iconPosition = AppButtonIconPosition.leading,
    this.expand = true,
    this.useGradient = false,
    this.semanticLabel,
    this.dense = false,
    double? height,
    super.key,
  }) : height = height ?? (dense ? denseHeight : defaultHeight),
       assert(
         variant != AppButtonVariant.destructiveIcon ||
             (icon != null && semanticLabel != null),
         'destructiveIcon needs an icon and a semanticLabel',
       );

  final String label;
  final VoidCallback? onPressed;
  final bool isLoading;
  final AppButtonVariant variant;
  final IconData? icon;
  final AppButtonIconPosition iconPosition;
  final bool expand;

  /// Primary only: fill with `AppGradients.brandButton`.
  final bool useGradient;

  /// Accessibility label; required for [AppButtonVariant.destructiveIcon].
  final String? semanticLabel;

  /// Compact in-card size: 36 high, 13px label, [AppRadius.sm] corners.
  final bool dense;
  final double height;

  static const double defaultHeight = 52;
  static const double denseHeight = 36;

  @override
  Widget build(BuildContext context) {
    final enabled = !isLoading && onPressed != null;
    final radius = dense ? AppRadius.sm : AppRadius.md;
    final shape = RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(radius),
    );
    final textStyle = dense
        ? AppTextStyles.label.copyWith(fontWeight: FontWeight.w600)
        : AppTextStyles.button;
    final padding = dense ? const EdgeInsets.symmetric(horizontal: 14) : null;

    if (variant == AppButtonVariant.destructiveIcon) {
      return _DestructiveIconButton(
        icon: icon!,
        semanticLabel: semanticLabel!,
        onPressed: isLoading ? null : onPressed,
        isLoading: isLoading,
        size: height,
      );
    }

    final spinnerColor = switch (variant) {
      AppButtonVariant.primary ||
      AppButtonVariant.destructive => AppColors.onDark,
      AppButtonVariant.onDark => AppColors.brandDark,
      AppButtonVariant.destructiveSoft => AppColors.highText,
      _ => AppColors.brand,
    };
    final child = isLoading
        ? SizedBox.square(
            dimension: dense ? 16 : 20,
            child: CircularProgressIndicator(
              strokeWidth: 2,
              color: spinnerColor,
            ),
          )
        : _ButtonLabel(
            label: label,
            icon: icon,
            iconPosition: iconPosition,
            iconSize: dense ? 16 : 20,
          );

    final gradient = variant == AppButtonVariant.primary && useGradient;

    // Chooses the visual style without changing each screen's button code.
    Widget button = switch (variant) {
      AppButtonVariant.primary => FilledButton(
        onPressed: isLoading ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: gradient && enabled
              ? Colors.transparent
              : AppColors.primary,
          foregroundColor: AppColors.onDark,
          shadowColor: Colors.transparent,
          textStyle: textStyle,
          padding: padding,
          shape: shape,
        ),
        child: child,
      ),
      AppButtonVariant.secondary => OutlinedButton(
        onPressed: isLoading ? null : onPressed,
        style: OutlinedButton.styleFrom(
          backgroundColor: AppColors.surface,
          foregroundColor: AppColors.ink,
          side: const BorderSide(color: AppColors.border),
          textStyle: textStyle.copyWith(fontWeight: FontWeight.w500),
          padding: padding,
          shape: shape,
        ),
        child: child,
      ),
      AppButtonVariant.soft => FilledButton(
        onPressed: isLoading ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.brandTint,
          foregroundColor: AppColors.brand,
          disabledBackgroundColor: AppColors.neutralTint,
          textStyle: textStyle,
          padding: padding,
          shape: shape,
        ),
        child: child,
      ),
      AppButtonVariant.onDark => FilledButton(
        onPressed: isLoading ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.surface,
          foregroundColor: AppColors.brandDark,
          disabledBackgroundColor: AppColors.onDarkGlass,
          disabledForegroundColor: AppColors.onDarkSecondary,
          textStyle: textStyle,
          padding: padding,
          shape: shape,
        ),
        child: child,
      ),
      AppButtonVariant.destructive => FilledButton(
        onPressed: isLoading ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.high,
          foregroundColor: AppColors.onDark,
          disabledBackgroundColor: AppColors.neutralTint,
          shadowColor: Colors.transparent,
          textStyle: textStyle,
          padding: padding,
          shape: shape,
        ),
        child: child,
      ),
      AppButtonVariant.destructiveSoft => FilledButton(
        onPressed: isLoading ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.highTint,
          foregroundColor: AppColors.highText,
          disabledBackgroundColor: AppColors.neutralTint,
          shadowColor: Colors.transparent,
          textStyle: textStyle,
          padding: padding,
          shape: shape,
        ),
        child: child,
      ),
      AppButtonVariant.destructiveIcon => throw StateError('handled above'),
    };

    if (gradient && enabled) {
      button = DecoratedBox(
        decoration: BoxDecoration(
          gradient: AppGradients.brandButton,
          borderRadius: BorderRadius.circular(radius),
        ),
        child: button,
      );
    }

    if (semanticLabel != null) {
      button = Semantics(label: semanticLabel, child: button);
    }

    return SizedBox(
      width: expand ? double.infinity : null,
      height: height,
      child: button,
    );
  }
}

class _DestructiveIconButton extends StatelessWidget {
  const _DestructiveIconButton({
    required this.icon,
    required this.semanticLabel,
    required this.onPressed,
    required this.isLoading,
    required this.size,
  });

  final IconData icon;
  final String semanticLabel;
  final VoidCallback? onPressed;
  final bool isLoading;
  final double size;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(AppRadius.md);
    return Semantics(
      container: true,
      button: true,
      enabled: onPressed != null,
      label: semanticLabel,
      excludeSemantics: true,
      onTap: onPressed,
      child: SizedBox.square(
        dimension: size,
        child: Material(
          color: AppColors.surface,
          shape: RoundedRectangleBorder(
            borderRadius: radius,
            side: BorderSide(color: AppColors.high.withValues(alpha: 0.24)),
          ),
          child: InkWell(
            onTap: onPressed,
            borderRadius: radius,
            child: Center(
              child: isLoading
                  ? const SizedBox.square(
                      dimension: 18,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        color: AppColors.highText,
                      ),
                    )
                  : Icon(icon, size: 20, color: AppColors.highText),
            ),
          ),
        ),
      ),
    );
  }
}

class _ButtonLabel extends StatelessWidget {
  const _ButtonLabel({
    required this.label,
    required this.iconPosition,
    required this.iconSize,
    this.icon,
  });

  final String label;
  final IconData? icon;
  final AppButtonIconPosition iconPosition;
  final double iconSize;

  @override
  Widget build(BuildContext context) {
    if (icon == null) {
      return Text(label);
    }

    final children = [
      // Directional Material icons (arrow_forward_rounded, chevrons…) carry
      // matchTextDirection, so Flutter mirrors them in RTL: "forward" points
      // toward the end edge (left in Arabic). No manual swapping here, which
      // used to flip them twice.
      Icon(icon, size: iconSize),
      SizedBox(width: iconSize <= 16 ? 6 : 8),
      Flexible(child: Text(label, overflow: TextOverflow.ellipsis)),
    ];

    return Row(
      mainAxisSize: MainAxisSize.min,
      mainAxisAlignment: MainAxisAlignment.center,
      children: iconPosition == AppButtonIconPosition.leading
          ? children
          : children.reversed.toList(),
    );
  }
}
