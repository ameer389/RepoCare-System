import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/nightscout_exception.dart';
import '../../domain/device_source.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/carelink_import_entry.dart';
import '../widgets/device_source_details_scaffold.dart';
import '../widgets/glucose_analytics_section.dart';
import '../widgets/glucose_history_section.dart';
import '../widgets/glucose_meals_section.dart';
import '../widgets/nightscout_connect_form.dart';
import '../widgets/nightscout_connected_view.dart';
import '../widgets/nightscout_formatting.dart';

// Glucose Insights. A stored Nightscout connection shows its status, latest
// reading and the shared history. Without one, the two ways to add data:
// import a CareLink CSV file or connect Nightscout. Data already stored (an
// import, or Nightscout data kept after a disconnect) is shown in the same
// shared history.
class GlucoseInsightsPage extends ConsumerWidget {
  const GlucoseInsightsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(nightscoutControllerProvider);
    final controller = ref.read(nightscoutControllerProvider.notifier);
    final loaded = state.asData?.value;

    if (loaded != null && loaded.status.state.isLinked) {
      return NightscoutConnectedView(state: loaded);
    }

    final l10n = AppLocalizations.of(context);
    final hasStoredData =
        ref.watch(glucoseSourcesProvider).asData?.value.hasData ?? false;
    final error = state.asError?.error;
    // 404: Nightscout is not enabled on this backend. CSV import may still be.
    final featureOff =
        error is NightscoutException &&
        error.kind == NightscoutErrorKind.notAvailable;
    final status = loaded != null
        ? nightscoutSourceStatus(loaded.status)
        : featureOff
        ? DeviceSourceStatus.notConnected
        : state.hasError
        ? DeviceSourceStatus.unavailable
        : DeviceSourceStatus.checking;
    final notice = loaded?.notice;
    final connectError = loaded?.connectError;

    Future<void> refreshAll() async {
      ref.invalidate(glucoseSourcesProvider);
      ref.invalidate(mealPromptsProvider);
      await Future.wait([
        controller.refresh(),
        ref.read(glucoseHistoryControllerProvider.notifier).reload(),
      ]);
    }

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.glucoseInsights,
      status: status,
      onRefresh: refreshAll,
      onRetry: state.hasError && !featureOff ? controller.retry : null,
      dataNote: l10n.glucoseInsightsDataNote,
      safetyNotice: l10n.glucoseInsightsSafetyNotice,
      // Setup instructions live in the separate guides, not on this screen.
      steps: const [],
      actionLabel: l10n.nightscoutConnect,
      actionIcon: Icons.link_rounded,
      message: error is NightscoutException && !featureOff
          ? nightscoutErrorMessage(error.kind, l10n)
          : notice == null
          ? null
          : nightscoutNoticeMessage(notice, l10n),
      actionArea: Column(
        key: const ValueKey('glucose-insights-options'),
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (hasStoredData) ...[
            const GlucoseHistorySection(),
            const SizedBox(height: AppSpacing.lg),
            const GlucoseAnalyticsSection(),
            const SizedBox(height: AppSpacing.lg),
          ],
          // Meals can be logged without Nightscout and before any data exists.
          const GlucoseMealsSection(),
          const SizedBox(height: AppSpacing.lg),
          Text(
            l10n.glucoseInsightsChooseSource,
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          const CareLinkImportEntry(),
          if (!featureOff) ...[
            const SizedBox(height: AppSpacing.lg),
            Text(
              l10n.nightscoutOptionTitle,
              style: Theme.of(context).textTheme.titleSmall?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: AppSpacing.sm),
            NightscoutConnectForm(
              // Connect only once the backend confirmed there is no connection.
              enabled: loaded != null,
              loading: loaded?.connecting ?? false,
              errorMessage: connectError == null
                  ? null
                  : nightscoutErrorMessage(connectError, l10n),
              onSubmit: (siteUrl, accessKey) =>
                  controller.connect(siteUrl: siteUrl, accessKey: accessKey),
              onOpenGuide: () =>
                  context.push(AppRoutes.devicesGlucoseInsightsGuide),
            ),
          ],
        ],
      ),
    );
  }
}
