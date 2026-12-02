import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/carelink_export_guide.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/devices_header.dart';

// "How to export your glucose data?": four steps to get a CSV from CareLink
// Personal. The CareLink link opens in the system browser.
class CareLinkExportGuidePage extends ConsumerWidget {
  const CareLinkExportGuidePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;

    Future<void> open() async {
      final messenger = ScaffoldMessenger.maybeOf(context);
      var opened = false;
      try {
        opened = await ref.read(nightscoutLinkLauncherProvider)(
          CareLinkGuideUrls.carelink,
        );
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
          key: const ValueKey('carelink-guide'),
          padding: const EdgeInsets.fromLTRB(
            AppSpacing.lg,
            AppSpacing.md,
            AppSpacing.lg,
            AppSpacing.xl,
          ),
          children: [
            DevicesHeader(
              title: l10n.careLinkGuideTitle,
              onBack: () => context.canPop()
                  ? context.pop()
                  : context.go(AppRoutes.devicesGlucoseInsights),
            ),
            const SizedBox(height: AppSpacing.lg),
            Text(
              l10n.careLinkGuideIntro,
              style: textTheme.bodyMedium?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w600,
                height: 1.35,
              ),
            ),
            for (final step in careLinkGuideSteps(l10n)) ...[
              const SizedBox(height: AppSpacing.md),
              _StepCard(
                step: step,
                onOpenCareLink: step.number == 1 ? open : null,
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _StepCard extends StatelessWidget {
  const _StepCard({required this.step, this.onOpenCareLink});

  final CareLinkGuideStep step;
  final Future<void> Function()? onOpenCareLink;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final screenshot = step.screenshot;
    final open = onOpenCareLink;

    return Container(
      key: ValueKey('carelink-guide-step-${step.number}'),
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
            l10n.careLinkGuideStepLabel(step.number),
            style: textTheme.labelLarge?.copyWith(
              color: AppColors.blue,
              fontWeight: FontWeight.w900,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            step.text,
            style: textTheme.bodyMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w600,
              height: 1.35,
            ),
          ),
          // Verified screenshot slot: empty until a screenshot is verified.
          if (screenshot != null) ...[
            const SizedBox(height: AppSpacing.md),
            ClipRRect(
              borderRadius: BorderRadius.circular(AppRadius.md),
              child: Image.asset(screenshot),
            ),
          ],
          if (open != null) ...[
            const SizedBox(height: AppSpacing.sm),
            TextButton.icon(
              key: const ValueKey('carelink-guide-open-carelink'),
              onPressed: open,
              style: TextButton.styleFrom(
                padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
                alignment: AlignmentDirectional.centerStart,
              ),
              icon: const Icon(Icons.open_in_new_rounded, size: 18),
              label: Text(
                l10n.careLinkGuideOpenCareLink,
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
