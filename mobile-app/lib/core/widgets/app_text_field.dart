import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text_styles.dart';
import 'bidi_text.dart';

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
    super.key,
  });

  final TextEditingController? controller;
  final String? label;
  final String? hint;
  final bool obscureText;
  final TextInputType? keyboardType;
  final TextInputAction? textInputAction;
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

  /// Key of the counter text.
  static const counterKey = ValueKey('app-text-field-counter');

  @override
  Widget build(BuildContext context) {
    return TextField(
      controller: controller,
      obscureText: obscureText,
      keyboardType: keyboardType,
      textInputAction: textInputAction,
      maxLength: maxLength,
      maxLines: maxLines,
      onChanged: onChanged,
      onSubmitted: onSubmitted,
      autofocus: autofocus,
      autocorrect: autocorrect,
      enableSuggestions: enableSuggestions,
      autofillHints: autofillHints,
      textDirection: textDirection,
      style: AppTextStyles.body,
      buildCounter: maxLength == null
          ? null
          : showCounter
          ? _buildCounter
          : _noCounter,
      decoration: InputDecoration(
        labelText: label,
        hintText: hint,
        errorText: errorText,
        errorMaxLines: 2,
        hintStyle: AppTextStyles.body.copyWith(color: AppColors.textTertiary),
        contentPadding: const EdgeInsets.symmetric(
          horizontal: AppSpacing.md,
          vertical: 14,
        ),
        prefixIcon: prefixIcon == null ? null : Icon(prefixIcon),
      ),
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
