import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';
import '../theme/app_text_styles.dart';
import 'app_status_chip.dart';

/// One selectable option of a choice group (filters, report types, health
/// conditions).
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
    this.exclusive = true,
    super.key,
  }) : tone = null,
       trailing = null;

  /// A static pill in the same shape: not selectable, not a button (e.g. the
  /// data types a source provides, a saved health condition). Unselected
  /// colours unless [tone] is given; [leading] usually a coloured icon.
  ///
  /// [tone] fills the pill with the tone's tint and draws the label (and an
  /// [Icon] in [leading]) in the tone's text colour, e.g.
  /// [AppStatusTone.low] for a chronic condition.
  ///
  /// [trailing] (e.g. a small remove button) sits after the label and keeps
  /// its own semantics and taps.
  const AppChoiceChip.readOnly({
    required this.label,
    this.leading,
    this.dense = true,
    this.tone,
    this.trailing,
    super.key,
  }) : selected = false,
       onSelected = null,
       showCheck = false,
       exclusive = true;

  final String label;
  final bool selected;

  /// Null for [AppChoiceChip.readOnly].
  final VoidCallback? onSelected;

  /// Usually an icon or a small icon tile, before the label.
  final Widget? leading;

  /// Shows [checkIcon] after the label while selected.
  final bool showCheck;
  final bool dense;

  /// Part of a single-choice group (default). Turn off for multi-select
  /// groups, where several chips can be selected at once.
  final bool exclusive;

  /// Colour family of a [AppChoiceChip.readOnly] pill.
  final AppStatusTone? tone;

  /// Optional action after the label of a [AppChoiceChip.readOnly] pill.
  final Widget? trailing;

  static const IconData checkIcon = Icons.check_circle_rounded;

  /// Key of the check mark.
  static const checkKey = ValueKey('app-choice-chip-check');

  static const double denseHeight = 36;
  static const double height = 48;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(dense ? AppRadius.pill : AppRadius.md);
    final toneColors = tone == null ? null : AppStatusColors.of(tone!);
    final borderColor = selected
        ? AppColors.brand
        : toneColors?.tint ?? AppColors.border;
    final textColor = selected
        ? AppColors.brandDark
        : toneColors?.text ?? AppColors.ink;
    final textStyle = AppTextStyles.label.copyWith(
      fontWeight: selected || toneColors != null
          ? FontWeight.w600
          : FontWeight.w500,
      color: textColor,
    );
    final fill = selected
        ? AppColors.brandTint
        : toneColors?.tint ?? AppColors.surface;

    final interactive = onSelected != null;
    final labelRow = Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (leading != null) ...[
          IconTheme.merge(
            data: IconThemeData(color: toneColors?.text, size: dense ? 16 : 18),
            child: leading!,
          ),
          const SizedBox(width: 8),
        ],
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
    );

    final padding = EdgeInsetsDirectional.only(
      start: leading == null ? 14 : (dense ? 10 : 8),
      end: trailing != null
          ? 4
          : showCheck && selected
          ? 10
          : 14,
      top: 6,
      bottom: 6,
    );

    final chip = ConstrainedBox(
      constraints: BoxConstraints(minHeight: dense ? denseHeight : height),
      child: Material(
        color: fill,
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(color: borderColor, width: selected ? 1.5 : 1),
        ),
        child: trailing == null
            ? InkWell(
                onTap: onSelected,
                borderRadius: radius,
                canRequestFocus: interactive,
                child: Padding(padding: padding, child: labelRow),
              )
            : Padding(
                padding: padding,
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Flexible(
                      child: Semantics(
                        container: true,
                        label: label,
                        excludeSemantics: true,
                        child: labelRow,
                      ),
                    ),
                    const SizedBox(width: 4),
                    trailing!,
                  ],
                ),
              ),
      ),
    );

    if (trailing != null) return chip;

    return Semantics(
      container: true,
      button: interactive,
      selected: interactive ? selected : null,
      inMutuallyExclusiveGroup: interactive && exclusive ? true : null,
      label: label,
      excludeSemantics: true,
      onTap: onSelected,
      child: chip,
    );
  }
}
