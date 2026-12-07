import 'package:dio/dio.dart';

import 'models/glucose_data_models.dart';
import 'models/google_health_models.dart' show asJsonMap;

// Failure kinds of the source-aware glucose endpoints and the CareLink CSV
// import. Contract codes arrive in errors[0].message.
enum GlucoseDataErrorKind {
  // 404: the route is not enabled on this backend.
  notAvailable,
  sessionExpired,
  network,
  invalidRange,
  missingFile,
  unsupportedFileType,
  fileTooLarge,
  emptyFile,
  invalidEncoding,
  malformedCsv,
  notACareLinkExport,
  missingRequiredColumn,
  duplicateColumn,
  unsupportedUnit,
  missingDeviceIdentity,
  unsupportedDateFormat,
  deviceClockChanged,
  tooManyRows,
  tooManyColumns,
  fieldTooLong,
  spanTooLong,
  noSupportedData,
  missingTimezone,
  invalidTimezone,
  timezoneMismatch,
  importInProgress,
  // Period comparison: the two periods share days, or one ends after today,
  // or starts too long ago.
  periodsOverlap,
  periodInFuture,
  periodTooOld,
  // Some records were not saved; the same file can be imported again.
  storageFailure,
  unexpected,
}

// Carries no response bodies, file names or health values.
class GlucoseDataException implements Exception {
  const GlucoseDataException(this.kind, {this.previousTimeZone, this.partial});

  factory GlucoseDataException.fromDio(DioException error) {
    final response = error.response;
    if (response == null) {
      return const GlucoseDataException(GlucoseDataErrorKind.network);
    }
    final status = response.statusCode;
    if (status == 401) {
      return const GlucoseDataException(GlucoseDataErrorKind.sessionExpired);
    }
    if (status == 404) {
      return const GlucoseDataException(GlucoseDataErrorKind.notAvailable);
    }
    final body = asJsonMap(response.data);
    String? code;
    String? previousZone;
    final errors = body['errors'];
    for (final entry in errors is List ? errors : const <Object>[]) {
      final map = asJsonMap(entry);
      final message = map['message'];
      if (message is! String) {
        continue;
      }
      if (map['field'] == 'carelinkCsv' || map['field'] == 'glucose') {
        code ??= message.trim();
      } else if (map['field'] == 'previousTimeZone') {
        previousZone = message.trim();
      }
    }
    final data = body['data'];
    return GlucoseDataException(
      _kindForCode(code) ?? GlucoseDataErrorKind.unexpected,
      previousTimeZone: previousZone,
      partial: data is Map
          ? CareLinkImportResult.fromJson(asJsonMap(data))
          : null,
    );
  }

  final GlucoseDataErrorKind kind;
  // TIMEZONE_MISMATCH: the zone of earlier imports of the same device.
  final String? previousTimeZone;
  // STORAGE_FAILURE: what was saved before the failure.
  final CareLinkImportResult? partial;

  @override
  String toString() => 'GlucoseDataException(${kind.name})';
}

GlucoseDataErrorKind? _kindForCode(String? code) => switch (code) {
  'INVALID_RANGE' => GlucoseDataErrorKind.invalidRange,
  'PERIODS_OVERLAP' => GlucoseDataErrorKind.periodsOverlap,
  'PERIOD_IN_FUTURE' => GlucoseDataErrorKind.periodInFuture,
  'PERIOD_TOO_OLD' => GlucoseDataErrorKind.periodTooOld,
  'MISSING_FILE' => GlucoseDataErrorKind.missingFile,
  'UNSUPPORTED_FILE_TYPE' => GlucoseDataErrorKind.unsupportedFileType,
  'FILE_TOO_LARGE' => GlucoseDataErrorKind.fileTooLarge,
  'EMPTY_FILE' => GlucoseDataErrorKind.emptyFile,
  'INVALID_ENCODING' => GlucoseDataErrorKind.invalidEncoding,
  'MALFORMED_CSV' => GlucoseDataErrorKind.malformedCsv,
  'NOT_A_CARELINK_EXPORT' => GlucoseDataErrorKind.notACareLinkExport,
  'MISSING_REQUIRED_COLUMN' => GlucoseDataErrorKind.missingRequiredColumn,
  'DUPLICATE_COLUMN' => GlucoseDataErrorKind.duplicateColumn,
  'UNSUPPORTED_UNIT' => GlucoseDataErrorKind.unsupportedUnit,
  'MISSING_DEVICE_IDENTITY' => GlucoseDataErrorKind.missingDeviceIdentity,
  'UNSUPPORTED_DATE_FORMAT' => GlucoseDataErrorKind.unsupportedDateFormat,
  'DEVICE_CLOCK_CHANGED' => GlucoseDataErrorKind.deviceClockChanged,
  'TOO_MANY_ROWS' => GlucoseDataErrorKind.tooManyRows,
  'TOO_MANY_COLUMNS' => GlucoseDataErrorKind.tooManyColumns,
  'FIELD_TOO_LONG' => GlucoseDataErrorKind.fieldTooLong,
  'SPAN_TOO_LONG' => GlucoseDataErrorKind.spanTooLong,
  'NO_SUPPORTED_DATA' => GlucoseDataErrorKind.noSupportedData,
  'MISSING_TIMEZONE' => GlucoseDataErrorKind.missingTimezone,
  'INVALID_TIMEZONE' => GlucoseDataErrorKind.invalidTimezone,
  'TIMEZONE_MISMATCH' => GlucoseDataErrorKind.timezoneMismatch,
  'IMPORT_IN_PROGRESS' => GlucoseDataErrorKind.importInProgress,
  'STORAGE_FAILURE' => GlucoseDataErrorKind.storageFailure,
  _ => null,
};
