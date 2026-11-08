import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../domain/device_source.dart';
import '../controllers/devices_controller.dart';
import '../providers/devices_providers.dart';
import '../widgets/device_source_card.dart';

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
      onVisibleAgain: () =>
          unawaited(ref.read(devicesControllerProvider.notifier).refresh()),
      onResumed: () =>
          unawaited(ref.read(devicesControllerProvider.notifier).refresh()),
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
              start: AppSpacing.lg,
              end: AppSpacing.lg,
              bottom: MediaQuery.paddingOf(context).bottom + AppSpacing.md,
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

    return RefreshIndicator(
      onRefresh: () => ref.read(devicesControllerProvider.notifier).refetch(),
      child: ListView(
        padding: _listPadding,
        children: [
          const _DevicesHeader(),
          const SizedBox(height: AppSpacing.lg),
          const _DevicesIntro(),
          const SizedBox(height: AppSpacing.md),
          if (retry != null) ...[
            _DevicesErrorCard(onRetry: retry),
            const SizedBox(height: AppSpacing.md),
          ],
          for (final source in DeviceSource.values) ...[
            DeviceSourceCard(
              source: source,
              status:
                  loadedState?.statusFor(source) ??
                  DeviceSourceStatus.unavailable,
              device: loadedState?.deviceFor(source),
              onTap: () => _comingSoon(context),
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

  // Source detail screens arrive in the next milestone.
  static void _comingSoon(BuildContext context) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
    );
  }
}

class _DevicesLoading extends StatelessWidget {
  const _DevicesLoading();

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: _listPadding,
      children: const [
        _DevicesHeader(),
        SizedBox(height: AppSpacing.lg),
        _DevicesIntro(),
        SizedBox(height: 112),
        Center(child: CircularProgressIndicator()),
      ],
    );
  }
}

const _listPadding = EdgeInsets.fromLTRB(
  AppSpacing.md,
  AppSpacing.md,
  AppSpacing.md,
  128,
);

class _DevicesHeader extends StatelessWidget {
  const _DevicesHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(28),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          Container(
            width: 48,
            height: 48,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.14),
              shape: BoxShape.circle,
            ),
            child: IconButton(
              tooltip: l10n.backTooltip,
              onPressed: () => context.go(AppRoutes.dashboard),
              icon: const BackButtonIcon(),
              color: Colors.white,
            ),
          ),
          const SizedBox(width: AppSpacing.xs),
          Expanded(
            child: Text(
              l10n.devices,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w900,
              ),
            ),
          ),
        ],
      ),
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
            fontWeight: FontWeight.w800,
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

class _DevicesErrorCard extends StatelessWidget {
  const _DevicesErrorCard({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      key: const ValueKey('devices-error-card'),
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      // Same layout as the dashboard readings message card, so long
      // localized retry labels wrap below the message instead of overflowing.
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(
              color: AppColors.blue.withValues(alpha: 0.1),
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: const Icon(Icons.cloud_off_rounded, color: AppColors.blue),
          ),
          const SizedBox(width: AppSpacing.md),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  l10n.unableToLoadDevices,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                TextButton.icon(
                  onPressed: onRetry,
                  icon: const Icon(Icons.refresh_rounded, size: 18),
                  label: Text(l10n.retry),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
