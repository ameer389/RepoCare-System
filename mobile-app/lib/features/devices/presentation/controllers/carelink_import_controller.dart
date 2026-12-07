import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/glucose_data_exception.dart';
import '../../data/models/glucose_data_models.dart';
import '../providers/glucose_data_providers.dart';

// Largest file the app sends (the backend accepts 5 MiB; a 30-day export is
// about 1 MB).
const careLinkMaxFileBytes = 5 * 1024 * 1024;

enum CareLinkImportPhase { idle, uploading, processing, done }

class CareLinkImportState {
  const CareLinkImportState({
    this.fileName,
    this.bytes,
    this.timeZone,
    this.timeZoneConfirmed = false,
    this.phase = CareLinkImportPhase.idle,
    this.progress = 0,
    this.result,
    this.error,
    this.previousTimeZone,
  });

  // Shown on this screen only; never sent or stored.
  final String? fileName;
  // Held in memory only while this screen is open.
  final Uint8List? bytes;
  final String? timeZone;
  final bool timeZoneConfirmed;
  final CareLinkImportPhase phase;
  // Upload share, 0..1.
  final double progress;
  final CareLinkImportResult? result;
  final GlucoseDataErrorKind? error;
  // Zone of earlier imports, when the backend reported a mismatch.
  final String? previousTimeZone;

  bool get busy =>
      phase == CareLinkImportPhase.uploading ||
      phase == CareLinkImportPhase.processing;

  bool get canImport =>
      !busy && bytes != null && timeZone != null && timeZoneConfirmed;

  CareLinkImportState copyWith({
    String? fileName,
    Uint8List? bytes,
    bool clearFile = false,
    String? timeZone,
    bool? timeZoneConfirmed,
    CareLinkImportPhase? phase,
    double? progress,
    CareLinkImportResult? result,
    bool clearResult = false,
    GlucoseDataErrorKind? error,
    bool clearError = false,
    String? previousTimeZone,
    bool clearPreviousTimeZone = false,
  }) {
    return CareLinkImportState(
      fileName: clearFile ? null : fileName ?? this.fileName,
      bytes: clearFile ? null : bytes ?? this.bytes,
      timeZone: timeZone ?? this.timeZone,
      timeZoneConfirmed: timeZoneConfirmed ?? this.timeZoneConfirmed,
      phase: phase ?? this.phase,
      progress: progress ?? this.progress,
      result: clearResult ? null : result ?? this.result,
      error: clearError ? null : error ?? this.error,
      previousTimeZone: clearPreviousTimeZone
          ? null
          : previousTimeZone ?? this.previousTimeZone,
    );
  }
}

class CareLinkImportController extends Notifier<CareLinkImportState> {
  @override
  CareLinkImportState build() => const CareLinkImportState();

  // A suggestion only: the user still has to confirm it.
  void suggestTimeZone(String? zone) {
    if (zone != null && state.timeZone == null) {
      state = state.copyWith(timeZone: zone);
    }
  }

  void selectTimeZone(String zone) {
    if (state.busy) {
      return;
    }
    // A different zone must be confirmed again.
    state = state.copyWith(
      timeZone: zone,
      timeZoneConfirmed: zone == state.timeZone && state.timeZoneConfirmed,
      clearError: true,
    );
  }

  void confirmTimeZone(bool confirmed) {
    if (!state.busy) {
      state = state.copyWith(timeZoneConfirmed: confirmed);
    }
  }

  Future<void> pickFile() async {
    if (state.busy) {
      return;
    }
    final PickedCareLinkFile? file;
    try {
      file = await ref.read(careLinkFilePickerProvider).pickCsv();
    } catch (_) {
      state = state.copyWith(error: GlucoseDataErrorKind.unexpected);
      return;
    }
    if (!ref.mounted || file == null) {
      return;
    }
    if (!file.name.toLowerCase().endsWith('.csv')) {
      state = state.copyWith(
        clearFile: true,
        clearResult: true,
        error: GlucoseDataErrorKind.unsupportedFileType,
      );
      return;
    }
    if (file.bytes.isEmpty) {
      state = state.copyWith(
        clearFile: true,
        clearResult: true,
        error: GlucoseDataErrorKind.emptyFile,
      );
      return;
    }
    if (file.bytes.length > careLinkMaxFileBytes) {
      state = state.copyWith(
        clearFile: true,
        clearResult: true,
        error: GlucoseDataErrorKind.fileTooLarge,
      );
      return;
    }
    state = state.copyWith(
      fileName: file.name,
      bytes: file.bytes,
      phase: CareLinkImportPhase.idle,
      clearResult: true,
      clearError: true,
      clearPreviousTimeZone: true,
    );
  }

  // Sends the file. Re-sending the same file is always safe: nothing is
  // counted twice.
  Future<void> submit({bool confirmTimeZoneChange = false}) async {
    final bytes = state.bytes;
    final zone = state.timeZone;
    if (bytes == null ||
        zone == null ||
        !state.timeZoneConfirmed ||
        state.busy) {
      return;
    }
    state = state.copyWith(
      phase: CareLinkImportPhase.uploading,
      progress: 0,
      clearResult: true,
      clearError: true,
      clearPreviousTimeZone: true,
    );
    try {
      final result = await ref
          .read(glucoseDataRepositoryProvider)
          .importCareLinkCsv(
            bytes: bytes,
            timeZone: zone,
            confirmTimeZoneChange: confirmTimeZoneChange,
            onSendProgress: (progress) {
              if (!ref.mounted) {
                return;
              }
              state = state.copyWith(
                progress: progress,
                phase: progress >= 1
                    ? CareLinkImportPhase.processing
                    : CareLinkImportPhase.uploading,
              );
            },
          );
      if (!ref.mounted) {
        return;
      }
      state = state.copyWith(phase: CareLinkImportPhase.done, result: result);
      _refreshInsights();
    } on GlucoseDataException catch (error) {
      if (!ref.mounted) {
        return;
      }
      state = state.copyWith(
        phase: CareLinkImportPhase.idle,
        error: error.kind,
        result: error.partial,
        previousTimeZone: error.previousTimeZone,
      );
      if (error.partial != null) {
        _refreshInsights();
      }
    } catch (_) {
      if (ref.mounted) {
        state = state.copyWith(
          phase: CareLinkImportPhase.idle,
          error: GlucoseDataErrorKind.unexpected,
        );
      }
    }
  }

  void _refreshInsights() {
    ref.invalidate(glucoseSourcesProvider);
    ref.invalidate(glucoseHistoryControllerProvider);
  }
}

class PickedCareLinkFile {
  const PickedCareLinkFile({required this.name, required this.bytes});

  final String name;
  final Uint8List bytes;
}

abstract interface class CareLinkFilePicker {
  Future<PickedCareLinkFile?> pickCsv();
}
