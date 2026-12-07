import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/carelink_export_guide.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/device_detail_frame.dart';

// "How to export your glucose data?": four steps to get a CSV from CareLink
// Personal. The CareLink link opens in the system browser.
class CareLinkExportGuidePage extends ConsumerWidget {
  const CareLinkExportGuidePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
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

    return DeviceDetailFrame(
      title: l10n.careLinkGuideTitle,
      listKey: const ValueKey('carelink-guide'),
      fallbackRoute: AppRoutes.devicesGlucoseInsights,
      children: [
        Text(l10n.careLinkGuideIntro, style: AppTextStyles.bodySecondary),
        for (final step in careLinkGuideSteps(l10n)) ...[
          const SizedBox(height: AppSpacing.md),
          _StepCard(step: step, onOpenCareLink: step.number == 1 ? open : null),
        ],
      ],
    );
  }
}

class _StepCard extends StatelessWidget {
  const _StepCard({required this.step, this.onOpenCareLink});

  final CareLinkGuideStep step;
  final Future<void> Function()? onOpenCareLink;

  static const double _circle = 28;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final screenshot = step.screenshot;
    final open = onOpenCareLink;

    // One card per step; the CareLink link is a row of the same card.
    return AppListGroup(
      key: ValueKey('carelink-guide-step-${step.number}'),
      children: [
        Padding(
          padding: const EdgeInsets.all(AppSpacing.cardPadding),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  // The step number in a brand circle, as in the device
                  // steps timeline; the "Step n" label stays for readers.
                  Semantics(
                    excludeSemantics: true,
                    child: Container(
                      width: _circle,
                      height: _circle,
                      alignment: Alignment.center,
                      decoration: const BoxDecoration(
                        color: AppColors.brand,
                        shape: BoxShape.circle,
                      ),
                      child: Text(
                        '${step.number}',
                        style: AppTextStyles.label.copyWith(
                          color: AppColors.onDark,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          l10n.careLinkGuideStepLabel(step.number),
                          style: AppTextStyles.label.copyWith(
                            color: AppColors.brand,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        const SizedBox(height: AppSpacing.xs),
                        Text(step.text, style: AppTextStyles.body),
                      ],
                    ),
                  ),
                ],
              ),
              // Verified screenshot slot: empty until a screenshot is verified.
              if (screenshot != null) ...[
                const SizedBox(height: AppSpacing.md),
                ClipRRect(
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  child: Image.asset(screenshot),
                ),
              ],
            ],
          ),
        ),
        if (open != null)
          Semantics(
            key: const ValueKey('carelink-guide-open-carelink'),
            link: true,
            child: AppListRow(
              onTap: open,
              title: Text(
                l10n.careLinkGuideOpenCareLink,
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
          ),
      ],
    );
  }
}
