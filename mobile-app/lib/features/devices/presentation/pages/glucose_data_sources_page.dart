import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/nightscout_exception.dart';
import '../../domain/device_source.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/carelink_import_entry.dart';
import '../widgets/device_source_details_scaffold.dart';
import '../widgets/nightscout_connect_form.dart';
import '../widgets/nightscout_connected_view.dart';
import '../widgets/nightscout_formatting.dart';

// Data Sources of Glucose Insights (a secondary screen). A stored Nightscout
// connection shows its status, sync and disconnect. Without one, the two ways
// to add data: import a CareLink CSV file or connect Nightscout. The access
// key is entered once, masked, and kept by the backend only.
class GlucoseDataSourcesPage extends ConsumerWidget {
  const GlucoseDataSourcesPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(nightscoutControllerProvider);
    final controller = ref.read(nightscoutControllerProvider.notifier);
    final loaded = state.asData?.value;

    if (loaded != null && loaded.status.state.isLinked) {
      return NightscoutConnectedView(state: loaded);
    }

    final l10n = AppLocalizations.of(context);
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
    // Outcome of the last load or disconnect. Shown in the page itself: with
    // an in-page action area the scaffold has no sticky action bar.
    final message = error is NightscoutException && !featureOff
        ? nightscoutErrorMessage(error.kind, l10n)
        : notice == null
        ? null
        : nightscoutNoticeMessage(notice, l10n);

    Future<void> refreshAll() async {
      ref.invalidate(glucoseSourcesProvider);
      ref.invalidate(mealPromptsProvider);
      await controller.refresh();
    }

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.glucoseInsights,
      title: l10n.glucoseDataSourcesTitle,
      status: status,
      onRefresh: refreshAll,
      onRetry: state.hasError && !featureOff ? controller.retry : null,
      dataNote: l10n.glucoseInsightsDataNote,
      safetyNotice: l10n.glucoseInsightsSafetyNotice,
      // Setup instructions live in the separate guides, not on this screen.
      steps: const [],
      actionLabel: l10n.nightscoutConnect,
      actionIcon: Icons.link_rounded,
      actionArea: Column(
        key: const ValueKey('glucose-insights-options'),
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (message != null) ...[
            AppInfoNote(
              key: const ValueKey('device-action-message'),
              text: message,
              tone: AppInfoNoteTone.warning,
              liveRegion: true,
            ),
            const SizedBox(height: AppSpacing.md),
          ],
          Text(
            l10n.glucoseInsightsChooseSource,
            style: AppTextStyles.bodySecondary,
          ),
          const SizedBox(height: 10),
          const CareLinkImportEntry(),
          const SizedBox(height: AppSpacing.lg),
          AppSectionHeader(title: l10n.nightscoutOptionTitle),
          const SizedBox(height: 10),
          if (featureOff)
            AppInfoNote(
              key: const ValueKey('nightscout-not-available'),
              text: l10n.glucoseDataSourcesNightscoutOff,
            )
          else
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
      ),
    );
  }
}
