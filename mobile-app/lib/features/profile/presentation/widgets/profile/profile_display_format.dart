import 'package:flutter/material.dart';

import '../../../../../l10n/app_localizations.dart';

/// First letter of [fullName] for the avatar, upper-cased; `?` when empty.
String profileInitial(String fullName) {
  final trimmed = fullName.trim();
  if (trimmed.isEmpty) {
    return '?';
  }

  return String.fromCharCode(trimmed.runes.first).toUpperCase();
}

/// Localized gender for display (`MALE` → Male, `FEMALE` → Female); any
/// other stored value as typed; null when not set.
String? profileGenderLabel(String value, AppLocalizations l10n) {
  final normalized = value.trim().toUpperCase();
  if (normalized.isEmpty) {
    return null;
  }
  if (normalized == 'MALE') {
    return l10n.male;
  }
  if (normalized == 'FEMALE') {
    return l10n.female;
  }

  return value.trim();
}

/// A stored measurement as typed by the user: whole numbers without
/// decimals (`174`), others with one decimal (`70.5`). Display only.
String profileNumber(double value) {
  return value.roundToDouble() == value
      ? value.toInt().toString()
      : value.toStringAsFixed(1);
}

/// Shows the "coming soon" message of settings that do not exist yet.
void showProfileComingSoon(BuildContext context) {
  ScaffoldMessenger.of(context).showSnackBar(
    SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
  );
}
