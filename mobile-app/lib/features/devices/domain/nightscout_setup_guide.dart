import '../../../l10n/app_localizations.dart';

// Content of the Nightscout setup guide. Each section has a stable key so
// tests, analytics and later edits can refer to it, and a [screenshot] slot
// where a verified screenshot (an asset path) can be added later. No
// screenshots are shipped until they have been verified.

class NightscoutGuideLink {
  const NightscoutGuideLink({
    required this.key,
    required this.label,
    required this.url,
  });

  final String key;
  final String label;
  final Uri url;
}

class NightscoutGuideSection {
  const NightscoutGuideSection({
    required this.key,
    required this.title,
    required this.steps,
    this.note,
    this.links = const [],
    this.screenshot,
  });

  final String key;
  final String title;
  final List<String> steps;
  // Shown after the steps (verification status, where credentials go).
  final String? note;
  final List<NightscoutGuideLink> links;
  // Asset path of a verified screenshot; null until one exists.
  final String? screenshot;
}

abstract final class NightscoutGuideUrls {
  static final accountSetup = Uri.parse(
    'https://nightscoutpro.com/knowledge-base/account-setup/',
  );
  static final medtronic = Uri.parse(
    'https://nightscoutpro.com/knowledge-base/medtronic/',
  );
  static final dexcom = Uri.parse(
    'https://nightscoutpro.com/knowledge-base/dexcom/',
  );
  static final adminTools = Uri.parse(
    'https://nightscout.github.io/nightscout/admin_tools/',
  );
}

List<NightscoutGuideSection> nightscoutGuideSections(AppLocalizations l10n) {
  final adminTools = NightscoutGuideLink(
    key: 'admin-tools',
    label: l10n.nightscoutGuideLinkAdminTools,
    url: NightscoutGuideUrls.adminTools,
  );
  return [
    NightscoutGuideSection(
      key: 'general',
      title: l10n.nightscoutGuideGeneralTitle,
      steps: [
        l10n.nightscoutGuideGeneralStep1,
        l10n.nightscoutGuideGeneralStep2,
        l10n.nightscoutGuideGeneralStep3,
        l10n.nightscoutGuideGeneralStep4,
        l10n.nightscoutGuideGeneralStep5,
        l10n.nightscoutGuideGeneralStep6,
      ],
      note: l10n.nightscoutGuideGeneralNote,
      links: [
        NightscoutGuideLink(
          key: 'account-setup',
          label: l10n.nightscoutGuideLinkAccountSetup,
          url: NightscoutGuideUrls.accountSetup,
        ),
        adminTools,
      ],
    ),
    NightscoutGuideSection(
      key: 'medtronic',
      title: l10n.nightscoutGuideMedtronicTitle,
      steps: [
        l10n.nightscoutGuideMedtronicStep1,
        l10n.nightscoutGuideMedtronicStep2,
        l10n.nightscoutGuideMedtronicStep3,
        l10n.nightscoutGuideMedtronicStep4,
        l10n.nightscoutGuideMedtronicStep5,
        l10n.nightscoutGuideMedtronicStep6,
        l10n.nightscoutGuideMedtronicStep7,
      ],
      note: l10n.nightscoutGuideMedtronicNote,
      links: [
        NightscoutGuideLink(
          key: 'medtronic',
          label: l10n.nightscoutGuideLinkMedtronic,
          url: NightscoutGuideUrls.medtronic,
        ),
      ],
    ),
    NightscoutGuideSection(
      key: 'dexcom',
      title: l10n.nightscoutGuideDexcomTitle,
      steps: [
        l10n.nightscoutGuideDexcomStep1,
        l10n.nightscoutGuideDexcomStep2,
        l10n.nightscoutGuideDexcomStep3,
        l10n.nightscoutGuideDexcomStep4,
      ],
      note: l10n.nightscoutGuideDexcomNote,
      links: [
        NightscoutGuideLink(
          key: 'dexcom',
          label: l10n.nightscoutGuideLinkDexcom,
          url: NightscoutGuideUrls.dexcom,
        ),
      ],
    ),
    NightscoutGuideSection(
      key: 'existing',
      title: l10n.nightscoutGuideExistingTitle,
      steps: [
        l10n.nightscoutGuideExistingStep1,
        l10n.nightscoutGuideExistingStep2,
      ],
      links: [adminTools],
    ),
  ];
}
