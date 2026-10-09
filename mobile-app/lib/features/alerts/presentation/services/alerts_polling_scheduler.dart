import 'dart:async';

abstract interface class AlertsPollingHandle {
  void cancel();
}

abstract interface class AlertsPollingScheduler {
  AlertsPollingHandle start(Duration interval, Future<void> Function() onTick);
}

class TimerAlertsPollingScheduler implements AlertsPollingScheduler {
  const TimerAlertsPollingScheduler();

  @override
  AlertsPollingHandle start(Duration interval, Future<void> Function() onTick) {
    final timer = Timer.periodic(interval, (_) {
      unawaited(onTick());
    });
    return _TimerAlertsPollingHandle(timer);
  }
}

class _TimerAlertsPollingHandle implements AlertsPollingHandle {
  const _TimerAlertsPollingHandle(this._timer);

  final Timer _timer;

  @override
  void cancel() => _timer.cancel();
}
