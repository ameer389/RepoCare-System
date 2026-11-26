import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../controllers/profile_edit_controller.dart';
import '../providers/profile_providers.dart';

class EditProfilePage extends ConsumerWidget {
  const EditProfilePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(profileEditControllerProvider);

    return Scaffold(
      backgroundColor: AppColors.background,
      bottomNavigationBar: state.isReady ? _EditActionBar(state: state) : null,
      body: SafeArea(
        child: state.isLoading
            ? const _EditProfileLoading()
            : state.isReady
            ? _EditProfileContent(state: state)
            : _EditProfileLoadError(
                onRetry: () =>
                    ref.read(profileControllerProvider.notifier).retry(),
              ),
      ),
    );
  }
}

class _EditProfileContent extends ConsumerWidget {
  const _EditProfileContent({required this.state});

  final ProfileEditState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.xl,
      ),
      children: [
        _EditHeader(state: state),
        const SizedBox(height: AppSpacing.md),
        _EditAvatar(fullName: state.fullName),
        const SizedBox(height: AppSpacing.lg),
        _SectionTitle(l10n.personalDetails),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Column(
            children: [
              _EditTextField(
                key: const ValueKey('edit-full-name-field'),
                label: l10n.fullName,
                initialValue: state.fullName,
                errorText: state.fullNameError,
                onChanged: ref
                    .read(profileEditControllerProvider.notifier)
                    .updateFullName,
              ),
              const SizedBox(height: AppSpacing.md),
              _EditTextField(
                key: const ValueKey('edit-email-field'),
                label: l10n.email,
                initialValue: state.email,
                enabled: false,
                onChanged: (_) {},
              ),
              const SizedBox(height: AppSpacing.md),
              _ResponsivePair(
                first: _EditTextField(
                  key: const ValueKey('edit-age-field'),
                  label: l10n.age,
                  initialValue: state.age,
                  suffixText: l10n.yearsUnit,
                  errorText: state.ageError,
                  keyboardType: TextInputType.number,
                  inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                  onChanged: ref
                      .read(profileEditControllerProvider.notifier)
                      .updateAge,
                ),
                second: _GenderPicker(state: state),
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        _SectionTitle(l10n.bodyMetrics),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: _ResponsivePair(
            first: _EditTextField(
              key: const ValueKey('edit-height-field'),
              label: l10n.height,
              initialValue: state.heightCm,
              suffixText: l10n.centimetersUnit,
              errorText: state.heightError,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
              ),
              inputFormatters: [_DecimalTextInputFormatter()],
              onChanged: ref
                  .read(profileEditControllerProvider.notifier)
                  .updateHeight,
            ),
            second: _EditTextField(
              key: const ValueKey('edit-weight-field'),
              label: l10n.weight,
              initialValue: state.weightKg,
              suffixText: l10n.kilogramsUnit,
              errorText: state.weightError,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
              ),
              inputFormatters: [_DecimalTextInputFormatter()],
              onChanged: ref
                  .read(profileEditControllerProvider.notifier)
                  .updateWeight,
            ),
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        _SectionTitle(l10n.conditionsAndGoals),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _EditableChipGroup(
                listKey: 'chronic',
                title: l10n.chronicConditions,
                values: state.chronicConditions,
                errorText: state.listErrors['chronicConditions'],
                color: const Color(0xFFFFB74D),
                onAdd: ref
                    .read(profileEditControllerProvider.notifier)
                    .addChronicCondition,
                onRemove: ref
                    .read(profileEditControllerProvider.notifier)
                    .removeChronicCondition,
              ),
              const SizedBox(height: AppSpacing.md),
              _EditableChipGroup(
                listKey: 'goals',
                title: l10n.healthGoals,
                values: state.healthGoals,
                errorText: state.listErrors['healthGoals'],
                color: AppColors.sky,
                onAdd: ref
                    .read(profileEditControllerProvider.notifier)
                    .addHealthGoal,
                onRemove: ref
                    .read(profileEditControllerProvider.notifier)
                    .removeHealthGoal,
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        _SectionTitle(l10n.allergiesAndMedications),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _EditableChipGroup(
                listKey: 'allergies',
                title: l10n.allergies,
                values: state.allergies,
                errorText: state.listErrors['allergies'],
                color: const Color(0xFFFF8AA3),
                onAdd: ref
                    .read(profileEditControllerProvider.notifier)
                    .addAllergy,
                onRemove: ref
                    .read(profileEditControllerProvider.notifier)
                    .removeAllergy,
              ),
              const SizedBox(height: AppSpacing.md),
              _EditableChipGroup(
                listKey: 'medications',
                title: l10n.medications,
                values: state.medications,
                errorText: state.listErrors['medications'],
                color: AppColors.teal,
                onAdd: ref
                    .read(profileEditControllerProvider.notifier)
                    .addMedication,
                onRemove: ref
                    .read(profileEditControllerProvider.notifier)
                    .removeMedication,
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          l10n.editProfileInfoNote,
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            height: 1.35,
            fontWeight: FontWeight.w600,
          ),
        ),
        if (state.submitError != null) ...[
          const SizedBox(height: AppSpacing.md),
          _SubmitError(message: state.submitError!),
        ],
      ],
    );
  }
}

class _EditHeader extends StatelessWidget {
  const _EditHeader({required this.state});

  final ProfileEditState state;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 56,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(24),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          IconButton(
            tooltip: l10n.backTooltip,
            onPressed: () => _leaveEditProfile(context, state),
            icon: const BackButtonIcon(),
            color: Colors.white,
          ),
          Expanded(
            child: Text(
              l10n.editProfile,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w900,
              ),
            ),
          ),
          const SizedBox(width: 48),
        ],
      ),
    );
  }
}

class _EditAvatar extends StatelessWidget {
  const _EditAvatar({required this.fullName});

  final String fullName;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: CircleAvatar(
        radius: 42,
        backgroundColor: AppColors.surface,
        child: CircleAvatar(
          radius: 38,
          backgroundColor: AppColors.sky.withValues(alpha: 0.14),
          child: Text(
            _initialFrom(fullName),
            style: Theme.of(context).textTheme.headlineMedium?.copyWith(
              color: AppColors.blue,
              fontWeight: FontWeight.w900,
            ),
          ),
        ),
      ),
    );
  }
}

class _GenderPicker extends ConsumerWidget {
  const _GenderPicker({required this.state});

  final ProfileEditState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          l10n.gender,
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        Container(
          height: 48,
          padding: const EdgeInsets.all(4),
          decoration: BoxDecoration(
            color: AppColors.background,
            border: Border.all(color: const Color(0xFFE2EAF4)),
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
          child: Row(
            children: [
              Expanded(
                child: _GenderOption(
                  label: l10n.male,
                  value: 'MALE',
                  selectedValue: state.gender,
                ),
              ),
              Expanded(
                child: _GenderOption(
                  label: l10n.female,
                  value: 'FEMALE',
                  selectedValue: state.gender,
                ),
              ),
            ],
          ),
        ),
        if (state.genderError != null) ...[
          const SizedBox(height: AppSpacing.xs),
          Text(
            state.genderError!,
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
              color: AppColors.error,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ],
    );
  }
}

class _GenderOption extends ConsumerWidget {
  const _GenderOption({
    required this.label,
    required this.value,
    required this.selectedValue,
  });

  final String label;
  final String value;
  final String selectedValue;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final isSelected = selectedValue == value;

    return Material(
      color: isSelected ? AppColors.surface : Colors.transparent,
      borderRadius: BorderRadius.circular(AppRadius.sm),
      child: InkWell(
        key: ValueKey('edit-gender-$value'),
        onTap: () => ref
            .read(profileEditControllerProvider.notifier)
            .updateGender(value),
        borderRadius: BorderRadius.circular(AppRadius.sm),
        child: Center(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.labelMedium?.copyWith(
              color: isSelected ? AppColors.blue : AppColors.textSecondary,
              fontWeight: FontWeight.w900,
            ),
          ),
        ),
      ),
    );
  }
}

class _EditableChipGroup extends StatelessWidget {
  const _EditableChipGroup({
    required this.listKey,
    required this.title,
    required this.values,
    this.errorText,
    required this.color,
    required this.onAdd,
    required this.onRemove,
  });

  final String listKey;
  final String title;
  final List<String> values;
  final String? errorText;
  final Color color;
  final ValueChanged<String> onAdd;
  final ValueChanged<String> onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          title.toUpperCase(),
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w900,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Wrap(
          spacing: AppSpacing.sm,
          runSpacing: AppSpacing.sm,
          children: [
            for (final value in values)
              _EditableChip(
                key: ValueKey('edit-chip-$listKey-$value'),
                label: value,
                color: color,
                removeTooltip: l10n.remove,
                removeKey: ValueKey('edit-remove-$listKey-$value'),
                onRemove: () => onRemove(value),
              ),
            _AddChipButton(
              key: ValueKey('edit-add-$listKey'),
              label: l10n.add,
              onPressed: () => _showAddValueDialog(context, values, onAdd),
            ),
          ],
        ),
        if (errorText != null) ...[
          const SizedBox(height: AppSpacing.xs),
          Text(errorText!, style: const TextStyle(color: AppColors.error)),
        ],
      ],
    );
  }
}

class _EditableChip extends StatelessWidget {
  const _EditableChip({
    super.key,
    required this.label,
    required this.color,
    required this.removeTooltip,
    required this.removeKey,
    required this.onRemove,
  });

  final String label;
  final Color color;
  final String removeTooltip;
  final Key removeKey;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsetsDirectional.only(
        start: AppSpacing.md,
        end: AppSpacing.xs,
        top: AppSpacing.xs,
        bottom: AppSpacing.xs,
      ),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: color.withValues(alpha: 0.35)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Flexible(
            child: Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                color: Color.alphaBlend(
                  color.withValues(alpha: 0.65),
                  AppColors.ink,
                ),
                fontWeight: FontWeight.w900,
              ),
            ),
          ),
          const SizedBox(width: AppSpacing.xs),
          Tooltip(
            message: removeTooltip,
            child: InkWell(
              key: removeKey,
              onTap: onRemove,
              borderRadius: BorderRadius.circular(10),
              child: Icon(
                Icons.close_rounded,
                size: 16,
                color: AppColors.textSecondary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _AddChipButton extends StatelessWidget {
  const _AddChipButton({
    super.key,
    required this.label,
    required this.onPressed,
  });

  final String label;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.surface,
      borderRadius: BorderRadius.circular(18),
      child: InkWell(
        onTap: onPressed,
        borderRadius: BorderRadius.circular(18),
        child: Container(
          padding: const EdgeInsets.symmetric(
            horizontal: AppSpacing.md,
            vertical: AppSpacing.sm,
          ),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(18),
            border: Border.all(color: const Color(0xFFE2EAF4)),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.add_rounded, size: 16, color: AppColors.blue),
              const SizedBox(width: AppSpacing.xs),
              Text(
                label,
                style: Theme.of(context).textTheme.bodySmall?.copyWith(
                  color: AppColors.blue,
                  fontWeight: FontWeight.w800,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _EditActionBar extends ConsumerWidget {
  const _EditActionBar({required this.state});

  final ProfileEditState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);

    return SafeArea(
      top: false,
      child: Container(
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          AppSpacing.sm,
          AppSpacing.md,
          AppSpacing.md,
        ),
        decoration: const BoxDecoration(color: AppColors.background),
        child: Row(
          children: [
            Expanded(
              child: OutlinedButton(
                key: const ValueKey('edit-cancel-button'),
                onPressed: state.isSubmitting
                    ? null
                    : () => _leaveEditProfile(context, state),
                style: OutlinedButton.styleFrom(
                  foregroundColor: AppColors.textPrimary,
                  backgroundColor: AppColors.surface,
                  side: const BorderSide(color: Color(0xFFE2EAF4)),
                  minimumSize: const Size.fromHeight(54),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(AppRadius.md),
                  ),
                ),
                child: Text(l10n.cancel),
              ),
            ),
            const SizedBox(width: AppSpacing.sm),
            Expanded(
              flex: 2,
              child: FilledButton(
                key: const ValueKey('edit-save-button'),
                onPressed: state.isSubmitting
                    ? null
                    : () async {
                        final success = await ref
                            .read(profileEditControllerProvider.notifier)
                            .submit(l10n);
                        if (!success || !context.mounted) {
                          return;
                        }

                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(
                            content: Text(l10n.profileUpdatedSuccessfully),
                          ),
                        );
                        context.go(AppRoutes.profile);
                      },
                style: FilledButton.styleFrom(
                  backgroundColor: AppColors.blue,
                  minimumSize: const Size.fromHeight(54),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(AppRadius.md),
                  ),
                ),
                child: state.isSubmitting
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          color: Colors.white,
                        ),
                      )
                    : Text(
                        l10n.saveChanges,
                        textAlign: TextAlign.center,
                        style: const TextStyle(fontWeight: FontWeight.w900),
                      ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _EditTextField extends StatelessWidget {
  const _EditTextField({
    super.key,
    required this.label,
    required this.initialValue,
    required this.onChanged,
    this.errorText,
    this.enabled = true,
    this.suffixText,
    this.keyboardType,
    this.inputFormatters,
  });

  final String label;
  final String initialValue;
  final ValueChanged<String> onChanged;
  final String? errorText;
  final bool enabled;
  final String? suffixText;
  final TextInputType? keyboardType;
  final List<TextInputFormatter>? inputFormatters;

  @override
  Widget build(BuildContext context) {
    return TextFormField(
      initialValue: initialValue,
      enabled: enabled,
      readOnly: !enabled,
      keyboardType: keyboardType,
      inputFormatters: inputFormatters,
      onChanged: onChanged,
      style: Theme.of(context).textTheme.bodyMedium?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w700,
      ),
      decoration: InputDecoration(
        labelText: label,
        errorText: errorText,
        suffixText: suffixText,
        filled: true,
        fillColor: enabled ? AppColors.background : const Color(0xFFEFF4FA),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.md),
          borderSide: const BorderSide(color: Color(0xFFE2EAF4)),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.md),
          borderSide: const BorderSide(color: Color(0xFFE2EAF4)),
        ),
        disabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.md),
          borderSide: const BorderSide(color: Color(0xFFE2EAF4)),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.md),
          borderSide: const BorderSide(color: AppColors.sky, width: 1.5),
        ),
        contentPadding: const EdgeInsets.symmetric(
          horizontal: AppSpacing.md,
          vertical: AppSpacing.sm,
        ),
      ),
    );
  }
}

class _ResponsivePair extends StatelessWidget {
  const _ResponsivePair({required this.first, required this.second});

  final Widget first;
  final Widget second;

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        if (constraints.maxWidth < 360) {
          return Column(
            children: [
              first,
              const SizedBox(height: AppSpacing.md),
              second,
            ],
          );
        }

        return Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(child: first),
            const SizedBox(width: AppSpacing.sm),
            Expanded(child: second),
          ],
        );
      },
    );
  }
}

class _SubmitError extends StatelessWidget {
  const _SubmitError({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.error.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Text(
        message,
        style: Theme.of(context).textTheme.bodySmall?.copyWith(
          color: AppColors.error,
          fontWeight: FontWeight.w800,
        ),
      ),
    );
  }
}

class _EditProfileLoading extends StatelessWidget {
  const _EditProfileLoading();

  @override
  Widget build(BuildContext context) {
    return const Center(child: CircularProgressIndicator());
  }
}

class _EditProfileLoadError extends StatelessWidget {
  const _EditProfileLoadError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Center(
      child: Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.cloud_off_rounded,
              color: AppColors.textSecondary,
              size: 48,
            ),
            const SizedBox(height: AppSpacing.md),
            Text(
              l10n.unableToLoadProfile,
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            FilledButton.icon(
              onPressed: onRetry,
              icon: const Icon(Icons.refresh_rounded),
              label: Text(l10n.retry),
            ),
          ],
        ),
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle(this.title);

  final String title;

  @override
  Widget build(BuildContext context) {
    return Text(
      title,
      style: Theme.of(context).textTheme.titleMedium?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w900,
      ),
    );
  }
}

class _DecimalTextInputFormatter extends TextInputFormatter {
  @override
  TextEditingValue formatEditUpdate(
    TextEditingValue oldValue,
    TextEditingValue newValue,
  ) {
    final text = newValue.text;
    if (text.isEmpty || RegExp(r'^\d*\.?\d*$').hasMatch(text)) {
      return newValue;
    }

    return oldValue;
  }
}

Future<void> _showAddValueDialog(
  BuildContext context,
  List<String> existing,
  ValueChanged<String> onAdd,
) async {
  final l10n = AppLocalizations.of(context);
  var inputValue = '';
  String? errorText;

  final value = await showDialog<String>(
    context: context,
    builder: (context) {
      return StatefulBuilder(
        builder: (context, setDialogState) => AlertDialog(
          title: Text(l10n.enterValue),
          content: TextField(
            key: const ValueKey('edit-add-value-field'),
            autofocus: true,
            maxLength: 100,
            decoration: InputDecoration(
              hintText: l10n.enterValue,
              errorText: errorText,
            ),
            textInputAction: TextInputAction.done,
            onChanged: (value) => inputValue = value,
            onSubmitted: (value) {
              inputValue = value;
              final trimmed = value.trim();
              if (trimmed.isEmpty || value.length > 100) {
                setDialogState(() => errorText = l10n.validationListItem);
              } else if (existing.length >= 20) {
                setDialogState(() => errorText = l10n.validationListLimit);
              } else if (existing.contains(trimmed)) {
                setDialogState(() => errorText = l10n.validationListDuplicate);
              } else {
                Navigator.of(context).pop(trimmed);
              }
            },
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(context).pop(),
              child: Text(l10n.cancel),
            ),
            FilledButton(
              key: const ValueKey('edit-add-value-confirm'),
              onPressed: () {
                final trimmed = inputValue.trim();
                if (trimmed.isEmpty || inputValue.length > 100) {
                  setDialogState(() => errorText = l10n.validationListItem);
                } else if (existing.length >= 20) {
                  setDialogState(() => errorText = l10n.validationListLimit);
                } else if (existing.contains(trimmed)) {
                  setDialogState(
                    () => errorText = l10n.validationListDuplicate,
                  );
                } else {
                  Navigator.of(context).pop(trimmed);
                }
              },
              child: Text(l10n.add),
            ),
          ],
        ),
      );
    },
  );

  final trimmed = value?.trim();
  if (trimmed == null) {
    return;
  }

  onAdd(trimmed);
}

Future<void> _leaveEditProfile(
  BuildContext context,
  ProfileEditState state,
) async {
  if (!state.hasUnsavedChanges) {
    context.go(AppRoutes.profile);
    return;
  }

  final shouldDiscard = await _confirmDiscardChanges(context);
  if (shouldDiscard && context.mounted) {
    context.go(AppRoutes.profile);
  }
}

Future<bool> _confirmDiscardChanges(BuildContext context) async {
  final l10n = AppLocalizations.of(context);

  return await showDialog<bool>(
        context: context,
        builder: (context) {
          return AlertDialog(
            title: Text(l10n.discardChanges),
            content: Text(l10n.youHaveUnsavedChanges),
            actions: [
              TextButton(
                onPressed: () => Navigator.of(context).pop(false),
                child: Text(l10n.stay),
              ),
              FilledButton(
                onPressed: () => Navigator.of(context).pop(true),
                child: Text(l10n.discard),
              ),
            ],
          );
        },
      ) ??
      false;
}

String _initialFrom(String fullName) {
  final trimmed = fullName.trim();
  if (trimmed.isEmpty) {
    return '?';
  }

  return String.fromCharCode(trimmed.runes.first).toUpperCase();
}
