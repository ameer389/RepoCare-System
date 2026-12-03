import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../domain/device_source.dart';
import '../controllers/devices_controller.dart';
import '../providers/devices_providers.dart';
import '../widgets/device_source_card.dart';
import '../widgets/devices_error_card.dart';
import '../widgets/devices_header.dart';
import '../../data/google_health_exception.dart';
import '../../data/models/google_health_models.dart';
import '../providers/google_health_providers.dart';
import 'google_health_page.dart';
import '../../data/medtronic_exception.dart';
import '../../data/models/medtronic_models.dart';
import '../providers/medtronic_providers.dart';
import '../widgets/medtronic_formatting.dart';

class DevicesPage extends ConsumerWidget {
  const DevicesPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final devicesState = ref.watch(devicesControllerProvider);

    return RouteLifecycleListener(
      onInitialVisible: devicesState.hasValue
          ? () => unawaited(
              ref.read(devicesControllerProvider.notifier).refresh(),
            )
          : null,
      onVisibleAgain: () {
        ref.invalidate(googleHealthStatusProvider);
        ref.invalidate(medtronicStatusProvider);
        unawaited(ref.read(devicesControllerProvider.notifier).refresh());
      },
      onResumed: () {
        ref.invalidate(googleHealthStatusProvider);
        ref.invalidate(medtronicStatusProvider);
        unawaited(ref.read(devicesControllerProvider.notifier).refresh());
      },
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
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

    return RefreshIndicator(
      onRefresh: () {
        ref.invalidate(googleHealthStatusProvider);
        ref.invalidate(medtronicStatusProvider);
        return ref.read(devicesControllerProvider.notifier).refetch();
      },
      child: ListView(
        padding: devicesPagePadding,
        children: [
          const _DevicesPageHeader(),
          const SizedBox(height: AppSpacing.lg),
          const _DevicesIntro(),
          const SizedBox(height: AppSpacing.md),
          if (retry != null) ...[
            DevicesErrorCard(onRetry: retry),
            const SizedBox(height: AppSpacing.md),
          ],
          for (final source in DeviceSource.values) ...[
            DeviceSourceCard(
              source: source,
              // Google Health is a provider connection, not a device record:
              // its status comes from its own endpoint.
              status: switch (source) {
                DeviceSource.googleHealth => _googleHealthStatus(googleHealth),
                // Medtronic is a provider connection too.
                DeviceSource.medtronic => _medtronicStatus(medtronic),
                _ =>
                  loadedState?.statusFor(source) ??
                      DeviceSourceStatus.unavailable,
              },
              device: loadedState?.deviceFor(source),
              lastSyncedAt: switch (source) {
                DeviceSource.googleHealth =>
                  googleHealth.asData?.value.lastSyncAt,
                DeviceSource.medtronic => medtronic.asData?.value.lastSyncAt,
                _ => null,
              },
              onTap: () => context.push(_detailsRoute(source)),
            ),
            const SizedBox(height: AppSpacing.md),
          ],
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.devicesInformationalNotice,
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
              height: 1.3,
            ),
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

class _DevicesLoading extends StatelessWidget {
  const _DevicesLoading();

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: devicesPagePadding,
      children: const [
        _DevicesPageHeader(),
        SizedBox(height: AppSpacing.lg),
        _DevicesIntro(),
        SizedBox(height: 112),
        Center(child: CircularProgressIndicator()),
      ],
    );
  }
}

class _DevicesPageHeader extends StatelessWidget {
  const _DevicesPageHeader();

  @override
  Widget build(BuildContext context) {
    return DevicesHeader(
      title: AppLocalizations.of(context).devices,
      onBack: () => context.go(AppRoutes.dashboard),
    );
  }
}

class _DevicesIntro extends StatelessWidget {
  const _DevicesIntro();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          l10n.devicesHealthSources,
          style: textTheme.titleMedium?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        Text(
          l10n.devicesHealthSourcesSubtitle,
          style: textTheme.bodyMedium?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
      ],
    );
  }
}
