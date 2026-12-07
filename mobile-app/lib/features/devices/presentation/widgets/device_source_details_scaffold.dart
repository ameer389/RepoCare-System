import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';
import '../providers/devices_providers.dart';
import 'device_detail_frame.dart';
import 'device_provides_section.dart';
import 'device_source_card.dart';
import 'device_source_hero.dart';
import 'device_status_chip.dart';
import 'devices_error_card.dart';

// Shared layout of a source that is not connected (Google Health, RepoCare
// Band) and of the Glucose Insights data sources: hero, what it provides, how it works, an optional safety
// notice and one sticky primary action. Connection status always comes from
// the backend; without [onAction] the action stays disabled, so no
// connection is ever simulated.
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
    this.messageIsWarning = true,
    this.title,
    this.actionArea,
    super.key,
  });

  // Replaces the source name in the header.
  final String? title;

  // Replaces the sticky primary action with in-page content (e.g. a
  // connection form, which must scroll with the keyboard).
  final Widget? actionArea;

  // Enables the primary action (only for sources whose connection is
  // implemented). Without it the action stays disabled.
  final VoidCallback? onAction;
  final bool actionLoading;
  // Replaces the "not available yet" note under the action.
  final String? actionHint;
  // Outcome of the last action (e.g. a cancelled authorization).
  final String? message;
  // Amber for a problem; brand blue for a neutral update (sign-in started).
  final bool messageIsWarning;

  final DeviceSource source;
  final List<String> steps;
  final String actionLabel;
  final IconData actionIcon;
  final String? dataNote;
  final String? safetyNotice;
  // Status from a provider-specific endpoint (Google Health, Nightscout). When
  // set, the Devices list status is not used and [onRefresh]/[onRetry]
  // reload it.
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
    final notice = safetyNotice;
    final area = actionArea;

    return DeviceDetailFrame(
      title: title ?? deviceSourceTitle(source, l10n),
      onRefresh: onRefresh ?? controller.refetch,
      listKey: ValueKey('device-details-${source.name}'),
      hideNavigationWhileTyping: area != null,
      actionBar: area != null
          ? null
          : _ActionBar(
              source: source,
              label: actionLabel,
              icon: actionIcon,
              loading: actionLoading,
              onAction: onAction,
              hint:
                  actionHint ??
                  (onAction == null && !actionLoading
                      ? l10n.deviceConnectionNotAvailableYet
                      : ''),
              message: message,
              messageIsWarning: messageIsWarning,
            ),
      children: [
        if (retry != null) ...[
          DevicesErrorCard(onRetry: retry),
          const SizedBox(height: AppSpacing.md),
        ],
        DeviceSourceHero(
          source: source,
          status: effectiveStatus,
          device: loadedState?.deviceFor(source),
          now: DateTime.now(),
        ),
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.deviceDetailsProvides),
        const SizedBox(height: 10),
        DeviceDataPills(source: source, note: dataNote),
        const SizedBox(height: AppSpacing.lg),
        if (steps.isNotEmpty) ...[
          AppSectionHeader(title: l10n.deviceDetailsHowItWorks),
          const SizedBox(height: 10),
          DeviceStepsTimeline(steps: steps),
        ],
        if (notice != null) ...[
          const SizedBox(height: AppSpacing.md),
          AppInfoNote(
            key: const ValueKey('device-safety-notice'),
            text: notice,
            icon: Icons.warning_amber_rounded,
            tone: AppInfoNoteTone.warning,
          ),
        ],
        if (area != null) ...[const SizedBox(height: AppSpacing.lg), area],
        const SizedBox(height: AppSpacing.md),
        AppInfoNote(
          icon: Icons.health_and_safety_outlined,
          text: l10n.devicesInformationalNotice,
        ),
      ],
    );
  }
}

/// The screen's one primary action, pinned above the navigation, with the
/// hint and the outcome of the last attempt under it. If the RepoCare Band's
/// action is ever disabled while nothing is loading, a "Coming soon" pill
/// sits next to the explanation, so the disabled action reads as deliberate.
class _ActionBar extends StatelessWidget {
  const _ActionBar({
    required this.source,
    required this.label,
    required this.icon,
    required this.loading,
    required this.onAction,
    required this.hint,
    required this.message,
    required this.messageIsWarning,
  });

  final DeviceSource source;
  final String label;
  final IconData icon;
  final bool loading;
  final VoidCallback? onAction;
  final String hint;
  final String? message;
  final bool messageIsWarning;

  @override
  Widget build(BuildContext context) {
    final comingSoon =
        source == DeviceSource.repoCareBand && onAction == null && !loading;
    final text = message;
    return DeviceActionBar(
      children: [
        AppButton(
          key: const ValueKey('device-primary-action'),
          label: label,
          icon: icon,
          isLoading: loading,
          useGradient: true,
          onPressed: onAction,
        ),
        if (hint.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.sm),
          Row(
            key: const ValueKey('device-action-hint'),
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              if (comingSoon) ...[
                const DeviceStatusChip(
                  status: DeviceSourceStatus.notConnected,
                  comingSoon: true,
                  dense: true,
                ),
                const SizedBox(width: AppSpacing.sm),
              ],
              Flexible(
                child: Text(
                  hint,
                  textAlign: comingSoon ? TextAlign.start : TextAlign.center,
                  style: AppTextStyles.caption,
                ),
              ),
            ],
          ),
        ],
        if (text != null) ...[
          const SizedBox(height: AppSpacing.sm),
          AppInfoNote(
            key: const ValueKey('device-action-message'),
            text: text,
            tone: messageIsWarning
                ? AppInfoNoteTone.warning
                : AppInfoNoteTone.info,
            liveRegion: true,
          ),
        ],
      ],
    );
  }
}
