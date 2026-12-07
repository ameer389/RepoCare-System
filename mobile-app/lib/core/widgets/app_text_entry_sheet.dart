import 'package:flutter/material.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text_styles.dart';
import 'app_button.dart';
import 'app_text_field.dart';

/// Checks a value typed into an [showAppTextEntrySheet]: returns the error to
/// show under the field, or null to accept it. [raw] is the text as typed,
/// [trimmed] the same without surrounding spaces.
typedef AppTextEntryValidator = String? Function(String raw, String trimmed);

/// Themed bottom sheet with one text field and Cancel / confirm actions, for
/// adding a single value to a list (a condition, an allergy…).
///
/// The confirm action (and "done" on the keyboard) runs [validate]; an error
/// keeps the sheet open and shows under the field. Returns the trimmed value
/// once accepted, or null when cancelled.
Future<String?> showAppTextEntrySheet(
  BuildContext context, {
  required String title,
  required AppTextEntryValidator validate,
  String? hint,
  String? confirmLabel,
  int maxLength = 100,
  Key fieldKey = AppTextEntrySheet.defaultFieldKey,
  Key confirmKey = AppTextEntrySheet.defaultConfirmKey,
}) {
  return showModalBottomSheet<String>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => AppTextEntrySheet(
      title: title,
      hint: hint,
      confirmLabel: confirmLabel,
      validate: validate,
      maxLength: maxLength,
      fieldKey: fieldKey,
      confirmKey: confirmKey,
    ),
  );
}

/// Content of [showAppTextEntrySheet]; lifts itself above the keyboard.
class AppTextEntrySheet extends StatefulWidget {
  const AppTextEntrySheet({
    required this.title,
    required this.validate,
    this.hint,
    this.confirmLabel,
    this.maxLength = 100,
    this.fieldKey = defaultFieldKey,
    this.confirmKey = defaultConfirmKey,
    super.key,
  });

  final String title;
  final String? hint;

  /// Defaults to `l10n.add`.
  final String? confirmLabel;
  final AppTextEntryValidator validate;
  final int maxLength;
  final Key fieldKey;
  final Key confirmKey;

  static const defaultFieldKey = ValueKey('app-text-entry-field');
  static const defaultConfirmKey = ValueKey('app-text-entry-confirm');
  static const cancelKey = ValueKey('app-text-entry-cancel');

  @override
  State<AppTextEntrySheet> createState() => _AppTextEntrySheetState();
}

class _AppTextEntrySheetState extends State<AppTextEntrySheet> {
  final _controller = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _submit() {
    final raw = _controller.text;
    final trimmed = raw.trim();
    final error = widget.validate(raw, trimmed);
    if (error != null) {
      setState(() => _error = error);
      return;
    }
    Navigator.of(context).pop(trimmed);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        0,
        AppSpacing.screenPadding,
        AppSpacing.md + MediaQuery.viewInsetsOf(context).bottom,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Semantics(
            header: true,
            child: Text(widget.title, style: AppTextStyles.title),
          ),
          const SizedBox(height: AppSpacing.md),
          AppTextField(
            key: widget.fieldKey,
            controller: _controller,
            hint: widget.hint,
            autofocus: true,
            maxLength: widget.maxLength,
            textInputAction: TextInputAction.done,
            errorText: _error,
            onChanged: (_) {
              if (_error != null) setState(() => _error = null);
            },
            onSubmitted: (_) => _submit(),
          ),
          const SizedBox(height: AppSpacing.md),
          Row(
            children: [
              Expanded(
                child: AppButton(
                  key: AppTextEntrySheet.cancelKey,
                  label: l10n.cancel,
                  variant: AppButtonVariant.secondary,
                  onPressed: () => Navigator.of(context).pop(),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: AppButton(
                  key: widget.confirmKey,
                  label: widget.confirmLabel ?? l10n.add,
                  onPressed: _submit,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
