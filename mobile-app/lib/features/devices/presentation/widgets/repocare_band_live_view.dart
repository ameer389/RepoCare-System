import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_metric_tile.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/repocare_band/repocare_band_protocol.dart';
import '../../domain/device_source.dart';
import '../../domain/repocare_band_stress.dart';
import '../controllers/repocare_band_controller.dart';
import '../providers/repocare_band_providers.dart';
import 'device_detail_frame.dart';
import 'device_provides_section.dart';
import 'device_source_card.dart';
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

    return DeviceDetailFrame(
      title: l10n.repoCareBandTitle,
      // Values stream in over BLE; there is nothing to fetch on refresh.
      onRefresh: () async {},
      listKey: const ValueKey('band-live-view'),
      children: [
        if (band.isDemo) ...[
          AppInfoNote(
            key: const ValueKey('band-demo-banner'),
            text: l10n.bandDemoNotice,
            icon: Icons.science_outlined,
            tone: AppInfoNoteTone.warning,
            action: AppButton(
              key: const ValueKey('band-demo-simulate-loss'),
              label: l10n.bandDemoSimulateLoss,
              icon: Icons.link_off_rounded,
              variant: AppButtonVariant.secondary,
              dense: true,
              expand: false,
              onPressed: controller.simulateConnectionLoss,
            ),
          ),
          const SizedBox(height: 12),
        ],
        _BandHero(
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
          const SizedBox(height: 12),
          AppInfoNote(
            key: const ValueKey('band-issue'),
            text: bandIssueMessage(issue, l10n),
            icon: Icons.error_outline_rounded,
            tone: AppInfoNoteTone.warning,
            liveRegion: true,
          ),
        ],
        const SizedBox(height: 12),
        AppInfoNote(
          key: const ValueKey('band-hint'),
          icon: band.isSleeping
              ? Icons.bedtime_outlined
              : Icons.touch_app_outlined,
          text: band.isSleeping
              ? l10n.bandSleepingHint
              : band.power == BandPower.waking
              ? l10n.bandWakingHint
              : l10n.bandFingertipHint,
        ),
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.bandLiveReadings),
        const SizedBox(height: 10),
        _StatusRow(band: band),
        const SizedBox(height: 12),
        _MetricsGrid(band: band),
        if (_sessionSeconds(band) case final seconds?) ...[
          const SizedBox(height: 12),
          _SessionProgress(seconds: seconds, stress: band.stress),
        ],
        if (_SavingStatus.visible(band)) ...[
          const SizedBox(height: 12),
          _SavingStatus(band: band),
        ],
        const SizedBox(height: AppSpacing.lg),
        _TechnicalDetails(
          band: band,
          onRecalibrate: () => unawaited(controller.recalibrateStress()),
        ),
        const SizedBox(height: AppSpacing.md),
        AppInfoNote(
          icon: Icons.health_and_safety_outlined,
          text: l10n.devicesInformationalNotice,
        ),
      ],
    );
  }

  static int? _sessionSeconds(RepoCareBandState band) {
    final m = band.measurement;
    if (m == null || !m.sessionActive || band.isSleeping) return null;
    return m.sessionSec;
  }
}

// Top card: the band's identity, live link status, battery and the Sleep /
// Wake and Disconnect actions. Laid out like the device source hero.
class _BandHero extends StatelessWidget {
  const _BandHero({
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
    final identity = deviceSourceIdentity(DeviceSource.repoCareBand);
    final live = band.isLinkUp;
    final tone = switch (band.power) {
      _ when !live => AppStatusTone.neutral,
      BandPower.sleeping ||
      BandPower.wakePending ||
      BandPower.sleepPending => AppStatusTone.info,
      _ when band.stale => AppStatusTone.low,
      _ => AppStatusTone.normal,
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
    final showPower = live && band.hasControl && powerAction != null;

    return AppCard(
      key: const ValueKey('band-hero'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              AppIconTile(
                icon: identity.icon,
                color: identity.color,
                tint: identity.tint,
                size: 56,
                radius: 18,
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    BidiNameText(
                      l10n.repoCareBandTitle,
                      style: AppTextStyles.headlineSmall,
                    ),
                    Text(
                      deviceSourceSubtitle(DeviceSource.repoCareBand, l10n),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.caption.copyWith(
                        color: AppColors.textTertiary,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.xs,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              AppStatusChip(
                key: const ValueKey('band-status'),
                tone: tone,
                label: status,
                busy: band.isBusy,
              ),
              if (band.isDemo) const _SimulatedTag(),
              if (live)
                AppStatusChip.neutral(
                  key: const ValueKey('band-battery'),
                  label: bandBatteryLabel(band.battery, l10n),
                  icon: band.battery?.charging == true
                      ? Icons.battery_charging_full_rounded
                      : Icons.battery_std_rounded,
                ),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          Row(
            children: [
              if (showPower) ...[
                Expanded(
                  child: AppButton(
                    key: const ValueKey('band-power-action'),
                    label: powerAction.$1,
                    icon: powerAction.$2,
                    variant: AppButtonVariant.soft,
                    dense: true,
                    onPressed: powerAction.$3,
                  ),
                ),
                const SizedBox(width: AppSpacing.sm),
              ],
              Expanded(
                child: AppButton(
                  key: const ValueKey('band-disconnect'),
                  label: band.phase == BandPhase.reconnecting
                      ? l10n.bandActionCancel
                      : l10n.bandActionDisconnect,
                  icon: Icons.bluetooth_disabled_rounded,
                  variant: AppButtonVariant.secondary,
                  dense: true,
                  onPressed: onDisconnect,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

// Marks demo-transport values so they are never mistaken for real readings.
class _SimulatedTag extends StatelessWidget {
  const _SimulatedTag({this.dense = false});

  final bool dense;

  @override
  Widget build(BuildContext context) {
    return AppStatusChip(
      key: const ValueKey('band-simulated-tag'),
      tone: AppStatusTone.low,
      label: AppLocalizations.of(context).bandDemoSimulatedTag,
      icon: Icons.science_outlined,
      dense: dense,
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
      spacing: 6,
      runSpacing: 6,
      children: [
        for (final (icon, label) in chips)
          AppStatusChip.neutral(label: label, icon: icon, dense: true),
      ],
    );
  }
}

class _MetricsGrid extends StatelessWidget {
  const _MetricsGrid({required this.band});

  final RepoCareBandState band;

  static const double gap = 12;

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

    final tiles = [
      _MetricTile(
        key: const ValueKey('band-metric-heartRate'),
        type: DeviceDataType.heartRate,
        title: l10n.bandMetricHeartRate,
        value: hr?.round().toString(),
        unit: l10n.bandUnitBpm,
        caption: hr != null
            ? bandConfidenceLabel(m!.hrConfidence, l10n)
            : idle ?? bandFingertipReason(m, l10n),
        stale: band.stale,
        simulated: band.isDemo,
      ),
      _MetricTile(
        key: const ValueKey('band-metric-spo2'),
        type: DeviceDataType.spo2,
        title: l10n.bandMetricSpo2,
        value: spo2?.round().toString(),
        unit: '%',
        caption: spo2 != null
            ? l10n.bandSpo2Note
            : idle ?? bandFingertipReason(m, l10n),
        stale: band.stale,
        simulated: band.isDemo,
      ),
      _MetricTile(
        key: const ValueKey('band-metric-temperature'),
        type: DeviceDataType.wristTemperature,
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
      _MetricTile(
        key: const ValueKey('band-metric-stress'),
        type: DeviceDataType.stress,
        title: l10n.bandMetricStress,
        value: result == null ? null : bandStressLevelLabel(result.level, l10n),
        // The level is a localized word: it follows the paragraph direction.
        isolateValue: false,
        detail: result == null ? null : _scoreText(result.score, l10n),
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
        // Two tiles per row, as on the Google Health screen; one per row on
        // a very narrow phone so long labels and captions keep their room.
        if (constraints.maxWidth < 340) {
          return Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              for (var i = 0; i < tiles.length; i++) ...[
                if (i > 0) const SizedBox(height: gap),
                tiles[i],
              ],
            ],
          );
        }
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            for (var i = 0; i < tiles.length; i += 2) ...[
              if (i > 0) const SizedBox(height: gap),
              IntrinsicHeight(
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Expanded(child: tiles[i]),
                    const SizedBox(width: gap),
                    Expanded(child: tiles[i + 1]),
                  ],
                ),
              ),
            ],
          ],
        );
      },
    );
  }

  // "33 / 100" as one left-to-right run, so Arabic never shows "100 / 33".
  static String _scoreText(int score, AppLocalizations l10n) =>
      bidiLtrRun(l10n.bandStressScore(score));

  static String? _lastStress(StressView? stress, AppLocalizations l10n) {
    final last = stress?.lastResult;
    if (last == null || stress?.result != null) return null;
    return l10n.bandStressLastResult(
      bandStressLevelLabel(last.level, l10n),
      _scoreText(last.score, l10n),
    );
  }
}

// One live reading in the shared metric tile style: vital icon and colour,
// the value with its unit (or "—" when unavailable, never 0), then its
// quality caption and footnote.
class _MetricTile extends StatelessWidget {
  const _MetricTile({
    required this.type,
    required this.title,
    required this.value,
    required this.caption,
    this.unit,
    this.isolateValue = true,
    this.detail,
    this.footnote,
    this.stale = false,
    this.simulated = false,
    super.key,
  });

  final DeviceDataType type;
  final String title;
  // Null renders as unavailable ("—"), never as 0.
  final String? value;
  final String? unit;
  final bool isolateValue;
  final String? caption;
  final String? detail;
  final String? footnote;
  final bool stale;
  // Demo transport: every value on the tile is simulated.
  final bool simulated;

  @override
  Widget build(BuildContext context) {
    final color = deviceDataTypeColor(type);
    final hasValue = value != null;
    return Opacity(
      opacity: stale ? 0.55 : 1,
      child: AppCard(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AppMetricTile(
              label: title,
              value: value ?? '—',
              unit: hasValue ? unit : null,
              icon: deviceDataTypeIcon(type),
              iconColor: color,
              valueColor: hasValue ? AppColors.ink : AppColors.textTertiary,
              labelMaxLines: 2,
              isolateValue: isolateValue,
            ),
            if (detail != null)
              Text(
                detail!,
                style: AppTextStyles.label.copyWith(
                  color: color,
                  fontWeight: FontWeight.w600,
                ),
              ),
            if (caption != null || simulated) ...[
              const SizedBox(height: AppSpacing.sm),
              Wrap(
                spacing: 6,
                runSpacing: AppSpacing.xs,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  if (caption != null)
                    Text(
                      caption!,
                      style: AppTextStyles.micro.copyWith(
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                  if (simulated) const _SimulatedTag(dense: true),
                ],
              ),
            ],
            if (footnote != null) ...[
              const SizedBox(height: AppSpacing.xs),
              Text(
                footnote!,
                style: AppTextStyles.micro.copyWith(
                  color: AppColors.textTertiary,
                ),
              ),
            ],
          ],
        ),
      ),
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
        Text(l10n.bandSessionProgress(seconds), style: AppTextStyles.caption),
        const SizedBox(height: 6),
        ClipRRect(
          borderRadius: BorderRadius.circular(AppRadius.pill),
          child: LinearProgressIndicator(
            value: target <= 0 ? null : (elapsed / target).clamp(0.0, 1.0),
            minHeight: 6,
            color: AppColors.normal,
            backgroundColor: AppColors.normalTint,
          ),
        ),
      ],
    );
  }
}

// Whether readings reach the account: linking, saved count or a failure.
// Demo readings are never saved, so nothing is shown for them.
class _SavingStatus extends StatelessWidget {
  const _SavingStatus({required this.band});

  final RepoCareBandState band;

  static String? _text(RepoCareBandState band, AppLocalizations l10n) {
    return switch (band.registration) {
      BandRegistration.demo => null,
      BandRegistration.registering => l10n.bandRegistering,
      BandRegistration.failed => l10n.bandRegistrationFailed,
      _ when band.uploadFailed => l10n.bandSavingFailed,
      _ when band.savedReadings > 0 => l10n.bandSavedReadings(
        band.savedReadings,
      ),
      _ => null,
    };
  }

  static bool visible(RepoCareBandState band) =>
      band.registration != BandRegistration.demo &&
      (band.registration == BandRegistration.registering ||
          band.registration == BandRegistration.failed ||
          band.uploadFailed ||
          band.savedReadings > 0);

  @override
  Widget build(BuildContext context) {
    final text = _text(band, AppLocalizations.of(context));
    if (text == null) return const SizedBox.shrink();
    final failed =
        band.registration == BandRegistration.failed || band.uploadFailed;
    final saved = !failed && band.registration != BandRegistration.registering;
    return AppInfoNote(
      key: const ValueKey('band-saving-status'),
      text: text,
      icon: failed
          ? Icons.cloud_off_outlined
          : saved
          ? Icons.cloud_done_outlined
          : Icons.cloud_upload_outlined,
      tone: failed
          ? AppInfoNoteTone.warning
          : saved
          ? AppInfoNoteTone.success
          : AppInfoNoteTone.info,
      liveRegion: failed,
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

    return AppCard(
      padding: EdgeInsets.zero,
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        clipBehavior: Clip.antiAlias,
        child: Theme(
          data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
          child: ExpansionTile(
            key: const ValueKey('band-technical-details'),
            tilePadding: const EdgeInsetsDirectional.fromSTEB(16, 2, 12, 2),
            childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
            iconColor: AppColors.textSecondary,
            collapsedIconColor: AppColors.textSecondary,
            leading: const Icon(
              Icons.tune_rounded,
              size: 20,
              color: AppColors.textSecondary,
            ),
            title: Text(l10n.bandTechnicalDetails, style: AppTextStyles.title),
            children: [
              for (final (label, value) in rows)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 4),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                        flex: 5,
                        child: Text(label, style: AppTextStyles.caption),
                      ),
                      const SizedBox(width: AppSpacing.sm),
                      Expanded(
                        flex: 6,
                        child: Text(
                          value,
                          textDirection: TextDirection.ltr,
                          textAlign:
                              Directionality.of(context) == TextDirection.rtl
                              ? TextAlign.right
                              : TextAlign.left,
                          style: AppTextStyles.bodySmall.copyWith(
                            fontWeight: FontWeight.w500,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              if (baseline != null) ...[
                const SizedBox(height: AppSpacing.sm),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: AppButton(
                    key: const ValueKey('band-recalibrate'),
                    label: l10n.bandRecalibrate,
                    icon: Icons.restart_alt_rounded,
                    variant: AppButtonVariant.secondary,
                    dense: true,
                    expand: false,
                    onPressed: onRecalibrate,
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}
