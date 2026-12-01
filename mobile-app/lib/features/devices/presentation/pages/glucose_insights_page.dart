import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/nightscout_exception.dart';
import '../../domain/device_source.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/device_source_details_scaffold.dart';
import '../widgets/nightscout_connect_form.dart';
import '../widgets/nightscout_connected_view.dart';
import '../widgets/nightscout_formatting.dart';

// Glucose Insights (Nightscout). A stored connection shows its status,
// latest reading and history; otherwise the connection form.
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
    final error = state.asError?.error;
    // 404: the integration is not enabled on this backend.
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

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.glucoseInsights,
      status: status,
      onRefresh: controller.refresh,
      onRetry: state.hasError && !featureOff ? controller.retry : null,
      dataNote: l10n.glucoseInsightsDataNote,
      safetyNotice: l10n.glucoseInsightsSafetyNotice,
      // Setup instructions live in the separate guide, not on this screen.
      steps: const [],
      actionLabel: l10n.nightscoutConnect,
      actionIcon: Icons.link_rounded,
      message: featureOff
          ? l10n.glucoseInsightsNotAvailable
          : error is NightscoutException
          ? nightscoutErrorMessage(error.kind, l10n)
          : notice == null
          ? null
          : nightscoutNoticeMessage(notice, l10n),
      actionArea: featureOff
          ? const SizedBox.shrink()
          : NightscoutConnectForm(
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
    );
  }
}
