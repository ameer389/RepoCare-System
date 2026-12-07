import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/nightscout_setup_guide.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/device_detail_frame.dart';

// Secondary screen, opened only from the "How to set up Nightscout?" link.
// Links open in the system browser.
class NightscoutSetupGuidePage extends ConsumerWidget {
  const NightscoutSetupGuidePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sections = nightscoutGuideSections(l10n);

    Future<void> open(Uri url) async {
      final messenger = ScaffoldMessenger.maybeOf(context);
      var opened = false;
      try {
        opened = await ref.read(nightscoutLinkLauncherProvider)(url);
      } catch (_) {
        opened = false;
      }
      if (!opened) {
        messenger?.showSnackBar(
          SnackBar(content: Text(l10n.nightscoutGuideLinkFailed)),
        );
      }
    }

    return DeviceDetailFrame(
      title: l10n.nightscoutGuideTitle,
      listKey: const ValueKey('nightscout-guide'),
      fallbackRoute: AppRoutes.devicesGlucoseInsights,
      children: [
        Text(l10n.nightscoutGuideIntro, style: AppTextStyles.bodySecondary),
        const SizedBox(height: AppSpacing.md),
        AppInfoNote(
          key: const ValueKey('nightscout-guide-credentials-notice'),
          text: l10n.nightscoutGuideCredentialsNotice,
          icon: Icons.shield_outlined,
        ),
        for (final section in sections) ...[
          const SizedBox(height: AppSpacing.md),
          _GuideSectionCard(section: section, onOpen: open),
        ],
      ],
    );
  }
}

class _GuideSectionCard extends StatelessWidget {
  const _GuideSectionCard({required this.section, required this.onOpen});

  final NightscoutGuideSection section;
  final Future<void> Function(Uri) onOpen;

  @override
  Widget build(BuildContext context) {
    final screenshot = section.screenshot;
    final note = section.note;

    // One card per section: the steps, then its links as list rows.
    return AppListGroup(
      key: ValueKey('nightscout-guide-section-${section.key}'),
      children: [
        Padding(
          padding: const EdgeInsets.all(AppSpacing.cardPadding),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(section.title, style: AppTextStyles.title),
              const SizedBox(height: AppSpacing.md),
              for (var index = 0; index < section.steps.length; index++) ...[
                if (index > 0) const SizedBox(height: 10),
                _NumberedStep(number: index + 1, text: section.steps[index]),
              ],
              // Verified screenshot slot: empty until a screenshot is verified.
              if (screenshot != null) ...[
                const SizedBox(height: AppSpacing.md),
                ClipRRect(
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  child: Image.asset(
                    screenshot,
                    key: ValueKey('nightscout-guide-screenshot-${section.key}'),
                  ),
                ),
              ],
              if (note != null) ...[
                const SizedBox(height: AppSpacing.md),
                AppInfoNote(
                  key: ValueKey('nightscout-guide-note-${section.key}'),
                  text: note,
                  icon: Icons.warning_amber_rounded,
                  tone: AppInfoNoteTone.warning,
                ),
              ],
            ],
          ),
        ),
        for (final link in section.links)
          _GuideLinkRow(
            key: ValueKey('nightscout-guide-link-${section.key}-${link.key}'),
            label: link.label,
            onTap: () => onOpen(link.url),
          ),
      ],
    );
  }
}

// A numbered step: a brand circle at the start edge, as in the device steps
// timeline.
class _NumberedStep extends StatelessWidget {
  const _NumberedStep({required this.number, required this.text});

  final int number;
  final String text;

  static const double _circle = 24;

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Container(
          width: _circle,
          height: _circle,
          alignment: Alignment.center,
          decoration: const BoxDecoration(
            color: AppColors.brand,
            shape: BoxShape.circle,
          ),
          child: Text(
            '$number',
            style: AppTextStyles.micro.copyWith(
              color: AppColors.onDark,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Padding(
            padding: const EdgeInsets.only(top: 2),
            child: Text(text, style: AppTextStyles.body),
          ),
        ),
      ],
    );
  }
}

// An external link, opened in the system browser.
class _GuideLinkRow extends StatelessWidget {
  const _GuideLinkRow({required this.label, required this.onTap, super.key});

  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      link: true,
      child: AppListRow(
        onTap: onTap,
        title: Text(
          label,
          style: AppTextStyles.label.copyWith(
            color: AppColors.brand,
            fontWeight: FontWeight.w600,
          ),
        ),
        trailing: const Icon(
          Icons.open_in_new_rounded,
          size: 18,
          color: AppColors.brand,
        ),
      ),
    );
  }
}
