import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/widgets/app_detail_frame.dart';
import '../../../../../core/widgets/app_info_note.dart';
import '../../../../../core/widgets/app_text_field.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/profile_edit_controller.dart';
import '../../health_profile_labels.dart';
import '../../providers/profile_providers.dart';
import '../profile/profile_avatar.dart';
import '../profile/profile_section.dart';
import 'decimal_text_input_formatter.dart';
import 'edit_email_field.dart';
import 'edit_field_pair.dart';
import 'edit_gender_tabs.dart';
import 'edit_list_field.dart';

/// The Edit profile form: avatar, personal details, body measurements, the
/// four health lists and the privacy note. Every change goes straight to
/// the controller; the text fields start from the loaded profile.
class EditProfileForm extends ConsumerStatefulWidget {
  const EditProfileForm({required this.state, super.key});

  final ProfileEditState state;

  static const listKey = ValueKey('edit-profile-list');

  @override
  ConsumerState<EditProfileForm> createState() => _EditProfileFormState();
}

class _EditProfileFormState extends ConsumerState<EditProfileForm> {
  late final _fullName = TextEditingController(text: widget.state.fullName);
  late final _email = TextEditingController(text: widget.state.email);
  late final _age = TextEditingController(text: widget.state.age);
  late final _height = TextEditingController(text: widget.state.heightCm);
  late final _weight = TextEditingController(text: widget.state.weightKg);

  @override
  void dispose() {
    _fullName.dispose();
    _email.dispose();
    _age.dispose();
    _height.dispose();
    _weight.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final state = widget.state;
    final controller = ref.read(profileEditControllerProvider.notifier);
    const sectionGap = SizedBox(height: AppSpacing.lg);
    const fieldGap = SizedBox(height: AppSpacing.md);
    const decimalKeyboard = TextInputType.numberWithOptions(decimal: true);

    return ListView(
      key: EditProfileForm.listKey,
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.sm,
        AppSpacing.screenPadding,
        AppDetailFrame.bodyBottomPadding(context, hasActionBar: true),
      ),
      children: [
        Center(child: ProfileAvatar(fullName: state.fullName, size: 72)),
        sectionGap,
        ProfileSection(
          title: l10n.personalDetails,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AppTextField(
                key: const ValueKey('edit-full-name-field'),
                controller: _fullName,
                label: l10n.fullName,
                labelPlacement: AppTextFieldLabel.above,
                errorText: state.fullNameError,
                keyboardType: TextInputType.name,
                textInputAction: TextInputAction.next,
                autofillHints: const [AutofillHints.name],
                onChanged: controller.updateFullName,
              ),
              fieldGap,
              EditEmailField(controller: _email),
              fieldGap,
              AppTextField(
                key: const ValueKey('edit-age-field'),
                controller: _age,
                label: l10n.age,
                labelPlacement: AppTextFieldLabel.above,
                suffixText: l10n.yearsUnit,
                errorText: state.ageError,
                keyboardType: TextInputType.number,
                textInputAction: TextInputAction.next,
                inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                onChanged: controller.updateAge,
              ),
              fieldGap,
              EditGenderTabs(
                gender: state.gender,
                errorText: state.genderError,
                onChanged: controller.updateGender,
              ),
            ],
          ),
        ),
        sectionGap,
        ProfileSection(
          title: l10n.bodyMetrics,
          child: EditFieldPair(
            first: AppTextField(
              key: const ValueKey('edit-height-field'),
              controller: _height,
              label: l10n.height,
              labelPlacement: AppTextFieldLabel.above,
              suffixText: l10n.centimetersUnit,
              errorText: state.heightError,
              keyboardType: decimalKeyboard,
              textInputAction: TextInputAction.next,
              inputFormatters: [DecimalTextInputFormatter()],
              onChanged: controller.updateHeight,
            ),
            second: AppTextField(
              key: const ValueKey('edit-weight-field'),
              controller: _weight,
              label: l10n.weight,
              labelPlacement: AppTextFieldLabel.above,
              suffixText: l10n.kilogramsUnit,
              errorText: state.weightError,
              keyboardType: decimalKeyboard,
              textInputAction: TextInputAction.done,
              inputFormatters: [DecimalTextInputFormatter()],
              onChanged: controller.updateWeight,
            ),
          ),
        ),
        sectionGap,
        ProfileSection(
          title: l10n.conditionsAndGoals,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              EditListField(
                listKey: 'chronic',
                list: HealthProfileList.conditions,
                title: l10n.chronicConditions,
                values: state.chronicConditions,
                errorText: state.listErrors['chronicConditions'],
                onAdd: controller.addChronicCondition,
                onRemove: controller.removeChronicCondition,
              ),
              const _ListDivider(),
              EditListField(
                listKey: 'goals',
                list: HealthProfileList.goals,
                title: l10n.healthGoals,
                values: state.healthGoals,
                errorText: state.listErrors['healthGoals'],
                onAdd: controller.addHealthGoal,
                onRemove: controller.removeHealthGoal,
              ),
            ],
          ),
        ),
        sectionGap,
        ProfileSection(
          title: l10n.allergiesAndMedications,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              EditListField(
                listKey: 'allergies',
                list: HealthProfileList.allergies,
                title: l10n.allergies,
                values: state.allergies,
                errorText: state.listErrors['allergies'],
                onAdd: controller.addAllergy,
                onRemove: controller.removeAllergy,
              ),
              const _ListDivider(),
              EditListField(
                listKey: 'medications',
                list: HealthProfileList.medications,
                title: l10n.medications,
                values: state.medications,
                errorText: state.listErrors['medications'],
                onAdd: controller.addMedication,
                onRemove: controller.removeMedication,
              ),
            ],
          ),
        ),
        sectionGap,
        AppInfoNote(
          key: const ValueKey('edit-profile-info-note'),
          icon: Icons.shield_outlined,
          text: l10n.editProfileInfoNote,
        ),
      ],
    );
  }
}

class _ListDivider extends StatelessWidget {
  const _ListDivider();

  @override
  Widget build(BuildContext context) {
    return const Padding(
      padding: EdgeInsets.symmetric(vertical: 14),
      child: Divider(height: 1),
    );
  }
}
