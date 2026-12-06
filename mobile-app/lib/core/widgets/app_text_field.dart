import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text_styles.dart';
import 'bidi_text.dart';

/// Where an [AppTextField] shows its [AppTextField.label].
enum AppTextFieldLabel {
  /// Material floating label inside the field (default).
  inside,

  /// A label line above the field (forms such as sign-in and the profile).
  above,
}

/// Reusable text field wrapper for common app input settings. Borders, fill
/// and the error style come from the app's `InputDecorationTheme`.
class AppTextField extends StatelessWidget {
  const AppTextField({
    this.controller,
    this.label,
    this.hint,
    this.obscureText = false,
    this.keyboardType,
    this.textInputAction,
    this.prefixIcon,
    this.maxLength,
    this.errorText,
    this.onChanged,
    this.maxLines = 1,
    this.showCounter = true,
    this.autofocus = false,
    this.autocorrect = true,
    this.enableSuggestions = true,
    this.autofillHints,
    this.onSubmitted,
    this.textDirection,
    this.labelPlacement = AppTextFieldLabel.inside,
    this.suffixText,
    this.suffixIcon,
    this.inputFormatters,
    this.focusNode,
    this.enabled = true,
    this.readOnly = false,
    this.fillColor,
    super.key,
  });

  final TextEditingController? controller;
  final String? label;
  final String? hint;
  final bool obscureText;
  final TextInputType? keyboardType;
  final TextInputAction? textInputAction;

  /// Icon at the start edge of the field (mail, lock…).
  final IconData? prefixIcon;

  /// Limits the input and shows a `current/max` counter at the end edge,
  /// always laid out left to right (`12/100`, also in Arabic).
  final int? maxLength;

  /// Shown under the field in the error colour; null hides it.
  final String? errorText;
  final ValueChanged<String>? onChanged;

  /// Visible lines of the input (1 by default; more for free notes).
  final int maxLines;

  /// Shows the `current/max` counter when [maxLength] is set. Turn it off for
  /// optional fields whose limit the user is unlikely to reach.
  final bool showCounter;

  final bool autofocus;
  final bool autocorrect;
  final bool enableSuggestions;
  final Iterable<String>? autofillHints;
  final ValueChanged<String>? onSubmitted;

  /// Direction of the typed text, e.g. [TextDirection.ltr] for an email or
  /// a username that must read left to right also in the Arabic UI.
  final TextDirection? textDirection;

  /// Floating label inside the field (default) or a label line above it.
  final AppTextFieldLabel labelPlacement;

  /// Unit after the value (`cm`, `kg`, `yrs`), at the end edge.
  final String? suffixText;

  /// Widget at the end edge, e.g. a show/hide password button or a lock.
  final Widget? suffixIcon;
  final List<TextInputFormatter>? inputFormatters;
  final FocusNode? focusNode;

  /// A disabled field cannot be focused and uses the theme's disabled look.
  final bool enabled;

  /// Shows the value without letting it be edited.
  final bool readOnly;

  /// Overrides the theme fill (e.g. [AppColors.neutralTint] for a locked
  /// value).
  final Color? fillColor;

  /// Key of the counter text.
  static const counterKey = ValueKey('app-text-field-counter');

  /// Key of the label line shown with [AppTextFieldLabel.above].
  static const labelAboveKey = ValueKey('app-text-field-label');

  @override
  Widget build(BuildContext context) {
    final labelAbove = labelPlacement == AppTextFieldLabel.above;
    final field = TextField(
      controller: controller,
      focusNode: focusNode,
      enabled: enabled,
      readOnly: readOnly,
      obscureText: obscureText,
      keyboardType: keyboardType,
      textInputAction: textInputAction,
      inputFormatters: inputFormatters,
      maxLength: maxLength,
      maxLines: maxLines,
      onChanged: onChanged,
      onSubmitted: onSubmitted,
      autofocus: autofocus,
      autocorrect: autocorrect,
      enableSuggestions: enableSuggestions,
      autofillHints: autofillHints,
      textDirection: textDirection,
      style: enabled
          ? AppTextStyles.body
          : AppTextStyles.body.copyWith(color: AppColors.textSecondary),
      buildCounter: maxLength == null
          ? null
          : showCounter
          ? _buildCounter
          : _noCounter,
      decoration: InputDecoration(
        labelText: labelAbove ? null : label,
        hintText: hint,
        errorText: errorText,
        errorMaxLines: 2,
        hintStyle: AppTextStyles.body.copyWith(color: AppColors.textTertiary),
        contentPadding: const EdgeInsets.symmetric(
          horizontal: AppSpacing.md,
          vertical: 14,
        ),
        prefixIcon: prefixIcon == null ? null : Icon(prefixIcon),
        suffixText: suffixText,
        suffixStyle: AppTextStyles.label.copyWith(
          color: AppColors.textSecondary,
        ),
        suffixIcon: suffixIcon,
        fillColor: fillColor,
      ),
    );

    if (!labelAbove || label == null) return field;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(
          label!,
          key: labelAboveKey,
          style: AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: AppSpacing.sm),
        field,
      ],
    );
  }

  static Widget? _noCounter(
    BuildContext context, {
    required int currentLength,
    required bool isFocused,
    required int? maxLength,
  }) => null;

  static Widget? _buildCounter(
    BuildContext context, {
    required int currentLength,
    required bool isFocused,
    required int? maxLength,
  }) {
    return Text(
      bidiLtrIsolate('$currentLength/$maxLength'),
      key: counterKey,
      style: AppTextStyles.micro,
    );
  }
}
