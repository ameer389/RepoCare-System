import '../../../l10n/app_localizations.dart';

// Content of the CareLink export guide: four steps, each with a [screenshot]
// slot for a verified screenshot (an asset path). No screenshots are shipped
// until they have been verified against the real CareLink site.

abstract final class CareLinkGuideUrls {
  // Medtronic's CareLink entry page for the region (sign-in happens there).
  static final carelink = Uri.parse(
    'https://www.medtronic-diabetes.com/en-MENA/carelink',
  );
}

class CareLinkGuideStep {
  const CareLinkGuideStep({
    required this.number,
    required this.text,
    this.screenshot,
  });

  final int number;
  final String text;
  // Asset path of a verified screenshot; null until one exists.
  final String? screenshot;
}

List<CareLinkGuideStep> careLinkGuideSteps(AppLocalizations l10n) => [
  CareLinkGuideStep(number: 1, text: l10n.careLinkGuideStep1),
  CareLinkGuideStep(number: 2, text: l10n.careLinkGuideStep2),
  CareLinkGuideStep(number: 3, text: l10n.careLinkGuideStep3),
  CareLinkGuideStep(number: 4, text: l10n.careLinkGuideStep4),
];

// Region time zones offered for an export (IANA ids, sent as is). The user's
// earlier import zone is added when it is not in this list.
const careLinkTimeZones = <String>[
  'Asia/Riyadh',
  'Asia/Kuwait',
  'Asia/Bahrain',
  'Asia/Qatar',
  'Asia/Dubai',
  'Asia/Muscat',
  'Asia/Baghdad',
  'Asia/Amman',
  'Asia/Damascus',
  'Asia/Beirut',
  'Asia/Jerusalem',
  'Africa/Cairo',
  'Africa/Khartoum',
  'Africa/Tripoli',
  'Africa/Tunis',
  'Africa/Algiers',
  'Africa/Casablanca',
  'Asia/Aden',
  'Asia/Tehran',
  'Asia/Karachi',
  'Asia/Kolkata',
  'Europe/Istanbul',
  'Europe/London',
  'Europe/Paris',
  'Europe/Berlin',
  'America/New_York',
  'America/Chicago',
  'America/Denver',
  'America/Los_Angeles',
  'Australia/Sydney',
];

// A starting suggestion the user must still confirm: the zone of their last
// import, else Asia/Riyadh when this phone is at UTC+3 right now, else none.
String? suggestedCareLinkTimeZone({
  required String? previousImportZone,
  required Duration deviceOffset,
}) {
  if (previousImportZone != null) {
    return previousImportZone;
  }
  return deviceOffset == const Duration(hours: 3) ? 'Asia/Riyadh' : null;
}
