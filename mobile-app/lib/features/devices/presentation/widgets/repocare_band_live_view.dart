import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/repocare_band/repocare_band_protocol.dart';
import '../../domain/repocare_band_stress.dart';
import '../controllers/repocare_band_controller.dart';
import '../providers/repocare_band_providers.dart';
import 'devices_header.dart';
import 'repocare_band_formatting.dart';

// Live RepoCare Band screen: real values received over BLE, power controls,
// and (collapsed) technical diagnostics. Nothing here is estimated by the UI:
// an unavailable value is shown as unavailable, never as a number.
class RepoCareBandLiveView extends ConsumerWidget {
  const RepoCareBandLiveView({required this.band, super.key});

  final RepoCareBandState band;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(repoCareBandControllerProvider.notifier);
    final reconnectAttempts = ref
        .watch(repoCareBandTimingsProvider)
        .reconnectDelays
        .length;
    final issue = band.issue;

    return Scaffold(
      extendBody: true,
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          Positioned.fill(
            child: SafeArea(
              child: ListView(
                key: const ValueKey('band-live-view'),
                padding: devicesPagePadding,
                children: [
                  DevicesHeader(
                    title: l10n.repoCareBandTitle,
                    onBack: () => context.canPop()
                        ? context.pop()
                        : context.go(AppRoutes.devices),
                  ),
                  const SizedBox(height: AppSpacing.lg),
                  if (band.isDemo) ...[
                    _DemoBanner(
                      onSimulateLoss: controller.simulateConnectionLoss,
                    ),
                    const SizedBox(height: AppSpacing.md),
                  ],
                  _HeaderCard(
                    band: band,
                    status: bandStatusLabel(
                      band,
                      l10n,
                      reconnectAttempts: reconnectAttempts,
                    ),
                    onSleep: () => unawaited(controller.sleep()),
                    onWake: () => unawaited(controller.wake()),
                    onDisconnect: () => unawaited(controller.disconnect()),
                  ),
                  if (issue != null) ...[
                    const SizedBox(height: AppSpacing.md),
                    _Notice(
                      key: const ValueKey('band-issue'),
                      message: bandIssueMessage(issue, l10n),
                      warning: true,
                    ),
                  ],
                  const SizedBox(height: AppSpacing.md),
                  _Notice(
                    key: const ValueKey('band-hint'),
                    message: band.isSleeping
                        ? l10n.bandSleepingHint
                        : band.power == BandPower.waking
                        ? l10n.bandWakingHint
                        : l10n.bandFingertipHint,
                  ),
                  const SizedBox(height: AppSpacing.md),
                  _MetricsGrid(band: band),
                  const SizedBox(height: AppSpacing.md),
                  _StatusRow(band: band),
                  if (_sessionSeconds(band) case final seconds?) ...[
                    const SizedBox(height: AppSpacing.md),
                    _SessionProgress(seconds: seconds, stress: band.stress),
                  ],
                  const SizedBox(height: AppSpacing.md),
                  _SavingStatus(band: band),
                  const SizedBox(height: AppSpacing.md),
                  _TechnicalDetails(
                    band: band,
                    onRecalibrate: () =>
                        unawaited(controller.recalibrateStress()),
                  ),
                  const SizedBox(height: AppSpacing.lg),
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
    );
  }

  static int? _sessionSeconds(RepoCareBandState band) {
    final m = band.measurement;
    if (m == null || !m.sessionActive || band.isSleeping) return null;
    return m.sessionSec;
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.child, this.padding});

  final Widget child;
  final EdgeInsetsGeometry? padding;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: padding ?? const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}

class _HeaderCard extends StatelessWidget {
  const _HeaderCard({
    required this.band,
    required this.status,
    required this.onSleep,
    required this.onWake,
    required this.onDisconnect,
  });

  final RepoCareBandState band;
  final String status;
  final VoidCallback onSleep;
  final VoidCallback onWake;
  final VoidCallback onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final live = band.isLinkUp;
    final (statusColor, statusBackground) = switch (band.power) {
      _ when !live => (AppColors.textSecondary, const Color(0xFFEFF3F8)),
      BandPower.sleeping ||
      BandPower.wakePending ||
      BandPower.sleepPending => (AppColors.deep, const Color(0xFFE8F0FB)),
      _ when band.stale => (const Color(0xFFB46A00), const Color(0xFFFFF0C2)),
      _ => (AppColors.teal, const Color(0xFFE6FAF7)),
    };

    final powerAction = switch (band.power) {
      BandPower.awake => (
        l10n.bandActionSleep,
        Icons.bedtime_outlined,
        onSleep,
      ),
      BandPower.sleepPending => (
        l10n.bandPhaseSleepPending,
        Icons.bedtime_outlined,
        null,
      ),
      BandPower.sleeping => (
        l10n.bandActionWake,
        Icons.wb_sunny_outlined,
        onWake,
      ),
      BandPower.wakePending ||
      BandPower.waking => (l10n.bandPhaseWaking, Icons.wb_sunny_outlined, null),
      BandPower.unknown => null,
    };

    return _Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 52,
                height: 52,
                decoration: BoxDecoration(
                  color: AppColors.blue.withValues(alpha: 0.1),
                  borderRadius: BorderRadius.circular(AppRadius.md),
                ),
                child: const Icon(
                  Icons.watch_rounded,
                  color: AppColors.blue,
                  size: 28,
                ),
              ),
              const SizedBox(width: AppSpacing.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      l10n.repoCareBandTitle,
                      style: textTheme.titleMedium?.copyWith(
                        color: AppColors.textPrimary,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: AppSpacing.xs),
                    Wrap(
                      spacing: AppSpacing.sm,
                      runSpacing: AppSpacing.xs,
                      children: [
                        _Pill(
                          key: const ValueKey('band-status'),
                          label: status,
                          color: statusColor,
                          background: statusBackground,
                          busy: band.isBusy,
                        ),
                        if (band.isDemo) const _SimulatedTag(),
                        if (live)
                          _Pill(
                            key: const ValueKey('band-battery'),
                            label: bandBatteryLabel(band.battery, l10n),
                            icon: band.battery?.charging == true
                                ? Icons.battery_charging_full_rounded
                                : Icons.battery_std_rounded,
                            color: AppColors.textPrimary,
                            background: const Color(0xFFF1F5FA),
                          ),
                      ],
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          Row(
            children: [
              if (live && band.hasControl && powerAction != null) ...[
                Expanded(
                  child: FilledButton.icon(
                    key: const ValueKey('band-power-action'),
                    onPressed: powerAction.$3,
                    icon: Icon(powerAction.$2, size: 18),
                    label: Text(
                      powerAction.$1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    style: FilledButton.styleFrom(
                      backgroundColor: AppColors.blue,
                      minimumSize: const Size(0, 46),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(AppRadius.md),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: AppSpacing.sm),
              ],
              Expanded(
                child: OutlinedButton.icon(
                  key: const ValueKey('band-disconnect'),
                  onPressed: onDisconnect,
                  icon: const Icon(Icons.bluetooth_disabled_rounded, size: 18),
                  label: Text(
                    band.phase == BandPhase.reconnecting
                        ? l10n.bandActionCancel
                        : l10n.bandActionDisconnect,
                    overflow: TextOverflow.ellipsis,
                  ),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: AppColors.blue,
                    minimumSize: const Size(0, 46),
                    side: BorderSide(
                      color: AppColors.blue.withValues(alpha: 0.35),
                    ),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(AppRadius.md),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _Pill extends StatelessWidget {
  const _Pill({
    required this.label,
    required this.color,
    required this.background,
    this.icon,
    this.busy = false,
    super.key,
  });

  final String label;
  final Color color;
  final Color background;
  final IconData? icon;
  final bool busy;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(AppRadius.lg),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (busy)
            Padding(
              padding: const EdgeInsetsDirectional.only(end: 6),
              child: SizedBox.square(
                dimension: 12,
                child: CircularProgressIndicator(strokeWidth: 2, color: color),
              ),
            )
          else if (icon != null)
            Padding(
              padding: const EdgeInsetsDirectional.only(end: 4),
              child: Icon(icon, size: 15, color: color),
            ),
          Flexible(
            child: Text(
              label,
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                color: color,
                fontWeight: FontWeight.w800,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _Notice extends StatelessWidget {
  const _Notice({required this.message, this.warning = false, super.key});

  final String message;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final accent = warning ? const Color(0xFFB46A00) : AppColors.blue;
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: warning
            ? const Color(0xFFFFF7E0)
            : AppColors.blue.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            warning ? Icons.error_outline_rounded : Icons.info_outline_rounded,
            color: accent,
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

// Marks demo-transport values so they are never mistaken for real readings.
class _SimulatedTag extends StatelessWidget {
  const _SimulatedTag();

  @override
  Widget build(BuildContext context) {
    return _Pill(
      key: const ValueKey('band-simulated-tag'),
      label: AppLocalizations.of(context).bandDemoSimulatedTag,
      icon: Icons.science_outlined,
      color: const Color(0xFF8A5A00),
      background: const Color(0xFFFFF0C2),
    );
  }
}

class _DemoBanner extends StatelessWidget {
  const _DemoBanner({required this.onSimulateLoss});

  final VoidCallback onSimulateLoss;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      key: const ValueKey('band-demo-banner'),
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: const Color(0xFFFFF0C2),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.bandDemoNotice,
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
          ),
          TextButton(
            key: const ValueKey('band-demo-simulate-loss'),
            onPressed: onSimulateLoss,
            child: Text(l10n.bandDemoSimulateLoss),
          ),
        ],
      ),
    );
  }
}

class _MetricsGrid extends StatelessWidget {
  const _MetricsGrid({required this.band});

  final RepoCareBandState band;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final m = band.measurement;
    final live = band.isLinkUp && !band.isSleeping && m != null;
    final hr = live ? m.heartRateBpm : null;
    final spo2 = live ? m.spo2Percent : null;
    final temp = live ? band.displayedTempC : null;
    final stress = band.stress;
    final result = live ? stress?.result : null;
    final idle = !live
        ? (band.isSleeping ? l10n.bandPhaseSleeping : l10n.bandValueUnavailable)
        : null;

    final cards = [
      _MetricCard(
        key: const ValueKey('band-metric-heartRate'),
        icon: Icons.favorite_border_rounded,
        accent: const Color(0xFFFF3366),
        background: const Color(0xFFFFF4F7),
        title: l10n.bandMetricHeartRate,
        value: hr?.round().toString(),
        unit: l10n.bandUnitBpm,
        caption: hr != null
            ? bandConfidenceLabel(m!.hrConfidence, l10n)
            : idle ?? bandFingertipReason(m, l10n),
        stale: band.stale,
        simulated: band.isDemo,
      ),
      _MetricCard(
        key: const ValueKey('band-metric-spo2'),
        icon: Icons.air_rounded,
        accent: const Color(0xFF7C4DFF),
        background: const Color(0xFFFAF7FF),
        title: l10n.bandMetricSpo2,
        value: spo2?.round().toString(),
        unit: '%',
        caption: spo2 != null
            ? l10n.bandSpo2Note
            : idle ?? bandFingertipReason(m, l10n),
        stale: band.stale,
        simulated: band.isDemo,
      ),
      _MetricCard(
        key: const ValueKey('band-metric-temperature'),
        icon: Icons.thermostat_rounded,
        accent: const Color(0xFFB46A00),
        background: const Color(0xFFFFF0C2),
        title: l10n.bandMetricSkinTemp,
        value: temp?.toStringAsFixed(1),
        unit: '°C',
        caption: temp != null
            ? bandTempStateLabel(band.tempState, l10n)
            : idle ?? bandTempStateLabel(band.tempState, l10n),
        footnote: l10n.bandTempNote,
        stale: band.stale,
        simulated: band.isDemo,
      ),
      _MetricCard(
        key: const ValueKey('band-metric-stress'),
        icon: Icons.self_improvement_rounded,
        accent: AppColors.teal,
        background: const Color(0xFFF0FFFC),
        title: l10n.bandMetricStress,
        value: result == null ? null : bandStressLevelLabel(result.level, l10n),
        unit: null,
        detail: result == null ? null : l10n.bandStressScore(result.score),
        caption: result != null
            ? l10n.bandStressBaselineNote
            : idle ??
                  (stress == null
                      ? l10n.bandValueUnavailable
                      : bandStressMessage(stress, l10n)),
        footnote: _lastStress(stress, l10n) ?? l10n.bandStressDisclaimer,
        stale: band.stale,
        simulated: band.isDemo,
      ),
    ];

    return LayoutBuilder(
      builder: (context, constraints) {
        final columns = constraints.maxWidth >= 340 ? 2 : 1;
        final width =
            (constraints.maxWidth - AppSpacing.sm * (columns - 1)) / columns;
        return Wrap(
          spacing: AppSpacing.sm,
          runSpacing: AppSpacing.sm,
          children: [
            for (final card in cards) SizedBox(width: width, child: card),
          ],
        );
      },
    );
  }

  static String? _lastStress(StressView? stress, AppLocalizations l10n) {
    final last = stress?.lastResult;
    if (last == null || stress?.result != null) return null;
    return l10n.bandStressLastResult(
      bandStressLevelLabel(last.level, l10n),
      last.score,
    );
  }
}

class _MetricCard extends StatelessWidget {
  const _MetricCard({
    required this.icon,
    required this.accent,
    required this.background,
    required this.title,
    required this.value,
    required this.unit,
    required this.caption,
    this.detail,
    this.footnote,
    this.stale = false,
    this.simulated = false,
    super.key,
  });

  final IconData icon;
  final Color accent;
  final Color background;
  final String title;
  // Null renders as unavailable ("—"), never as 0.
  final String? value;
  final String? unit;
  final String? caption;
  final String? detail;
  final String? footnote;
  final bool stale;
  // Demo transport: every value on the card is simulated.
  final bool simulated;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final hasValue = value != null;
    return Opacity(
      opacity: stale ? 0.55 : 1,
      child: _Card(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Container(
                  width: 34,
                  height: 34,
                  decoration: BoxDecoration(
                    color: background,
                    borderRadius: BorderRadius.circular(AppRadius.sm),
                  ),
                  child: Icon(icon, color: accent, size: 20),
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  child: Text(
                    title,
                    style: textTheme.labelLarge?.copyWith(
                      color: AppColors.textSecondary,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ),
              ],
            ),
            if (simulated) ...[
              const SizedBox(height: AppSpacing.xs),
              const _SimulatedTag(),
            ],
            const SizedBox(height: AppSpacing.sm),
            Wrap(
              crossAxisAlignment: WrapCrossAlignment.end,
              spacing: AppSpacing.xs,
              children: [
                Text(
                  value ?? '—',
                  style: textTheme.headlineSmall?.copyWith(
                    color: hasValue
                        ? AppColors.textPrimary
                        : AppColors.textSecondary,
                    fontWeight: FontWeight.w900,
                  ),
                ),
                if (hasValue && unit != null)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 4),
                    child: Text(
                      unit!,
                      style: textTheme.labelLarge?.copyWith(
                        color: AppColors.textSecondary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
                if (detail != null)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 4),
                    child: Text(
                      detail!,
                      style: textTheme.labelLarge?.copyWith(
                        color: accent,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
              ],
            ),
            if (caption != null) ...[
              const SizedBox(height: AppSpacing.xs),
              Text(
                caption!,
                style: textTheme.bodySmall?.copyWith(
                  color: hasValue ? accent : AppColors.textSecondary,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
            if (footnote != null) ...[
              const SizedBox(height: AppSpacing.xs),
              Text(
                footnote!,
                style: textTheme.bodySmall?.copyWith(
                  color: AppColors.textSecondary,
                  fontWeight: FontWeight.w500,
                  fontSize: 11,
                  height: 1.25,
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _StatusRow extends StatelessWidget {
  const _StatusRow({required this.band});

  final RepoCareBandState band;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final m = band.isSleeping ? null : band.measurement;
    final chips = <(IconData, String)>[
      (Icons.sensors_rounded, bandSignalLabel(m, l10n)),
      if (m != null && m.imuPresent)
        (
          m.motion
              ? Icons.directions_run_rounded
              : Icons.accessibility_new_rounded,
          m.motion ? l10n.bandMoving : l10n.bandStill,
        ),
      (
        Icons.schedule_rounded,
        band.isSleeping ? l10n.bandPhaseSleeping : bandUpdatedLabel(band, l10n),
      ),
    ];
    return Wrap(
      key: const ValueKey('band-status-row'),
      spacing: AppSpacing.sm,
      runSpacing: AppSpacing.sm,
      children: [
        for (final (icon, label) in chips)
          _Pill(
            label: label,
            icon: icon,
            color: AppColors.textSecondary,
            background: AppColors.surface,
          ),
      ],
    );
  }
}

class _SessionProgress extends StatelessWidget {
  const _SessionProgress({required this.seconds, required this.stress});

  final int seconds;
  final StressView? stress;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final target = stress?.targetSec ?? 120;
    final elapsed = stress?.sessionSec ?? seconds;
    return Column(
      key: const ValueKey('band-session-progress'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          l10n.bandSessionProgress(seconds),
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        ClipRRect(
          borderRadius: BorderRadius.circular(AppRadius.sm),
          child: LinearProgressIndicator(
            value: target <= 0 ? null : (elapsed / target).clamp(0.0, 1.0),
            minHeight: 4,
            color: AppColors.teal,
            backgroundColor: AppColors.teal.withValues(alpha: 0.12),
          ),
        ),
      ],
    );
  }
}

class _SavingStatus extends StatelessWidget {
  const _SavingStatus({required this.band});

  final RepoCareBandState band;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = switch (band.registration) {
      BandRegistration.demo => null,
      BandRegistration.registering => l10n.bandRegistering,
      BandRegistration.failed => l10n.bandRegistrationFailed,
      _ when band.uploadFailed => l10n.bandSavingFailed,
      _ when band.savedReadings > 0 => l10n.bandSavedReadings(
        band.savedReadings,
      ),
      _ => null,
    };
    if (text == null) return const SizedBox.shrink();
    return Text(
      text,
      key: const ValueKey('band-saving-status'),
      style: Theme.of(context).textTheme.bodySmall?.copyWith(
        color: band.registration == BandRegistration.failed || band.uploadFailed
            ? const Color(0xFFB46A00)
            : AppColors.textSecondary,
        fontWeight: FontWeight.w700,
      ),
    );
  }
}

class _TechnicalDetails extends StatelessWidget {
  const _TechnicalDetails({required this.band, required this.onRecalibrate});

  final RepoCareBandState band;
  final VoidCallback onRecalibrate;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final m = band.measurement;
    final d = band.diagnostics;
    final battery = band.battery;
    final baseline = band.stress?.baseline;
    String dash(Object? v) => v?.toString() ?? '—';

    final rows = <(String, String)>[
      (
        l10n.bandTechPpgState,
        m == null
            ? '—'
            : '${bandWireName(m.ppgState)} / ${bandWireName(m.ppgReason)}',
      ),
      (
        l10n.bandTechSignalQuality,
        m == null ? '—' : '${m.signalQuality} / 100',
      ),
      (
        l10n.bandTechHrConfidence,
        m == null ? '—' : bandWireName(m.hrConfidence),
      ),
      (
        l10n.bandTechRhythm,
        m?.rhythmBpm == null ? '—' : '${m!.rhythmBpm!.toStringAsFixed(1)} BPM',
      ),
      (
        l10n.bandTechPrv,
        m?.prvRmssdMs == null ? '—' : '${m!.prvRmssdMs!.toStringAsFixed(1)} ms',
      ),
      (
        l10n.bandTechPrvWindow,
        m?.prvRmssdMs == null
            ? '—'
            : m!.prvFinal
            ? '120 s'
            : m.prvHeld
            ? '60 s (held)'
            : '60 s',
      ),
      (l10n.bandTechCoverage, m == null ? '—' : '${m.prvCoveragePct}% (≥ 90%)'),
      (l10n.bandTechRejected, d == null ? '—' : '${d.prvRejectedPct}% (≤ 10%)'),
      (
        l10n.bandTechSession,
        m == null ? '—' : '${m.sessionSec}${m.sessionSec >= 255 ? '+' : ''} s',
      ),
      (
        l10n.bandTechSpo2Ratio,
        d?.spo2Ratio == null
            ? '—'
            : '${d!.spo2Ratio!.toStringAsFixed(4)} · r=${d.spo2Correlation.toStringAsFixed(2)} · ${m == null ? '' : bandWireName(m.spo2Reason)}',
      ),
      (
        l10n.bandTechPerfusion,
        d == null
            ? '—'
            : '${d.perfusionPct.toStringAsFixed(2)}% · IR DC ${d.irDc}',
      ),
      (
        l10n.bandTechMotion,
        d == null ? '—' : '${(d.motionRmsG * 1000).round()} mg',
      ),
      (l10n.bandTechTempState, d == null ? '—' : bandWireName(d.tempState)),
      (
        l10n.bandTechBatteryVoltage,
        battery?.volts == null
            ? '—'
            : '${battery!.volts!.toStringAsFixed(2)} V${battery.charging ? ' · ${l10n.bandBatteryCharging}' : ''}',
      ),
      (l10n.bandTechUptime, d == null ? '—' : bandUptime(d.uptimeSec)),
      (
        l10n.bandTechBootId,
        d == null
            ? '—'
            : '0x${d.bootId.toRadixString(16).toUpperCase().padLeft(4, '0')}',
      ),
      (l10n.bandTechSequence, dash(m?.sequence)),
      (l10n.bandTechMissed, band.missedPackets.toString()),
      (
        l10n.bandTechPacketVersion,
        'c002 v${m?.version ?? RepoCareBandProtocol.measurementVersion}',
      ),
      (
        l10n.bandTechBaseline,
        baseline == null
            ? l10n.bandTechBaselineNone
            : 'RMSSD ${baseline.rmssd.toStringAsFixed(1)} ms · HR ${baseline.hr?.toStringAsFixed(0) ?? '—'} BPM'
                  '${band.baselinePersisted ? '' : ' · ${l10n.bandTechBaselineNotSaved}'}',
      ),
    ];

    return _Card(
      padding: EdgeInsets.zero,
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        clipBehavior: Clip.antiAlias,
        child: Theme(
          data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
          child: ExpansionTile(
            key: const ValueKey('band-technical-details'),
            tilePadding: const EdgeInsets.symmetric(horizontal: AppSpacing.md),
            childrenPadding: const EdgeInsets.fromLTRB(
              AppSpacing.md,
              0,
              AppSpacing.md,
              AppSpacing.md,
            ),
            title: Text(
              l10n.bandTechnicalDetails,
              style: textTheme.titleSmall?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w800,
              ),
            ),
            children: [
              for (final (label, value) in rows)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 3),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                        flex: 5,
                        child: Text(
                          label,
                          style: textTheme.bodySmall?.copyWith(
                            color: AppColors.textSecondary,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                      Expanded(
                        flex: 6,
                        child: Text(
                          value,
                          textDirection: TextDirection.ltr,
                          style: textTheme.bodySmall?.copyWith(
                            color: AppColors.textPrimary,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              if (baseline != null)
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    key: const ValueKey('band-recalibrate'),
                    onPressed: onRecalibrate,
                    child: Text(l10n.bandRecalibrate),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}
