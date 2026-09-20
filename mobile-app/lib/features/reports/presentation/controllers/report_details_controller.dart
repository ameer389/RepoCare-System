import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/datasources/reports_remote_datasource.dart';
import '../../data/models/get_medical_report_response.dart';
import '../../data/models/report_insight_response.dart';
import '../providers/reports_providers.dart';
import '../services/report_polling_scheduler.dart';

enum ReportInsightStatus { loading, available, unavailable, failure }

class ReportDetailsState {
  const ReportDetailsState({
    required this.report,
    required this.insightStatus,
    this.insight,
  });

  final GetMedicalReportResponse report;
  final ReportInsightStatus insightStatus;
  final ReportInsightResponse? insight;

  bool get isProcessing => report.status.toUpperCase() == 'PROCESSING';

  ReportDetailsState copyWith({
    GetMedicalReportResponse? report,
    ReportInsightStatus? insightStatus,
    ReportInsightResponse? insight,
    bool clearInsight = false,
  }) {
    return ReportDetailsState(
      report: report ?? this.report,
      insightStatus: insightStatus ?? this.insightStatus,
      insight: clearInsight ? null : insight ?? this.insight,
    );
  }
}

class ReportDetailsController extends AsyncNotifier<ReportDetailsState> {
  ReportDetailsController(this._reportId);

  final String _reportId;
  ReportPollingHandle? _pollingHandle;
  bool _reportRequestInFlight = false;
  bool _insightRequestInFlight = false;
  bool _disposed = false;

  @override
  Future<ReportDetailsState> build() async {
    ref.onDispose(() {
      _disposed = true;
      _stopPolling();
    });

    final report = await ref
        .read(reportsRepositoryProvider)
        .getReport(_reportId);
    _syncPolling(report);

    final details = ReportDetailsState(
      report: report,
      insightStatus: ReportInsightStatus.loading,
    );
    Future<void>(_loadInsight);
    return details;
  }

  Future<void> retry() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(() async {
      final report = await ref
          .read(reportsRepositoryProvider)
          .getReport(_reportId);
      _syncPolling(report);
      return ReportDetailsState(
        report: report,
        insightStatus: ReportInsightStatus.loading,
      );
    });
    if (state.hasValue) {
      Future<void>(_loadInsight);
    }
  }

  Future<void> refresh() async {
    final current = _currentState;
    if (current == null) {
      await retry();
      return;
    }

    await _loadReport();
    unawaited(_loadInsight());
  }

  Future<void> _loadReport() async {
    if (_reportRequestInFlight) {
      return;
    }

    _reportRequestInFlight = true;
    try {
      final report = await ref
          .read(reportsRepositoryProvider)
          .getReport(_reportId);
      final current = _currentState;
      if (current == null) {
        state = AsyncData(
          ReportDetailsState(
            report: report,
            insightStatus: ReportInsightStatus.loading,
          ),
        );
      } else {
        state = AsyncData(current.copyWith(report: report));
      }
      _syncPolling(report);

      if (report.status.toUpperCase() != 'PROCESSING') {
        unawaited(_loadInsight());
      }
    } finally {
      _reportRequestInFlight = false;
    }
  }

  Future<void> _loadInsight() async {
    if (_insightRequestInFlight) {
      return;
    }

    if (_disposed) {
      return;
    }

    final current = _currentState;
    if (current == null) {
      return;
    }

    _insightRequestInFlight = true;
    state = AsyncData(
      current.copyWith(
        insightStatus: ReportInsightStatus.loading,
        clearInsight: true,
      ),
    );

    try {
      final insight = await ref
          .read(reportsRepositoryProvider)
          .getReportInsight(_reportId);
      if (_disposed) {
        return;
      }
      final latest = _currentState;
      if (latest != null) {
        state = AsyncData(
          latest.copyWith(
            insightStatus: ReportInsightStatus.available,
            insight: insight,
          ),
        );
      }
    } on ReportInsightUnavailableException {
      _setInsightUnavailable();
    } catch (_) {
      if (_disposed) {
        return;
      }
      final latest = _currentState;
      if (latest != null) {
        state = AsyncData(
          latest.copyWith(
            insightStatus: ReportInsightStatus.failure,
            clearInsight: true,
          ),
        );
      }
    } finally {
      _insightRequestInFlight = false;
    }
  }

  void _setInsightUnavailable() {
    if (_disposed) {
      return;
    }

    final latest = _currentState;
    if (latest != null) {
      state = AsyncData(
        latest.copyWith(
          insightStatus: ReportInsightStatus.unavailable,
          clearInsight: true,
        ),
      );
    }
  }

  void _syncPolling(GetMedicalReportResponse report) {
    if (report.status.toUpperCase() != 'PROCESSING') {
      _stopPolling();
      return;
    }

    if (_pollingHandle != null) {
      return;
    }

    _pollingHandle = ref
        .read(reportPollingSchedulerProvider)
        .start(ref.read(reportPollingIntervalProvider), _loadReport);
  }

  void _stopPolling() {
    _pollingHandle?.cancel();
    _pollingHandle = null;
  }

  ReportDetailsState? get _currentState {
    if (_disposed) {
      return null;
    }

    if (!state.hasValue) {
      return null;
    }

    return state.requireValue;
  }
}
