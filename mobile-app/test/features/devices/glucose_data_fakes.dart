import 'dart:async';
import 'dart:typed_data';

import 'package:mobile/features/devices/data/glucose_data_exception.dart';
import 'package:mobile/features/devices/data/models/glucose_analytics_models.dart';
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
    this.analyticsJson,
    this.analyticsError,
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
  // Analytics response (`data` of the envelope); null: an empty period.
  Map<String, dynamic>? Function(int days, String timeZone)? analyticsJson;
  GlucoseDataException? analyticsError;

  final List<String> calls = [];
  final List<(DateTime, DateTime)> windows = [];
  final List<(int, String, bool)> imports = [];

  @override
  Future<GlucoseSourcesData> getSources() async {
    calls.add('sources');
    return GlucoseSourcesData.fromJson(sourcesJson);
  }

  @override
  Future<GlucoseAnalytics> getAnalytics({
    required int days,
    required String timeZone,
    String source = 'AUTO',
  }) async {
    calls.add(
      source == 'AUTO'
          ? 'analytics:$days:$timeZone'
          : 'analytics:$days:$timeZone:$source',
    );
    final error = analyticsError;
    if (error != null) {
      throw error;
    }
    final json =
        analyticsJson?.call(days, timeZone) ??
        syntheticAnalyticsJson(days: days, timeZone: timeZone);
    return GlucoseAnalytics.fromJson(json)!;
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

// A synthetic /glucose/analytics `data` object. Without [readings] it is an
// empty (NO_DATA) period.
Map<String, dynamic> syntheticAnalyticsJson({
  int days = 14,
  String timeZone = 'Asia/Riyadh',
  int readings = 0,
  String sufficiency = 'NO_DATA',
  String provider = 'CARELINK_CSV',
  String kind = 'IMPORT',
  bool live = false,
  String reason = 'SINGLE_SOURCE',
  bool partial = false,
  double? gmi,
  String patternStatus = 'INSUFFICIENT_EVIDENCE',
  List<Map<String, dynamic>> findings = const [],
  Map<String, dynamic>? comparison,
  List<Map<String, dynamic>> treatmentSources = const [],
  String? treatmentsUnavailable,
  int meter = 0,
  List<Map<String, dynamic>> excluded = const [],
}) {
  final any = readings > 0;
  return {
    'methodologyVersion': 'glucose-analytics-1',
    'period': {
      'startDate': '2026-11-01',
      'endDate': '2026-11-14',
      'days': days,
      'timeZone': timeZone,
      'partial': partial,
    },
    'source': {
      'provider': any ? provider : null,
      'kind': any ? kind : null,
      'live': live,
      'reason': any ? reason : 'NO_SOURCE',
      'lastSuccessAt': any ? '2026-11-15T10:00:00Z' : null,
      'excluded': excluded,
    },
    'sufficiency': {
      'status': any ? sufficiency : 'NO_DATA',
      'reasons': any && sufficiency != 'REPRESENTATIVE'
          ? ['PERIOD_TOO_SHORT']
          : <String>[],
    },
    'metrics': {
      'readings': readings,
      'firstReadingAt': any ? '2026-11-01T00:00:00Z' : null,
      'lastReadingAt': any ? '2026-11-14T20:55:00Z' : null,
      'meanMgDl': any ? 154.4 : null,
      'sdMgDl': any ? 50.2 : null,
      'cvPercent': any ? 32.51 : null,
      'gmiPercent': gmi,
      'tirPercent': any ? 64.26 : null,
      'tbrPercent': any ? 2.5 : null,
      'tarPercent': any ? 33.24 : null,
      'ranges': [
        for (final (band, pct) in [
          ('VERY_LOW', 0.5),
          ('LOW', 2.0),
          ('IN_RANGE', 64.26),
          ('HIGH', 28.0),
          ('VERY_HIGH', 5.24),
        ])
          {
            'band': band,
            'readings': any ? 10 : 0,
            'samplePercent': any ? pct : 0.0,
          },
      ],
      'coverage': {'percent': any ? 96.5 : 0.0, 'gapCount': any ? 2 : 0},
    },
    'days': [
      {
        'date': '2026-11-01',
        'status': 'COMPLETE',
        'readings': any ? 288 : 0,
        'meanMgDl': any ? 150.0 : null,
        'tirPercent': any ? 70.0 : 0.0,
        'coveragePercent': any ? 100.0 : 0.0,
      },
    ],
    'hours': [
      for (var h = 0; h < 24; h++)
        {
          'hour': h,
          'readings': any ? 12 : 0,
          'medianMgDl': any ? 140.0 : null,
          'tirPercent': any ? 70.0 : 0.0,
        },
    ],
    'patterns': {'status': patternStatus, 'findings': findings},
    'comparison': comparison ?? {'status': 'NO_PRIOR_DATA', 'deltas': null},
    'treatments': {
      'insulinComplete': false,
      'sources': treatmentSources,
      'combinedUnavailableReason': treatmentsUnavailable,
    },
    'meter': {'readings': meter},
  };
}
