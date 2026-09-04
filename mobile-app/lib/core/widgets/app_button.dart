import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';

enum AppButtonVariant { primary, secondary }

enum AppButtonIconPosition { leading, trailing }

// Reusable app button with loading, variant, and optional icon support.
class AppButton extends StatelessWidget {
  const AppButton({
    required this.label,
    required this.onPressed,
    this.isLoading = false,
    this.variant = AppButtonVariant.primary,
    this.icon,
    this.iconPosition = AppButtonIconPosition.leading,
    this.expand = true,
    super.key,
  });

  final String label;
  final VoidCallback? onPressed;
  final bool isLoading;
  final AppButtonVariant variant;
  final IconData? icon;
  final AppButtonIconPosition iconPosition;
  final bool expand;

  @override
  Widget build(BuildContext context) {
    // Shows a spinner while work is in progress, otherwise shows the label.
    final child = isLoading
        ? const SizedBox.square(
            dimension: 20,
            child: CircularProgressIndicator(strokeWidth: 2),
          )
        : _ButtonLabel(label: label, icon: icon, iconPosition: iconPosition);

    // Chooses the visual style without changing each screen's button code.
    final button = switch (variant) {
      AppButtonVariant.primary => FilledButton(
        onPressed: isLoading ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.primary,
          foregroundColor: Colors.white,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        child: child,
      ),
      AppButtonVariant.secondary => OutlinedButton(
        onPressed: isLoading ? null : onPressed,
        style: OutlinedButton.styleFrom(
          foregroundColor: AppColors.ink,
          side: BorderSide(color: AppColors.ink.withValues(alpha: 0.14)),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        child: child,
      ),
    };

    return SizedBox(
      width: expand ? double.infinity : null,
      height: 52,
      child: button,
    );
  }
}

class _ButtonLabel extends StatelessWidget {
  const _ButtonLabel({
    required this.label,
    required this.iconPosition,
    this.icon,
  });

  final String label;
  final IconData? icon;
  final AppButtonIconPosition iconPosition;

  @override
  Widget build(BuildContext context) {
    final resolvedIcon = _resolveDirectionalIcon(context);

    if (icon == null) {
      return Text(label);
    }

    final children = [
      Icon(resolvedIcon, size: 20),
      const SizedBox(width: 8),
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

  // Flips directional icons for RTL languages such as Arabic.
  IconData? _resolveDirectionalIcon(BuildContext context) {
    if (Directionality.of(context) != TextDirection.rtl) {
      return icon;
    }

    return switch (icon) {
      Icons.arrow_forward_rounded => Icons.arrow_back_rounded,
      Icons.arrow_back_rounded => Icons.arrow_forward_rounded,
      Icons.arrow_back_ios_new_rounded => Icons.arrow_forward_ios_rounded,
      Icons.arrow_forward_ios_rounded => Icons.arrow_back_ios_new_rounded,
      _ => icon,
    };
  }
}
