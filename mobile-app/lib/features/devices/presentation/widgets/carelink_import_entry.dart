import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';

// The "Import CareLink CSV" option of Glucose Insights, with the link to the
// export guide. Opens the import screen.
class CareLinkImportEntry extends StatelessWidget {
  const CareLinkImportEntry({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    return Container(
      key: const ValueKey('carelink-import-entry'),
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
            l10n.careLinkImportOptionTitle,
            style: textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.careLinkImportOptionBody,
            style: textTheme.bodyMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w600,
              height: 1.3,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('carelink-import-open'),
            label: l10n.careLinkImportAction,
            icon: Icons.upload_file_rounded,
            variant: AppButtonVariant.secondary,
            onPressed: () =>
                context.push(AppRoutes.devicesGlucoseInsightsImport),
          ),
          const SizedBox(height: AppSpacing.xs),
          TextButton(
            key: const ValueKey('carelink-guide-open'),
            onPressed: () =>
                context.push(AppRoutes.devicesGlucoseInsightsCareLinkGuide),
            style: TextButton.styleFrom(
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
              alignment: AlignmentDirectional.centerStart,
            ),
            child: Text(
              l10n.careLinkExportGuideLink,
              style: textTheme.bodyMedium?.copyWith(
                color: AppColors.primary,
                fontWeight: FontWeight.w700,
                decoration: TextDecoration.underline,
                decorationColor: AppColors.primary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
