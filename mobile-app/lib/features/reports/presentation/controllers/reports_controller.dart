import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/get_medical_reports_response.dart';
import '../providers/reports_providers.dart';

class ReportsState {
  const ReportsState({required this.reports});

  final List<MedicalReportSummary> reports;

  bool get isEmpty => reports.isEmpty;
}

class ReportsController extends AsyncNotifier<ReportsState> {
  @override
  Future<ReportsState> build() {
    return _loadReports();
  }

  Future<void> retry() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(_loadReports);
  }

  Future<void> refetch() {
    return retry();
  }

  Future<ReportsState> _loadReports() async {
    final response = await ref.read(reportsRepositoryProvider).getReports();
    return ReportsState(reports: response.reports);
  }
}
