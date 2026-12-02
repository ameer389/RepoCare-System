import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/glucose_data_exception.dart';
import 'package:mobile/features/devices/data/models/glucose_data_models.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';

import '../glucose_data_fakes.dart';

// Synthetic JSON only.
void main() {
  group('CareLinkImportResult', () {
    test(
      'reads the safe counts and keeps insulin incomplete unless stated',
      () {
        final result = CareLinkImportResult.fromJson(importJson())!;
        expect(result.outcome, CareLinkImportOutcome.succeeded);
        expect(result.accepted, 8850);
        expect(result.unsupported, 120);
        expect(result.timeZone, 'Asia/Riyadh');
        expect(result.insulinComplete, isFalse);

        final missingFlag = Map<String, dynamic>.of(importJson())
          ..remove('insulinComplete');
        expect(
          CareLinkImportResult.fromJson(missingFlag)!.insulinComplete,
          isFalse,
        );
      },
    );

    test('an unknown result or missing totals is not a result', () {
      expect(
        CareLinkImportResult.fromJson({...importJson(), 'result': 'MAYBE'}),
        isNull,
      );
      expect(
        CareLinkImportResult.fromJson({...importJson(), 'totals': null}),
        isNull,
      );
    });
  });

  group('UnifiedGlucoseHistory', () {
    test(
      'keeps CGM readings, counts meter values separately and lists providers',
      () {
        final history = UnifiedGlucoseHistory.fromJson({
          'from': '2026-10-30T00:00:00Z',
          'to': '2026-10-31T00:00:00Z',
          'dataFrom': '2026-10-01T21:00:00Z',
          'dataTo': '2026-10-30T20:55:00Z',
          'readings': [
            {
              'recordedAt': '2026-10-30T10:00:00Z',
              'value': 120,
              'unit': 'mg/dL',
              'provider': 'CARELINK_CSV',
            },
            {
              'recordedAt': '2026-10-30T10:05:00Z',
              'value': 5.5,
              'unit': 'mmol/L',
              'provider': 'CARELINK_CSV',
            },
            {
              'recordedAt': '2026-10-30T10:10:00Z',
              'value': 125,
              'unit': 'mg/dL',
              'provider': 'NIGHTSCOUT',
            },
          ],
          'meterReadings': [
            {
              'recordedAt': '2026-10-30T07:00:00Z',
              'value': 118,
              'unit': 'mg/dL',
              'provider': 'CARELINK_CSV',
            },
          ],
          'uncertain': {'readings': 2, 'insulin': 1, 'carbs': 0},
        }, GlucosePeriod.hours24)!;

        // A reading in another unit is dropped, never converted by the app.
        expect(history.history.readings.map((r) => r.value), [120, 125]);
        expect(history.meterCount, 1);
        expect(history.uncertainCount, 3);
        expect(history.providers, {
          GlucoseDataProvider.carelinkCsv,
          GlucoseDataProvider.nightscout,
        });
        expect(history.dataTo, DateTime.utc(2026, 10, 30, 20, 55));
      },
    );
  });

  group('GlucoseDataException', () {
    DioException failure(int status, Map<String, dynamic> body) => DioException(
      requestOptions: RequestOptions(path: '/glucose/imports/carelink-csv'),
      response: Response(
        requestOptions: RequestOptions(path: '/glucose/imports/carelink-csv'),
        statusCode: status,
        data: body,
      ),
    );

    test('reads the contract code and the earlier time zone', () {
      final error = GlucoseDataException.fromDio(
        failure(409, {
          'success': false,
          'errors': [
            {'field': 'carelinkCsv', 'message': 'TIMEZONE_MISMATCH'},
            {'field': 'previousTimeZone', 'message': 'Asia/Riyadh'},
          ],
        }),
      );
      expect(error.kind, GlucoseDataErrorKind.timezoneMismatch);
      expect(error.previousTimeZone, 'Asia/Riyadh');
    });

    test('a storage failure keeps the partial counts', () {
      final error = GlucoseDataException.fromDio(
        failure(503, {
          'success': false,
          'data': importJson(result: 'PARTIAL_FAILURE', failed: 12),
          'errors': [
            {'field': 'carelinkCsv', 'message': 'STORAGE_FAILURE'},
          ],
        }),
      );
      expect(error.kind, GlucoseDataErrorKind.storageFailure);
      expect(error.partial?.failed, 12);
      expect(error.partial?.outcome, CareLinkImportOutcome.partialFailure);
    });

    test('404, 401, no response and unknown codes', () {
      expect(
        GlucoseDataException.fromDio(failure(404, {})).kind,
        GlucoseDataErrorKind.notAvailable,
      );
      expect(
        GlucoseDataException.fromDio(failure(401, {})).kind,
        GlucoseDataErrorKind.sessionExpired,
      );
      expect(
        GlucoseDataException.fromDio(
          DioException(requestOptions: RequestOptions(path: '/x')),
        ).kind,
        GlucoseDataErrorKind.network,
      );
      expect(
        GlucoseDataException.fromDio(
          failure(422, {
            'errors': [
              {'field': 'carelinkCsv', 'message': 'SOMETHING_NEW'},
            ],
          }),
        ).kind,
        GlucoseDataErrorKind.unexpected,
      );
    });
  });
}
