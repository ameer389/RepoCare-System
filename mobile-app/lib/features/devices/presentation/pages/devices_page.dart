import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/google_health_exception.dart';
import '../../data/medtronic_exception.dart';
import '../../data/models/get_devices_response.dart';
import '../../data/models/google_health_models.dart';
import '../../data/models/medtronic_models.dart';
import '../../domain/device_source.dart';
import '../controllers/devices_controller.dart';
import '../providers/devices_providers.dart';
import '../providers/google_health_providers.dart';
import '../providers/medtronic_providers.dart';
import '../widgets/device_source_card.dart';
import '../widgets/device_status_chip.dart';
import '../widgets/devices_error_card.dart';
import '../widgets/devices_header.dart';
import '../widgets/medtronic_formatting.dart';
import 'google_health_page.dart';

class DevicesPage extends ConsumerWidget {
  const DevicesPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final devicesState = ref.watch(devicesControllerProvider);

    void refreshAll() {
      ref.invalidate(googleHealthStatusProvider);
      ref.invalidate(medtronicStatusProvider);
      unawaited(ref.read(devicesControllerProvider.notifier).refresh());
    }

    return RouteLifecycleListener(
      onInitialVisible: devicesState.hasValue
          ? () => unawaited(
              ref.read(devicesControllerProvider.notifier).refresh(),
            )
          : null,
      onVisibleAgain: refreshAll,
      onResumed: refreshAll,
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                bottom: false,
                child: devicesState.hasValue
                    ? _DevicesContent(state: devicesState.requireValue)
                    : devicesState.hasError
                    ? _DevicesContent(
                        state: null,
                        onRetry: () => ref
                            .read(devicesControllerProvider.notifier)
                            .retry(),
                      )
                    : const _DevicesLoading(),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.devices,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

EdgeInsets _listPadding(BuildContext context) => EdgeInsets.fromLTRB(
  AppSpacing.screenPadding,
  AppSpacing.md,
  AppSpacing.screenPadding,
  DashboardBottomNavigation.scrollClearance(context),
);

/// One row of the list, before sorting.
typedef _SourceEntry = ({
  DeviceSource source,
  DeviceSourceStatus status,
  DeviceModel? device,
  DateTime? lastSyncedAt,
});

/// Presentation order: connected sources first, then those that need a
/// reconnect, then the rest; the default order is kept inside each group.
List<_SourceEntry> _sorted(List<_SourceEntry> entries) {
  int rank(DeviceSourceStatus status) {
    if (deviceStatusIsConnected(status)) return 0;
    if (status == DeviceSourceStatus.reconnectRequired) return 1;
    return 2;
  }

  final indexed = entries.indexed.toList()
    ..sort((a, b) {
      final byRank = rank(a.$2.status).compareTo(rank(b.$2.status));
      return byRank != 0 ? byRank : a.$1.compareTo(b.$1);
    });
  return [for (final (_, entry) in indexed) entry];
}

// A null state means device status could not be loaded; sources stay visible
// with an explicit "status unavailable" label instead of a guessed state.
class _DevicesContent extends ConsumerWidget {
  const _DevicesContent({required this.state, this.onRetry});

  final DevicesState? state;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final loadedState = state;
    final retry = onRetry;
    final googleHealth = ref.watch(googleHealthStatusProvider);
    final medtronic = ref.watch(
      medtronicStatusProvider(ref.watch(medtronicAccountProvider)),
    );
    final now = DateTime.now();

    final entries = _sorted([
      for (final source in DeviceSource.values)
        (
          source: source,
          // Google Health and Medtronic are provider connections, not device
          // records: their status comes from their own endpoints.
          status: switch (source) {
            DeviceSource.googleHealth => _googleHealthStatus(googleHealth),
            DeviceSource.medtronic => _medtronicStatus(medtronic),
            _ =>
              loadedState?.statusFor(source) ?? DeviceSourceStatus.unavailable,
          },
          device: loadedState?.deviceFor(source),
          lastSyncedAt: switch (source) {
            DeviceSource.googleHealth => googleHealth.asData?.value.lastSyncAt,
            DeviceSource.medtronic => medtronic.asData?.value.lastSyncAt,
            _ => null,
          },
        ),
    ]);
    final connectedCount = entries
        .where((e) => deviceStatusIsConnected(e.status))
        .length;

    return RefreshIndicator(
      onRefresh: () {
        ref.invalidate(googleHealthStatusProvider);
        ref.invalidate(medtronicStatusProvider);
        return ref.read(devicesControllerProvider.notifier).refetch();
      },
      child: ListView(
        key: const ValueKey('devices-list'),
        physics: const AlwaysScrollableScrollPhysics(),
        padding: _listPadding(context),
        children: [
          DevicesHeader(connectedCount: connectedCount),
          const SizedBox(height: AppSpacing.lg),
          if (retry != null) ...[
            DevicesErrorCard(onRetry: retry),
            const SizedBox(height: AppSpacing.md),
          ],
          for (final entry in entries) ...[
            DeviceSourceCard(
              source: entry.source,
              status: entry.status,
              device: entry.device,
              lastSyncedAt: entry.lastSyncedAt,
              now: now,
              onTap: () => context.push(_detailsRoute(entry.source)),
            ),
            const SizedBox(height: 12),
          ],
          const SizedBox(height: AppSpacing.xs),
          AppInfoNote(
            key: const ValueKey('devices-informational-note'),
            icon: Icons.health_and_safety_outlined,
            text: l10n.devicesInformationalNotice,
          ),
        ],
      ),
    );
  }

  static DeviceSourceStatus _googleHealthStatus(
    AsyncValue<GoogleHealthStatus> value,
  ) {
    final status = value.asData?.value;
    if (status != null) {
      return googleHealthSourceStatus(status);
    }
    final error = value.asError?.error;
    if (error is GoogleHealthException &&
        error.kind == GoogleHealthErrorKind.notAvailable) {
      return DeviceSourceStatus.notConnected;
    }
    return value.hasError
        ? DeviceSourceStatus.unavailable
        : DeviceSourceStatus.checking;
  }

  static DeviceSourceStatus _medtronicStatus(
    AsyncValue<MedtronicStatus> value,
  ) {
    final status = value.asData?.value;
    if (status != null) {
      return medtronicSourceStatus(status);
    }
    final error = value.asError?.error;
    if (error is MedtronicException &&
        error.kind == MedtronicErrorKind.notAvailable) {
      return DeviceSourceStatus.notConnected;
    }
    return value.hasError
        ? DeviceSourceStatus.unavailable
        : DeviceSourceStatus.checking;
  }

  static String _detailsRoute(DeviceSource source) {
    return switch (source) {
      DeviceSource.googleHealth => AppRoutes.devicesGoogleHealth,
      DeviceSource.repoCareBand => AppRoutes.devicesRepoCareBand,
      DeviceSource.medtronic => AppRoutes.devicesMedtronic,
    };
  }
}

/// Header plus three placeholder source cards.
class _DevicesLoading extends StatelessWidget {
  const _DevicesLoading();

  static const loadingKey = ValueKey('devices-loading');

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: loadingKey,
      padding: _listPadding(context),
      children: [
        const DevicesHeader(),
        const SizedBox(height: AppSpacing.lg),
        for (var i = 0; i < DeviceSource.values.length; i++) ...[
          const AppSkeleton.box(
            width: double.infinity,
            height: 86,
            radius: AppRadius.lg,
          ),
          const SizedBox(height: 12),
        ],
      ],
    );
  }
}
