import 'package:flutter/material.dart';

import '../../../../../core/widgets/app_choice_chip.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../health_profile_labels.dart';

/// One saved value of a health profile list as a read-only coloured pill:
/// the list's colour family, the shared icon and the localized label (a
/// custom value as typed). [trailing] adds an action such as remove.
class ProfileHealthChip extends StatelessWidget {
  const ProfileHealthChip({
    required this.list,
    required this.value,
    this.trailing,
    super.key,
  });

  final HealthProfileList list;

  /// The stored value.
  final String value;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final display = healthProfileLabel(
      list,
      value,
      AppLocalizations.of(context),
    );
    return AppChoiceChip.readOnly(
      label: display.label,
      tone: healthProfileTone(list),
      leading: Icon(display.icon),
      trailing: trailing,
    );
  }
}
