import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
import '../../data/models/alert_response.dart';
import '../../data/models/update_alert_status_request.dart';
import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../providers/alerts_providers.dart';

enum AlertMutationResult { success, failure, noChange }

class AlertsState {
  const AlertsState({
    required this.alerts,
    this.mutatingAlertIds = const <String>{},
  });

  final List<AlertResponse> alerts;
  final Set<String> mutatingAlertIds;

  bool get isEmpty => alerts.isEmpty;

  bool isMutating(String alertId) => mutatingAlertIds.contains(alertId);

  AlertsState copyWith({
    List<AlertResponse>? alerts,
    Set<String>? mutatingAlertIds,
  }) {
    return AlertsState(
      alerts: alerts ?? this.alerts,
      mutatingAlertIds: mutatingAlertIds ?? this.mutatingAlertIds,
    );
  }
}

class AlertsController extends AsyncNotifier<AlertsState>
    implements SessionDataController {
  bool _getAlertsInFlight = false;
  int _mutationRevision = 0;

  @override
  Future<AlertsState> build() async {
    ref.keepAliveForSession();
    _getAlertsInFlight = true;
    try {
      return await _loadAlerts();
    } finally {
      _getAlertsInFlight = false;
    }
  }

  Future<void> retry() => refresh(showLoading: !state.hasValue);

  Future<void> refetch() => refresh();

  @override
  Future<void> refresh({bool showLoading = false}) async {
    final current = _currentState;
    if (_getAlertsInFlight || (current?.mutatingAlertIds.isNotEmpty ?? false)) {
      return;
    }

    if (showLoading || current == null) {
      state = const AsyncLoading();
    }

    _getAlertsInFlight = true;
    final revisionAtRequestStart = _mutationRevision;
    try {
      final refreshed = await _loadAlerts();
      if (revisionAtRequestStart == _mutationRevision) {
        state = AsyncData(refreshed);
      }
    } catch (error, stackTrace) {
      if (current == null) {
        state = AsyncError(error, stackTrace);
      }
    } finally {
      _getAlertsInFlight = false;
    }
  }

  Future<AlertMutationResult> markRead(String alertId) async {
    final current = _currentState;
    final alert = current?.alerts
        .where((candidate) => candidate.alertId == alertId)
        .firstOrNull;
    if (alert == null || alert.status != AlertStatus.unread) {
      return AlertMutationResult.noChange;
    }
    return _updateStatus(alertId, AlertStatusUpdate.read);
  }

  Future<AlertMutationResult> dismiss(String alertId) {
    final current = _currentState;
    if (current == null ||
        !current.alerts.any((alert) => alert.alertId == alertId)) {
      return Future.value(AlertMutationResult.noChange);
    }
    return _updateStatus(alertId, AlertStatusUpdate.dismissed);
  }

  Future<AlertMutationResult> _updateStatus(
    String alertId,
    AlertStatusUpdate status,
  ) async {
    final current = _currentState;
    if (current == null || current.isMutating(alertId)) {
      return AlertMutationResult.noChange;
    }

    _mutationRevision += 1;
    state = AsyncData(
      current.copyWith(
        mutatingAlertIds: {...current.mutatingAlertIds, alertId},
      ),
    );

    try {
      final updated = await ref
          .read(alertsRepositoryProvider)
          .updateAlertStatus(alertId, UpdateAlertStatusRequest(status: status));
      final latest = _currentState;
      if (latest == null) {
        return AlertMutationResult.failure;
      }

      final nextAlerts = status == AlertStatusUpdate.dismissed
          ? latest.alerts
                .where((alert) => alert.alertId != alertId)
                .toList(growable: false)
          : latest.alerts
                .map((alert) => alert.alertId == alertId ? updated : alert)
                .toList(growable: false);
      state = AsyncData(latest.copyWith(alerts: nextAlerts));
      ref.refreshSessionData(dashboardControllerProvider);
      return AlertMutationResult.success;
    } catch (_) {
      return AlertMutationResult.failure;
    } finally {
      final latest = _currentState;
      if (latest != null && latest.isMutating(alertId)) {
        state = AsyncData(
          latest.copyWith(
            mutatingAlertIds: {...latest.mutatingAlertIds}..remove(alertId),
          ),
        );
      }
    }
  }

  Future<AlertsState> _loadAlerts() async {
    final response = await ref.read(alertsRepositoryProvider).getAlerts();
    return AlertsState(alerts: response.alerts);
  }

  AlertsState? get _currentState => state.hasValue ? state.requireValue : null;
}
