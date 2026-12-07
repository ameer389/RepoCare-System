import '../../../../l10n/app_localizations.dart';
import '../../data/glucose_data_exception.dart';

String careLinkErrorMessage(GlucoseDataErrorKind kind, AppLocalizations l10n) {
  return switch (kind) {
    GlucoseDataErrorKind.notAvailable => l10n.careLinkErrorNotAvailable,
    GlucoseDataErrorKind.sessionExpired => l10n.careLinkErrorSession,
    GlucoseDataErrorKind.network => l10n.careLinkErrorNetwork,
    GlucoseDataErrorKind.missingFile ||
    GlucoseDataErrorKind.unsupportedFileType =>
      l10n.careLinkErrorUnsupportedFile,
    GlucoseDataErrorKind.fileTooLarge => l10n.careLinkErrorTooLarge,
    GlucoseDataErrorKind.emptyFile => l10n.careLinkErrorEmpty,
    GlucoseDataErrorKind.invalidEncoding => l10n.careLinkErrorEncoding,
    GlucoseDataErrorKind.malformedCsv ||
    GlucoseDataErrorKind.notACareLinkExport ||
    GlucoseDataErrorKind.missingRequiredColumn ||
    GlucoseDataErrorKind.duplicateColumn ||
    GlucoseDataErrorKind.missingDeviceIdentity ||
    GlucoseDataErrorKind.tooManyColumns ||
    GlucoseDataErrorKind.fieldTooLong => l10n.careLinkErrorNotCareLink,
    GlucoseDataErrorKind.unsupportedUnit => l10n.careLinkErrorUnit,
    GlucoseDataErrorKind.unsupportedDateFormat => l10n.careLinkErrorDateFormat,
    GlucoseDataErrorKind.deviceClockChanged => l10n.careLinkErrorClockChanged,
    GlucoseDataErrorKind.tooManyRows ||
    GlucoseDataErrorKind.spanTooLong => l10n.careLinkErrorTooLong,
    GlucoseDataErrorKind.noSupportedData => l10n.careLinkErrorNoData,
    GlucoseDataErrorKind.missingTimezone ||
    GlucoseDataErrorKind.invalidTimezone ||
    // A mismatch is handled by a confirmation dialog; this is the fallback.
    GlucoseDataErrorKind.timezoneMismatch => l10n.careLinkErrorTimeZone,
    GlucoseDataErrorKind.importInProgress => l10n.careLinkErrorInProgress,
    GlucoseDataErrorKind.storageFailure => l10n.careLinkResultPartial,
    GlucoseDataErrorKind.invalidRange ||
    // Comparison codes never come from an import.
    GlucoseDataErrorKind.periodsOverlap ||
    GlucoseDataErrorKind.periodInFuture ||
    GlucoseDataErrorKind.periodTooOld ||
    GlucoseDataErrorKind.unexpected => l10n.careLinkErrorUnexpected,
  };
}
