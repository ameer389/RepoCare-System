import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../l10n/app_localizations.dart';

// The "Import CareLink CSV" option of Glucose Insights, with the link to the
// export guide. Opens the import screen.
class CareLinkImportEntry extends StatelessWidget {
  const CareLinkImportEntry({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return SizedBox(
      key: const ValueKey('carelink-import-entry'),
      width: double.infinity,
      child: AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const AppIconTile(
                  icon: Icons.upload_file_rounded,
                  size: 36,
                  iconSize: 18,
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  child: Text(
                    l10n.careLinkImportOptionTitle,
                    style: AppTextStyles.itemTitle,
                  ),
                ),
              ],
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.careLinkImportOptionBody,
              style: AppTextStyles.bodySecondary,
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
                style: AppTextStyles.label.copyWith(
                  color: AppColors.brand,
                  decoration: TextDecoration.underline,
                  decorationColor: AppColors.brand,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
