import 'dart:async';
import 'dart:typed_data';

import 'package:mobile/features/devices/data/glucose_data_exception.dart';
import 'package:mobile/features/devices/data/models/glucose_data_models.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';
import 'package:mobile/features/devices/data/repositories/glucose_data_repository.dart';
import 'package:mobile/features/devices/presentation/controllers/carelink_import_controller.dart';

// In-memory source-aware glucose backend for widget and controller tests.
// Synthetic data only. Records every call (never file contents).
class FakeGlucoseDataRepository implements GlucoseDataRepository {
  FakeGlucoseDataRepository({
    this.sourcesJson = const {'sources': <Object>[]},
    this.readings = const [],
    this.dataFrom,
    this.dataTo,
    this.meterCount = 0,
    this.historyError,
    this.importResults = const [],
    this.importCompleter,
  });

  Map<String, dynamic> sourcesJson;
  // Synthetic CGM readings: (time, mg/dL, provider).
  List<(DateTime, double, String)> readings;
  DateTime? dataFrom;
  DateTime? dataTo;
  int meterCount;
  GlucoseDataException? historyError;
  // One entry per import call: a result JSON map or a GlucoseDataException.
  List<Object> importResults;
  Completer<void>? importCompleter;

  final List<String> calls = [];
  final List<(DateTime, DateTime)> windows = [];
  final List<(int, String, bool)> imports = [];

  @override
  Future<GlucoseSourcesData> getSources() async {
    calls.add('sources');
    return GlucoseSourcesData.fromJson(sourcesJson);
  }

  @override
  Future<UnifiedGlucoseHistory> getHistory({
    required DateTime from,
    required DateTime to,
    required GlucosePeriod period,
  }) async {
    calls.add('history:${period.apiValue}');
    windows.add((from, to));
    final error = historyError;
    if (error != null) {
      throw error;
    }
    final inWindow = readings
        .where((r) => !r.$1.isBefore(from) && r.$1.isBefore(to))
        .map(
          (r) => {
            'recordedAt': r.$1.toUtc().toIso8601String(),
            'value': r.$2,
            'unit': 'mg/dL',
            'provider': r.$3,
          },
        )
        .toList();
    return UnifiedGlucoseHistory.fromJson({
      'from': from.toUtc().toIso8601String(),
      'to': to.toUtc().toIso8601String(),
      'dataFrom': dataFrom?.toUtc().toIso8601String(),
      'dataTo': dataTo?.toUtc().toIso8601String(),
      'readings': inWindow,
      'meterReadings': List.generate(
        meterCount,
        (_) => const <String, Object>{},
      ),
      'treatments': const <Object>[],
      'uncertain': const {'readings': 0, 'insulin': 0, 'carbs': 0},
    }, period)!;
  }

  @override
  Future<CareLinkImportResult> importCareLinkCsv({
    required Uint8List bytes,
    required String timeZone,
    bool confirmTimeZoneChange = false,
    void Function(double progress)? onSendProgress,
  }) async {
    calls.add('import');
    imports.add((bytes.length, timeZone, confirmTimeZoneChange));
    onSendProgress?.call(0.5);
    onSendProgress?.call(1);
    await importCompleter?.future;
    final next = importResults.isEmpty
        ? importJson()
        : importResults[(imports.length - 1).clamp(
            0,
            importResults.length - 1,
          )];
    if (next is GlucoseDataException) {
      throw next;
    }
    return CareLinkImportResult.fromJson(next as Map<String, dynamic>)!;
  }
}

Map<String, dynamic> importJson({
  String result = 'SUCCEEDED',
  int accepted = 8850,
  int duplicate = 0,
  int failed = 0,
}) => {
  'result': result,
  'timeZone': 'Asia/Riyadh',
  'importedAt': '2026-12-01T10:00:00Z',
  'observedFrom': '2026-10-01T21:00:00Z',
  'observedTo': '2026-10-30T20:55:00Z',
  'sources': const [
    {
      'provider': 'CARELINK_CSV',
      'sourceId': 'd000',
      'deviceModel': 'Synthetic',
    },
  ],
  'totals': {
    'accepted': accepted,
    'updated': 0,
    'duplicate': duplicate,
    'rejected': 0,
    'unsupported': 120,
    'uncertain': 0,
    'failed': failed,
  },
  'records': const <String, Object>{},
  'rows': const <String, Object>{},
  'warnings': const {'INSULIN_TOTALS_INCOMPLETE': 1},
  'insulinComplete': false,
};

Map<String, dynamic> csvSourceJson({
  String from = '2026-10-01T21:00:00Z',
  String to = '2026-10-30T20:55:00Z',
}) => {
  'provider': 'CARELINK_CSV',
  'sourceId': 'd000',
  'kind': 'IMPORT',
  'timeZone': 'Asia/Riyadh',
  'readings': {
    'coverageFrom': from,
    'coverageTo': to,
    'lastSuccessAt': '2026-12-01T10:00:00Z',
  },
  'treatments': const <String, Object>{},
};

class FakeCareLinkFilePicker implements CareLinkFilePicker {
  FakeCareLinkFilePicker(this.file);

  PickedCareLinkFile? file;
  int picks = 0;

  @override
  Future<PickedCareLinkFile?> pickCsv() async {
    picks++;
    return file;
  }
}

// Synthetic file content (not a real export).
PickedCareLinkFile syntheticCsv({String name = 'export.csv', int size = 64}) =>
    PickedCareLinkFile(name: name, bytes: Uint8List(size));
