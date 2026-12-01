import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/nightscout_setup_guide.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/devices_header.dart';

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

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: ListView(
          key: const ValueKey('nightscout-guide'),
          padding: const EdgeInsets.fromLTRB(
            AppSpacing.lg,
            AppSpacing.md,
            AppSpacing.lg,
            AppSpacing.xl,
          ),
          children: [
            DevicesHeader(
              title: l10n.nightscoutGuideTitle,
              onBack: () => context.canPop()
                  ? context.pop()
                  : context.go(AppRoutes.devicesGlucoseInsights),
            ),
            const SizedBox(height: AppSpacing.lg),
            Text(
              l10n.nightscoutGuideIntro,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w600,
                height: 1.35,
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            _CredentialsNotice(message: l10n.nightscoutGuideCredentialsNotice),
            for (final section in sections) ...[
              const SizedBox(height: AppSpacing.md),
              _GuideSectionCard(section: section, onOpen: open),
            ],
          ],
        ),
      ),
    );
  }
}

class _CredentialsNotice extends StatelessWidget {
  const _CredentialsNotice({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Container(
      key: const ValueKey('nightscout-guide-credentials-notice'),
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.blue.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(Icons.shield_outlined, color: AppColors.blue, size: 20),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Text(
              message,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w700,
                height: 1.35,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _GuideSectionCard extends StatelessWidget {
  const _GuideSectionCard({required this.section, required this.onOpen});

  final NightscoutGuideSection section;
  final Future<void> Function(Uri) onOpen;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final screenshot = section.screenshot;
    final note = section.note;

    return Container(
      key: ValueKey('nightscout-guide-section-${section.key}'),
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            section.title,
            style: textTheme.titleMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          for (var index = 0; index < section.steps.length; index++) ...[
            if (index > 0) const SizedBox(height: AppSpacing.sm),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(
                  width: 24,
                  height: 24,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: AppColors.blue.withValues(alpha: 0.1),
                    shape: BoxShape.circle,
                  ),
                  child: Text(
                    '${index + 1}',
                    style: textTheme.labelMedium?.copyWith(
                      color: AppColors.blue,
                      fontWeight: FontWeight.w900,
                    ),
                  ),
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  child: Text(
                    section.steps[index],
                    style: textTheme.bodyMedium?.copyWith(
                      color: AppColors.textPrimary,
                      fontWeight: FontWeight.w600,
                      height: 1.35,
                    ),
                  ),
                ),
              ],
            ),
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
            Text(
              note,
              key: ValueKey('nightscout-guide-note-${section.key}'),
              style: textTheme.bodySmall?.copyWith(
                color: const Color(0xFFB46A00),
                fontWeight: FontWeight.w700,
                height: 1.35,
              ),
            ),
          ],
          if (section.links.isNotEmpty) ...[
            const SizedBox(height: AppSpacing.sm),
            for (final link in section.links)
              TextButton.icon(
                key: ValueKey(
                  'nightscout-guide-link-${section.key}-${link.key}',
                ),
                onPressed: () => onOpen(link.url),
                style: TextButton.styleFrom(
                  padding: const EdgeInsets.symmetric(
                    horizontal: AppSpacing.xs,
                  ),
                  alignment: AlignmentDirectional.centerStart,
                ),
                icon: const Icon(Icons.open_in_new_rounded, size: 18),
                label: Text(
                  link.label,
                  style: textTheme.bodyMedium?.copyWith(
                    color: AppColors.primary,
                    fontWeight: FontWeight.w700,
                    decoration: TextDecoration.underline,
                    decorationColor: AppColors.primary,
                  ),
                ),
              ),
          ],
        ],
      ),
    );
  }
}
