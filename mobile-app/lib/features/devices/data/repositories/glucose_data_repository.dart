import 'dart:typed_data';

import '../datasources/glucose_data_remote_datasource.dart';
import '../models/glucose_analytics_models.dart';
import '../models/glucose_comparison_models.dart';
import '../models/glucose_data_models.dart';
import '../models/glucose_models.dart';

// Source-aware glucose data for Glucose Insights (every provider together).
class GlucoseDataRepository {
  const GlucoseDataRepository(this._remoteDatasource);

  final GlucoseDataRemoteDatasource _remoteDatasource;

  Future<GlucoseSourcesData> getSources() => _remoteDatasource.getSources();

  Future<UnifiedGlucoseHistory> getHistory({
    required DateTime from,
    required DateTime to,
    required GlucosePeriod period,
  }) => _remoteDatasource.getHistory(from: from, to: to, period: period);

  Future<GlucoseAnalytics> getAnalytics({
    required int days,
    required String timeZone,
    String source = 'AUTO',
  }) => _remoteDatasource.getAnalytics(
    days: days,
    timeZone: timeZone,
    source: source,
  );

  Future<GlucoseComparison> getComparison(GlucoseComparisonRequest request) =>
      _remoteDatasource.getComparison(request);

  Future<CareLinkImportResult> importCareLinkCsv({
    required Uint8List bytes,
    required String timeZone,
    bool confirmTimeZoneChange = false,
    void Function(double progress)? onSendProgress,
  }) => _remoteDatasource.importCareLinkCsv(
    bytes: bytes,
    timeZone: timeZone,
    confirmTimeZoneChange: confirmTimeZoneChange,
    onSendProgress: onSendProgress,
  );
}
