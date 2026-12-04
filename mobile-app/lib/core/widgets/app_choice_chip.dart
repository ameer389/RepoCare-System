import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';
import '../theme/app_text_styles.dart';

/// One selectable option of a single-choice group (filters, report types).
///
/// Unselected: white with a [AppColors.border] outline and ink text.
/// Selected: [AppColors.brandTint] fill, brand outline, brand-dark text and,
/// with [showCheck], a check mark at the end edge.
///
/// [dense] is the 36-high pill of a horizontal filter row; the default is a
/// 48-high card-like option with [AppRadius.md] corners.
class AppChoiceChip extends StatelessWidget {
  const AppChoiceChip({
    required this.label,
    required this.selected,
    required this.onSelected,
    this.leading,
    this.showCheck = false,
    this.dense = false,
    super.key,
  });

  final String label;
  final bool selected;
  final VoidCallback onSelected;

  /// Usually an icon or a small icon tile, before the label.
  final Widget? leading;

  /// Shows [checkIcon] after the label while selected.
  final bool showCheck;
  final bool dense;

  static const IconData checkIcon = Icons.check_circle_rounded;

  /// Key of the check mark.
  static const checkKey = ValueKey('app-choice-chip-check');

  static const double denseHeight = 36;
  static const double height = 48;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(dense ? AppRadius.pill : AppRadius.md);
    final borderColor = selected ? AppColors.brand : AppColors.border;
    final textStyle = AppTextStyles.label.copyWith(
      fontWeight: selected ? FontWeight.w600 : FontWeight.w500,
      color: selected ? AppColors.brandDark : AppColors.ink,
    );

    return Semantics(
      container: true,
      button: true,
      selected: selected,
      inMutuallyExclusiveGroup: true,
      label: label,
      excludeSemantics: true,
      onTap: onSelected,
      child: ConstrainedBox(
        constraints: BoxConstraints(minHeight: dense ? denseHeight : height),
        child: Material(
          color: selected ? AppColors.brandTint : AppColors.surface,
          shape: RoundedRectangleBorder(
            borderRadius: radius,
            side: BorderSide(color: borderColor, width: selected ? 1.5 : 1),
          ),
          child: InkWell(
            onTap: onSelected,
            borderRadius: radius,
            child: Padding(
              padding: EdgeInsetsDirectional.only(
                start: leading == null ? 14 : (dense ? 10 : 8),
                end: showCheck && selected ? 10 : 14,
                top: 6,
                bottom: 6,
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  if (leading != null) ...[leading!, const SizedBox(width: 8)],
                  Flexible(
                    child: Text(
                      label,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: textStyle,
                    ),
                  ),
                  if (showCheck && selected) ...[
                    const SizedBox(width: 8),
                    const Icon(
                      checkIcon,
                      key: checkKey,
                      size: 18,
                      color: AppColors.brand,
                    ),
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
