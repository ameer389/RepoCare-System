import 'dart:async';

abstract interface class ReportPollingHandle {
  void cancel();
}

abstract interface class ReportPollingScheduler {
  ReportPollingHandle start(Duration interval, Future<void> Function() onTick);
}

class TimerReportPollingScheduler implements ReportPollingScheduler {
  const TimerReportPollingScheduler();

  @override
  ReportPollingHandle start(Duration interval, Future<void> Function() onTick) {
    final timer = Timer.periodic(interval, (_) {
      unawaited(onTick());
    });

    return _TimerReportPollingHandle(timer);
  }
}

class _TimerReportPollingHandle implements ReportPollingHandle {
  const _TimerReportPollingHandle(this._timer);

  final Timer _timer;

  @override
  void cancel() {
    _timer.cancel();
  }
}
