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
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../domain/device_source.dart';
import '../providers/devices_providers.dart';
import 'device_source_card.dart';
import 'devices_error_card.dart';
import 'devices_header.dart';

// Shared layout for a health data source detail screen. Connection status
// always comes from the backend; the primary action stays disabled until the
// source's integration is implemented, so no connection is ever simulated.
class DeviceSourceDetailsScaffold extends ConsumerWidget {
  const DeviceSourceDetailsScaffold({
    required this.source,
    required this.steps,
    required this.actionLabel,
    required this.actionIcon,
    this.dataNote,
    this.safetyNotice,
    this.status,
    this.onRefresh,
    this.onRetry,
    this.onAction,
    this.actionLoading = false,
    this.actionHint,
    this.message,
    this.actionArea,
    this.title,
    super.key,
  });

  // Replaces the source name in the header.
  final String? title;

  // Replaces the message, primary action and hint (e.g. a connection form).
  final Widget? actionArea;

  // Enables the primary action (only for sources whose connection is
  // implemented). Without it the action stays disabled.
  final VoidCallback? onAction;
  final bool actionLoading;
  // Replaces the "not available yet" note under the action.
  final String? actionHint;
  // Outcome of the last action (e.g. a cancelled authorization).
  final String? message;

  final DeviceSource source;
  final List<String> steps;
  final String actionLabel;
  final IconData actionIcon;
  final String? dataNote;
  final String? safetyNotice;
  // Status from a provider-specific endpoint (Google Health). When set, the
  // Devices list status is not used and [onRefresh]/[onRetry] reload it.
  final DeviceSourceStatus? status;
  final Future<void> Function()? onRefresh;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final devicesState = ref.watch(devicesControllerProvider);
    final controller = ref.read(devicesControllerProvider.notifier);
    final loadedState = devicesState.asData?.value;
    final providedStatus = status;
    final effectiveStatus =
        providedStatus ??
        (loadedState != null
            ? loadedState.statusFor(source)
            : devicesState.hasError
            ? DeviceSourceStatus.unavailable
            : DeviceSourceStatus.checking);
    final retry = providedStatus != null
        ? onRetry
        : devicesState.hasError && loadedState == null
        ? controller.retry
        : null;
    final textTheme = Theme.of(context).textTheme;

    return RouteLifecycleListener(
      onVisibleAgain: () => unawaited(onRefresh?.call() ?? controller.refresh()),
      onResumed: () => unawaited(onRefresh?.call() ?? controller.refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: RefreshIndicator(
                  onRefresh: onRefresh ?? controller.refetch,
                  child: ListView(
                    padding: devicesPagePadding,
                    children: [
                      DevicesHeader(
                        title: title ?? deviceSourceTitle(source, l10n),
                        onBack: () => context.canPop()
                            ? context.pop()
                            : context.go(AppRoutes.devices),
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      if (retry != null) ...[
                        DevicesErrorCard(onRetry: retry),
                        const SizedBox(height: AppSpacing.md),
                      ],
                      DeviceSourceCard(
                        source: source,
                        status: effectiveStatus,
                        device: loadedState?.deviceFor(source),
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      _SectionTitle(l10n.deviceDetailsProvides),
                      const SizedBox(height: AppSpacing.sm),
                      _DataTypesCard(source: source, note: dataNote),
                      const SizedBox(height: AppSpacing.lg),
                      if (steps.isNotEmpty) ...[
                        _SectionTitle(l10n.deviceDetailsHowItWorks),
                        const SizedBox(height: AppSpacing.sm),
                        _StepsCard(steps: steps),
                        const SizedBox(height: AppSpacing.lg),
                      ],
                      if (safetyNotice != null) ...[
                        _NoticeCard(message: safetyNotice!),
                        const SizedBox(height: AppSpacing.md),
                      ],
                      if (message != null) ...[
                        _NoticeCard(
                          cardKey: const ValueKey('device-action-message'),
                          message: message!,
                        ),
                        const SizedBox(height: AppSpacing.md),
                      ],
                      if (actionArea case final area?)
                        area
                      else ...[
                        AppButton(
                          key: const ValueKey('device-primary-action'),
                          label: actionLabel,
                          icon: actionIcon,
                          isLoading: actionLoading,
                          onPressed: onAction,
                        ),
                        const SizedBox(height: AppSpacing.sm),
                        Text(
                          actionHint ??
                              (onAction == null && !actionLoading
                                  ? l10n.deviceConnectionNotAvailableYet
                                  : ''),
                          textAlign: TextAlign.center,
                          style: textTheme.bodySmall?.copyWith(
                            color: AppColors.textSecondary,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ],
                      const SizedBox(height: AppSpacing.lg),
                      Text(
                        l10n.devicesInformationalNotice,
                        textAlign: TextAlign.center,
                        style: textTheme.bodySmall?.copyWith(
                          color: AppColors.textSecondary,
                          fontWeight: FontWeight.w600,
                          height: 1.3,
                        ),
                      ),
                    ],
                  ),
                ),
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

class _SectionTitle extends StatelessWidget {
  const _SectionTitle(this.title);

  final String title;

  @override
  Widget build(BuildContext context) {
    return Text(
      title,
      style: Theme.of(context).textTheme.titleMedium?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w800,
      ),
    );
  }
}

class _DetailsCard extends StatelessWidget {
  const _DetailsCard({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}

class _DataTypesCard extends StatelessWidget {
  const _DataTypesCard({required this.source, this.note});

  final DeviceSource source;
  final String? note;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;

    return _DetailsCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final type in source.dataTypes)
                _DataTypeChip(
                  key: ValueKey('device-data-${type.name}'),
                  icon: _dataTypeIcon(type),
                  label: _dataTypeLabel(type, l10n),
                  colors: _dataTypeColors(type),
                ),
            ],
          ),
          if (note != null) ...[
            const SizedBox(height: AppSpacing.md),
            Text(
              note!,
              style: textTheme.bodySmall?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w600,
                height: 1.3,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _DataTypeChip extends StatelessWidget {
  const _DataTypeChip({
    required this.icon,
    required this.label,
    required this.colors,
    super.key,
  });

  final IconData icon;
  final String label;
  final ({Color background, Color accent}) colors;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: 12,
        vertical: AppSpacing.sm,
      ),
      decoration: BoxDecoration(
        color: colors.background,
        borderRadius: BorderRadius.circular(AppRadius.lg),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, color: colors.accent, size: 18),
          const SizedBox(width: AppSpacing.xs),
          Flexible(
            child: Text(
              label,
              style: Theme.of(context).textTheme.labelLarge?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w800,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _StepsCard extends StatelessWidget {
  const _StepsCard({required this.steps});

  final List<String> steps;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;

    return _DetailsCard(
      child: Column(
        children: [
          for (var index = 0; index < steps.length; index++) ...[
            if (index > 0) const SizedBox(height: AppSpacing.md),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(
                  width: 28,
                  height: 28,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: AppColors.blue.withValues(alpha: 0.1),
                    shape: BoxShape.circle,
                  ),
                  child: Text(
                    '${index + 1}',
                    style: textTheme.labelLarge?.copyWith(
                      color: AppColors.blue,
                      fontWeight: FontWeight.w900,
                    ),
                  ),
                ),
                const SizedBox(width: AppSpacing.md),
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.only(top: 3),
                    child: Text(
                      steps[index],
                      style: textTheme.bodyMedium?.copyWith(
                        color: AppColors.textPrimary,
                        fontWeight: FontWeight.w600,
                        height: 1.3,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

// Tinted notice styled like the existing report "Why this matters" card.
class _NoticeCard extends StatelessWidget {
  const _NoticeCard({
    required this.message,
    this.cardKey = const ValueKey('device-safety-notice'),
  });

  final String message;
  final Key cardKey;

  @override
  Widget build(BuildContext context) {
    return Container(
      key: cardKey,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.blue.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(AppRadius.md),
        border: Border.all(color: AppColors.blue.withValues(alpha: 0.10)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            Icons.info_outline_rounded,
            color: AppColors.blue,
            size: 20,
          ),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Text(
              message,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w600,
                height: 1.35,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

String _dataTypeLabel(DeviceDataType type, AppLocalizations l10n) {
  return switch (type) {
    DeviceDataType.steps => l10n.deviceDataSteps,
    DeviceDataType.sleep => l10n.deviceDataSleep,
    DeviceDataType.heartRate => l10n.heartRateDashboard,
    DeviceDataType.heartRateVariability => l10n.deviceDataHeartRateVariability,
    DeviceDataType.spo2 => l10n.spo2,
    DeviceDataType.wristTemperature => l10n.deviceDataWristTemperature,
    DeviceDataType.glucose => l10n.glucose,
  };
}

// Icons and accents reuse the existing reading-card palette.
IconData _dataTypeIcon(DeviceDataType type) {
  return switch (type) {
    DeviceDataType.steps => Icons.directions_walk_rounded,
    DeviceDataType.sleep => Icons.bedtime_outlined,
    DeviceDataType.heartRate => Icons.favorite_border_rounded,
    DeviceDataType.heartRateVariability => Icons.monitor_heart_outlined,
    DeviceDataType.spo2 => Icons.air_rounded,
    DeviceDataType.wristTemperature => Icons.thermostat_rounded,
    DeviceDataType.glucose => Icons.water_drop_outlined,
  };
}

({Color background, Color accent}) _dataTypeColors(DeviceDataType type) {
  return switch (type) {
    DeviceDataType.heartRate || DeviceDataType.heartRateVariability => (
      background: const Color(0xFFFFF4F7),
      accent: const Color(0xFFFF3366),
    ),
    DeviceDataType.spo2 => (
      background: const Color(0xFFFAF7FF),
      accent: const Color(0xFF7C4DFF),
    ),
    DeviceDataType.glucose || DeviceDataType.sleep => (
      background: const Color(0xFFF4F9FF),
      accent: AppColors.blue,
    ),
    DeviceDataType.steps => (
      background: const Color(0xFFF0FFFC),
      accent: AppColors.teal,
    ),
    DeviceDataType.wristTemperature => (
      background: const Color(0xFFFFF0C2),
      accent: const Color(0xFFB46A00),
    ),
  };
}
