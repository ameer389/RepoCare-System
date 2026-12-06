import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/google_health_exception.dart';
import '../../data/models/google_health_models.dart';
import '../../domain/device_source.dart';
import '../providers/google_health_providers.dart';
import '../widgets/device_source_details_scaffold.dart';
import '../widgets/google_health_connected_view.dart';
import '../widgets/google_health_formatting.dart';

// Google Health / Fitbit. A linked account shows its sync status and latest
// health data; otherwise the source description and the Connect action.
//
// [authorizationResult] comes from the app return link
// (repocare://devices/google-health?result=...) after Google's consent page.
// It is only a hint: the status is always reloaded from the backend.
class GoogleHealthPage extends ConsumerStatefulWidget {
  const GoogleHealthPage({this.authorizationResult, super.key});

  final GoogleHealthAuthorizationResult? authorizationResult;

  @override
  ConsumerState<GoogleHealthPage> createState() => _GoogleHealthPageState();
}

class _GoogleHealthPageState extends ConsumerState<GoogleHealthPage> {
  @override
  void initState() {
    super.initState();
    _handleAuthorizationResult(widget.authorizationResult);
  }

  // go_router keys this page by path (without the query), so a return link
  // that arrives while the page is already open updates this widget instead of
  // creating a new one.
  @override
  void didUpdateWidget(GoogleHealthPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.authorizationResult != oldWidget.authorizationResult) {
      _handleAuthorizationResult(widget.authorizationResult);
    }
  }

  void _handleAuthorizationResult(GoogleHealthAuthorizationResult? result) {
    if (result == null) {
      return;
    }
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) {
        return;
      }
      ref
          .read(googleHealthControllerProvider.notifier)
          .handleAuthorizationResult(result);
      // Drop ?result= so the same code can be handled again on a later
      // attempt (e.g. cancelling twice in a row).
      GoRouter.maybeOf(context)?.go(AppRoutes.devicesGoogleHealth);
    });
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(googleHealthControllerProvider);
    final controller = ref.read(googleHealthControllerProvider.notifier);
    final loaded = state.asData?.value;

    if (loaded != null && loaded.status.status.isLinked) {
      return GoogleHealthConnectedView(state: loaded);
    }

    final error = state.asError?.error;
    // 404: the integration is not enabled on this backend, i.e. not connected.
    final featureOff =
        error is GoogleHealthException &&
        error.kind == GoogleHealthErrorKind.notAvailable;
    final status = loaded != null
        ? googleHealthSourceStatus(loaded.status)
        : featureOff
        ? DeviceSourceStatus.notConnected
        : state.hasError
        ? DeviceSourceStatus.unavailable
        : DeviceSourceStatus.checking;
    final l10n = AppLocalizations.of(context);
    // Connect only once the backend confirmed the account is not connected.
    final canConnect = loaded != null && !loaded.busy;
    final notice = loaded?.notice;

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.googleHealth,
      status: status,
      onRefresh: controller.refresh,
      onRetry: state.hasError && !featureOff ? controller.retry : null,
      dataNote: l10n.googleHealthAvailabilityNote,
      steps: [
        l10n.googleHealthStep1,
        l10n.googleHealthStep2,
        l10n.googleHealthStep3,
      ],
      actionLabel: l10n.googleHealthConnect,
      actionIcon: Icons.link_rounded,
      onAction: canConnect ? controller.connect : null,
      actionLoading: loaded?.connecting ?? false,
      // Connecting is implemented: never show "available in an upcoming update".
      actionHint: loaded?.connecting == true
          ? l10n.googleHealthConnectingHint
          : '',
      message:
          error is GoogleHealthException &&
              error.kind == GoogleHealthErrorKind.providerUnavailable
          ? l10n.googleHealthSyncProviderUnavailable
          : notice == null
          ? null
          : googleHealthNoticeMessage(notice, l10n),
      messageIsWarning: notice == null || !googleHealthNoticeIsPositive(notice),
    );
  }
}

// Devices-screen status for the Google Health connection.
DeviceSourceStatus googleHealthSourceStatus(GoogleHealthStatus status) {
  return switch (status.status) {
    GoogleHealthConnectionStatus.connected => DeviceSourceStatus.connected,
    GoogleHealthConnectionStatus.needsReauth =>
      DeviceSourceStatus.reconnectRequired,
    GoogleHealthConnectionStatus.disconnected =>
      DeviceSourceStatus.disconnected,
    GoogleHealthConnectionStatus.notConnected =>
      DeviceSourceStatus.notConnected,
    GoogleHealthConnectionStatus.unknown => DeviceSourceStatus.unknown,
  };
}
