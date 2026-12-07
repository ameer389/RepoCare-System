import '../../../../l10n/app_localizations.dart';
import '../../data/repocare_band/repocare_band_protocol.dart';
import '../../domain/repocare_band_stress.dart';
import '../controllers/repocare_band_controller.dart';

// Text for the band's connection/power state, shown in the header pill.
String bandStatusLabel(
  RepoCareBandState s,
  AppLocalizations l10n, {
  required int reconnectAttempts,
}) {
  switch (s.phase) {
    case BandPhase.disconnected:
      return l10n.bandPhaseDisconnected;
    case BandPhase.scanning:
      return l10n.bandPhaseScanning;
    case BandPhase.connecting:
      return l10n.bandPhaseConnecting;
    case BandPhase.reconnecting:
      return l10n.bandPhaseReconnecting(s.reconnectAttempt, reconnectAttempts);
    case BandPhase.connected:
      break;
  }
  return switch (s.power) {
    BandPower.sleeping || BandPower.wakePending =>
      s.power == BandPower.wakePending
          ? l10n.bandPhaseWaking
          : l10n.bandPhaseSleeping,
    BandPower.waking => l10n.bandPhaseWaking,
    BandPower.sleepPending => l10n.bandPhaseSleepPending,
    _ => s.stale ? l10n.bandPhaseNoData : l10n.bandPhaseConnected,
  };
}

String bandIssueMessage(BandIssue issue, AppLocalizations l10n) {
  return switch (issue) {
    BandIssue.bluetoothUnsupported => l10n.bandIssueBluetoothUnsupported,
    BandIssue.bluetoothOff => l10n.bandIssueBluetoothOff,
    BandIssue.permissionDenied => l10n.bandIssuePermissionDenied,
    BandIssue.locationServicesOff => l10n.bandIssueLocationOff,
    BandIssue.deviceNotFound => l10n.bandIssueDeviceNotFound,
    BandIssue.connectionFailed => l10n.bandIssueConnectionFailed,
    BandIssue.connectionLost => l10n.bandIssueConnectionLost,
    BandIssue.protocolUnsupported => l10n.bandIssueProtocolUnsupported,
    BandIssue.missingCharacteristics => l10n.bandIssueMissingCharacteristics,
    BandIssue.commandFailed => l10n.bandIssueCommandFailed,
    BandIssue.commandNotConfirmed => l10n.bandIssueCommandNotConfirmed,
    BandIssue.commandRejected => l10n.bandIssueCommandRejected,
    BandIssue.wakeNoData => l10n.bandIssueWakeNoData,
  };
}

String bandBatteryLabel(BandBattery? battery, AppLocalizations l10n) {
  final percent = battery?.percent;
  if (percent == null) return l10n.bandBatteryUnavailable;
  final text = l10n.deviceBatteryLevel(percent);
  return battery!.charging ? '$text · ${l10n.bandBatteryCharging}' : text;
}

String? bandConfidenceLabel(HrConfidence c, AppLocalizations l10n) {
  return switch (c) {
    HrConfidence.high => l10n.bandConfidenceHigh,
    HrConfidence.medium => l10n.bandConfidenceMedium,
    HrConfidence.low => l10n.bandConfidenceLow,
    HrConfidence.none => null,
  };
}

// Why a fingertip value (HR / SpO2) is not shown.
String bandFingertipReason(BandMeasurement? m, AppLocalizations l10n) {
  if (m == null) return l10n.bandValueUnavailable;
  if (m.motion || m.motionRestarted) return l10n.bandReasonMotion;
  return switch (m.ppgState) {
    PpgState.sensorMissing => l10n.bandReasonSensorMissing,
    PpgState.noContact => l10n.bandReasonNoContact,
    PpgState.settling => l10n.bandReasonSettling,
    PpgState.measuring || PpgState.valid => l10n.bandReasonMeasuring,
  };
}

String bandTempStateLabel(TempState? state, AppLocalizations l10n) {
  return switch (state) {
    TempState.stabilizing => l10n.bandTempStabilizing,
    TempState.valid => l10n.bandTempReady,
    TempState.deviceHeat => l10n.bandTempDeviceHeat,
    _ => l10n.bandValueUnavailable,
  };
}

String bandStressLevelLabel(StressLevel level, AppLocalizations l10n) {
  return switch (level) {
    StressLevel.low => l10n.bandStressLow,
    StressLevel.moderate => l10n.bandStressModerate,
    StressLevel.high => l10n.bandStressHigh,
  };
}

String bandStressMessage(StressView view, AppLocalizations l10n) {
  final seconds = view.remainingSec ?? 0;
  return switch (view.message) {
    StressMessage.sensorMissing => l10n.bandStressMsgSensorMissing,
    StressMessage.movement => l10n.bandStressMsgMovement,
    StressMessage.notCalibrated => l10n.bandStressMsgNotCalibrated,
    StressMessage.placeFingerForCheck => l10n.bandStressMsgPlaceFinger,
    StressMessage.calibrating => l10n.bandStressMsgCalibrating(seconds),
    StressMessage.calibratingWaitingHr => l10n.bandStressMsgWaitingHr,
    StressMessage.calibratingWaitingWindow => l10n.bandStressMsgWaitingWindow,
    StressMessage.calibrationSaved => l10n.bandStressMsgCalibrationSaved(
      seconds,
    ),
    StressMessage.measuring => l10n.bandStressMsgMeasuring(seconds),
    StressMessage.waitingCleanBeats => l10n.bandStressMsgWaitingBeats,
    StressMessage.stableResult => l10n.bandStressMsgStable,
    StressMessage.preliminaryResult => l10n.bandStressMsgPreliminary,
    StressMessage.bandSleeping => l10n.bandStressMsgSleeping,
    StressMessage.disconnected => l10n.bandStressMsgDisconnected,
  };
}

String bandSignalLabel(BandMeasurement? m, AppLocalizations l10n) {
  if (m == null ||
      m.ppgState == PpgState.noContact ||
      m.ppgState == PpgState.sensorMissing) {
    return l10n.bandSignalNone;
  }
  final q = m.signalQuality;
  if (q >= 70) return l10n.bandSignalGood;
  if (q >= 40) return l10n.bandSignalFair;
  if (q > 0) return l10n.bandSignalWeak;
  return l10n.bandSignalNone;
}

String bandUpdatedLabel(RepoCareBandState s, AppLocalizations l10n) {
  final last = s.lastPacketAt;
  final now = s.now ?? last;
  if (last == null || now == null) return l10n.bandValueUnavailable;
  final seconds = now.difference(last).inSeconds;
  return seconds <= 2 ? l10n.bandUpdatedNow : l10n.bandUpdatedAgo(seconds);
}

String bandUptime(int seconds) {
  final h = seconds ~/ 3600;
  final m = (seconds % 3600) ~/ 60;
  final s = seconds % 60;
  String two(int v) => v.toString().padLeft(2, '0');
  return h > 0 ? '$h:${two(m)}:${two(s)}' : '${two(m)}:${two(s)}';
}

// Enum names as the firmware spells them (SETTLING, NO_CONTACT, ...), for
// technical details only.
String bandWireName(Enum value) => value.name
    .replaceAllMapped(RegExp('[A-Z]'), (m) => '_${m[0]}')
    .toUpperCase();
