import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
import '../../data/models/get_medical_reports_response.dart';
import '../providers/reports_providers.dart';

class ReportsState {
  const ReportsState({required this.reports});

  final List<MedicalReportSummary> reports;

  bool get isEmpty => reports.isEmpty;
}

class ReportsController extends AsyncNotifier<ReportsState>
    implements SessionDataController {
  bool _refreshInFlight = false;

  @override
  Future<ReportsState> build() async {
    ref.keepAliveForSession();
    _refreshInFlight = true;
    try {
      return await _loadReports();
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<void> retry() => refresh(showLoading: !state.hasValue);

  Future<void> refetch() => refresh();

  @override
  Future<void> refresh({bool showLoading = false}) async {
    if (_refreshInFlight) {
      return;
    }

    final current = state.asData?.value;
    if (showLoading || current == null) {
      state = const AsyncLoading();
    }

    _refreshInFlight = true;
    try {
      state = AsyncData(await _loadReports());
    } catch (error, stackTrace) {
      if (current == null) {
        state = AsyncError(error, stackTrace);
      }
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<ReportsState> _loadReports() async {
    final response = await ref.read(reportsRepositoryProvider).getReports();
    return ReportsState(reports: response.reports);
  }
}
