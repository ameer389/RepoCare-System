import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';
import 'app_button.dart';
import 'app_icon_tile.dart';

/// Centered empty state: icon tile, title, message, optional action.
///
/// Fills the available width by default ([expand]), so an empty state and an
/// error state in the same place always get the same card width regardless
/// of how long their texts are. Set [expand] to false inside an
/// unbounded-width parent (e.g. a horizontal Row without Expanded).
class AppEmptyState extends StatelessWidget {
  const AppEmptyState({
    required this.title,
    this.message,
    this.icon = Icons.inbox_outlined,
    this.iconColor = AppColors.brand,
    this.iconTint = AppColors.brandTint,
    this.actionLabel,
    this.onAction,
    this.actionIcon,
    this.expand = true,
    super.key,
  });

  final String title;
  final String? message;
  final IconData icon;
  final Color iconColor;
  final Color iconTint;
  final String? actionLabel;
  final VoidCallback? onAction;
  final IconData? actionIcon;

  /// Take the full available width (default).
  final bool expand;

  @override
  Widget build(BuildContext context) {
    final content = Padding(
      padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 32),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          AppIconTile(
            icon: icon,
            color: iconColor,
            tint: iconTint,
            size: 56,
            radius: 18,
          ),
          const SizedBox(height: 16),
          Text(title, textAlign: TextAlign.center, style: AppTextStyles.title),
          if (message != null) ...[
            const SizedBox(height: 6),
            Text(
              message!,
              textAlign: TextAlign.center,
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textSecondary,
                height: 1.6,
              ),
            ),
          ],
          if (actionLabel != null && onAction != null) ...[
            const SizedBox(height: 18),
            AppButton(
              label: actionLabel!,
              onPressed: onAction,
              icon: actionIcon,
              variant: AppButtonVariant.soft,
              expand: false,
            ),
          ],
        ],
      ),
    );
    return expand ? SizedBox(width: double.infinity, child: content) : content;
  }
}
