import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show KeepAliveLink;

import '../../../../core/cache/session_cache.dart';
import '../../../alerts/presentation/providers/alerts_providers.dart';
import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../../../dashboard/presentation/providers/dashboard_report_details_provider.dart';
import '../../data/datasources/reports_remote_datasource.dart';
import '../../data/models/get_medical_report_response.dart';
import '../../data/models/report_insight_response.dart';
import '../providers/reports_providers.dart';
import '../services/report_polling_scheduler.dart';

enum ReportInsightStatus { loading, available, unavailable, failure }

enum ReportActionResult { success, failure }

class ReportDetailsState {
  const ReportDetailsState({
    required this.report,
    required this.insightStatus,
    this.insight,
    this.isRetrying = false,
    this.isDeleting = false,
  });

  final GetMedicalReportResponse report;
  final ReportInsightStatus insightStatus;
  final ReportInsightResponse? insight;
  final bool isRetrying;
  final bool isDeleting;

  bool get isProcessing => report.status.toUpperCase() == 'PROCESSING';

  ReportDetailsState copyWith({
    GetMedicalReportResponse? report,
    ReportInsightStatus? insightStatus,
    ReportInsightResponse? insight,
    bool? isRetrying,
    bool? isDeleting,
    bool clearInsight = false,
  }) {
    return ReportDetailsState(
      report: report ?? this.report,
      insightStatus: insightStatus ?? this.insightStatus,
      insight: clearInsight ? null : insight ?? this.insight,
      isRetrying: isRetrying ?? this.isRetrying,
      isDeleting: isDeleting ?? this.isDeleting,
    );
  }
}

class ReportDetailsController extends AsyncNotifier<ReportDetailsState> {
  ReportDetailsController(this._reportId);

  final String _reportId;
  ReportPollingHandle? _pollingHandle;
  bool _reportRequestInFlight = false;
  bool _insightRequestInFlight = false;
  bool _retryRequestInFlight = false;
  bool _deleteRequestInFlight = false;
  bool _terminalFreshnessInvalidated = false;
  bool _disposed = false;

  /// Whether a screen shows this report. Polling runs only while one does:
  /// the cached state stays, but nothing is fetched in the background.
  bool _listening = true;

  /// Set once the report is deleted: its details are never cached again.
  bool _deleted = false;
  KeepAliveLink? _cache;

  @override
  Future<ReportDetailsState> build() async {
    // A rebuild (e.g. Riverpod's automatic retry after a failed load) reuses
    // this notifier and runs the previous onDispose first; without this reset
    // every later state update, including the insight load, was skipped.
    _disposed = false;
    _listening = true;
    _cache = _deleted ? null : ref.cacheFor(screenCacheDuration);
    ref.onCancel(() {
      _listening = false;
      _stopPolling();
    });
    ref.onResume(() {
      _listening = true;
      // Ref cannot be used inside a life-cycle callback: resume right after.
      scheduleMicrotask(() {
        final current = _currentState;
        if (_listening && current != null) _syncPolling(current.report);
      });
    });
    ref.onDispose(() {
      _disposed = true;
      _stopPolling();
    });

    final report = await ref
        .read(reportsRepositoryProvider)
        .getReport(_reportId);
    _syncPolling(report);
    _invalidateForTerminalReport(report);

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
      _invalidateForTerminalReport(report);
      return ReportDetailsState(
        report: report,
        insightStatus: ReportInsightStatus.loading,
      );
    });
    if (state.hasValue) {
      Future<void>(_loadInsight);
    }
  }

  /// Reloads in the background: the report and its insight stay on screen
  /// while loading, and a failure keeps them (no error screen).
  Future<void> refresh() async {
    final current = _currentState;
    if (current == null) {
      await retry();
      return;
    }

    try {
      await _loadReport(keepInsight: true);
    } catch (_) {
      return;
    }
    unawaited(_loadInsight(keepCurrent: true));
  }

  Future<ReportActionResult> retryProcessing() async {
    final current = _currentState;
    if (current == null ||
        current.report.status.toUpperCase() != 'FAILED' ||
        _retryRequestInFlight) {
      return ReportActionResult.failure;
    }

    _retryRequestInFlight = true;
    state = AsyncData(current.copyWith(isRetrying: true));

    try {
      final retryResponse = await ref
          .read(reportsRepositoryProvider)
          .retryReport(_reportId);
      if (_disposed) {
        return ReportActionResult.failure;
      }

      final latest = _currentState;
      if (latest != null) {
        final processingReport = latest.report.copyWith(
          status: retryResponse.status,
          processedAt: null,
          biomarkers: const [],
          clearProcessedAt: true,
        );
        state = AsyncData(
          latest.copyWith(
            report: processingReport,
            insightStatus: ReportInsightStatus.loading,
            isRetrying: false,
            clearInsight: true,
          ),
        );
        _syncPolling(processingReport);
      }
      _terminalFreshnessInvalidated = false;
      _refreshSessionDependents();
      unawaited(_loadReport());
      return ReportActionResult.success;
    } catch (_) {
      if (!_disposed) {
        final latest = _currentState;
        if (latest != null) {
          state = AsyncData(latest.copyWith(isRetrying: false));
        }
      }
      return ReportActionResult.failure;
    } finally {
      _retryRequestInFlight = false;
    }
  }

  Future<ReportActionResult> deleteReport() async {
    final current = _currentState;
    if (current == null || _deleteRequestInFlight) {
      return ReportActionResult.failure;
    }

    _deleteRequestInFlight = true;
    state = AsyncData(current.copyWith(isDeleting: true));

    try {
      await ref.read(reportsRepositoryProvider).deleteReport(_reportId);
      _dropCache();
      _stopPolling();
      _invalidateReportDependents();
      return ReportActionResult.success;
    } on DioException catch (error) {
      if (error.response?.statusCode == 404) {
        _dropCache();
        _stopPolling();
        _invalidateReportDependents();
        return ReportActionResult.success;
      }
      _restoreDeleteState();
      return ReportActionResult.failure;
    } catch (_) {
      _restoreDeleteState();
      return ReportActionResult.failure;
    } finally {
      _deleteRequestInFlight = false;
    }
  }

  Future<void> _loadReport({bool keepInsight = false}) async {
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
      _invalidateForTerminalReport(report);

      if (report.status.toUpperCase() != 'PROCESSING') {
        unawaited(_loadInsight(keepCurrent: keepInsight));
      }
    } finally {
      _reportRequestInFlight = false;
    }
  }

  /// [keepCurrent]: a background refresh; an insight already shown stays
  /// on screen while loading and when the request fails.
  Future<void> _loadInsight({bool keepCurrent = false}) async {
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

    final keep =
        keepCurrent &&
        (current.insightStatus == ReportInsightStatus.available ||
            current.insightStatus == ReportInsightStatus.unavailable);
    _insightRequestInFlight = true;
    if (!keep) {
      state = AsyncData(
        current.copyWith(
          insightStatus: ReportInsightStatus.loading,
          clearInsight: true,
        ),
      );
    }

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
      if (_disposed || keep) {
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
    if (!_listening || report.status.toUpperCase() != 'PROCESSING') {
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

  void _invalidateForTerminalReport(GetMedicalReportResponse report) {
    final status = report.status.toUpperCase();
    final isTerminal =
        status == 'COMPLETED' || status == 'FAILED' || status == 'UNSUPPORTED';
    if (!isTerminal || _terminalFreshnessInvalidated) {
      return;
    }

    _terminalFreshnessInvalidated = true;
    _invalidateReportDependents();
  }

  // Screens built from this report's results load them again.
  void _invalidateReportDependents() {
    _refreshSessionDependents();
    ref.invalidate(dashboardReportBiomarkersProvider(_reportId));
  }

  // In place: the cached list, alerts and dashboard stay on screen.
  void _refreshSessionDependents() {
    ref.refreshSessionData(reportsControllerProvider);
    ref.refreshSessionData(alertsControllerProvider);
    ref.refreshSessionData(dashboardControllerProvider);
  }

  // A deleted report: dropped as soon as its screen closes.
  void _dropCache() {
    _deleted = true;
    _cache?.close();
    _cache = null;
  }

  void _stopPolling() {
    _pollingHandle?.cancel();
    _pollingHandle = null;
  }

  void _restoreDeleteState() {
    if (_disposed) {
      return;
    }

    final latest = _currentState;
    if (latest != null) {
      state = AsyncData(latest.copyWith(isDeleting: false));
    }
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
