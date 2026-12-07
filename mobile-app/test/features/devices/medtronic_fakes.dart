import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/devices/data/medtronic_exception.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';
import 'package:mobile/features/devices/data/repositories/medtronic_repository.dart';
import 'package:mobile/features/devices/presentation/providers/medtronic_providers.dart';

// Test-only fixtures. Values are synthetic and exist only in tests.

// Fixed "now" for deterministic ages and chart axes.
final medtronicTestNow = DateTime.utc(2026, 11, 22, 12);

class FakeUser extends Fake implements User {
  FakeUser(this.uid);

  @override
  final String uid;
}

// In-memory Medtronic backend. Records every call.
class FakeMedtronicRepository implements MedtronicRepository {
  FakeMedtronicRepository({
    MedtronicStatus? status,
    this.statusError,
    this.latest,
    this.latestError,
    Map<GlucosePeriod, GlucoseHistory>? history,
    Set<GlucosePeriod>? failingHistory,
    this.syncResult = const MedtronicSyncResult(result: 'NO_NEW_DATA'),
    this.syncError,
  }) : status = status ?? notConnected,
       history = history ?? {},
       failingHistory = failingHistory ?? {};

  static const notConnected = MedtronicStatus(
    status: MedtronicConnectionStatus.notConnected,
  );

  MedtronicStatus status;
  Object? statusError;
  // Holds a status request open until completed (account-switch races).
  Completer<void>? statusGate;
  LatestGlucose? latest;
  Object? latestError;
  Map<GlucosePeriod, GlucoseHistory> history;
  Set<GlucosePeriod> failingHistory;
  // Holds a history request open until completed (period switching races).
  final Map<GlucosePeriod, Completer<void>> historyGates = {};

  MedtronicAuthorization authorization = MedtronicAuthorization(
    url: Uri.parse('https://carelink-login.minimed.eu/authorize?state=s'),
  );
  Object? connectError;
  Completer<void>? connectGate;
  Object? disconnectError;
  MedtronicSyncResult syncResult;
  Object? syncError;
  Completer<void>? syncGate;

  final List<String> calls = [];
  // The account each call was made for, in the same order as [calls].
  final List<String> callUids = [];
  final List<String> usernames = [];

  @override
  Future<MedtronicStatus> getStatus(String uid) async {
    callUids.add(uid);
    calls.add('status');
    await statusGate?.future;
    if (statusError case final error?) {
      throw error;
    }
    return status;
  }

  @override
  Future<MedtronicAuthorization> connect(
    String uid,
    String careLinkUsername,
  ) async {
    callUids.add(uid);
    calls.add('connect');
    usernames.add(careLinkUsername);
    await connectGate?.future;
    if (connectError case final error?) {
      throw error;
    }
    return authorization;
  }

  @override
  Future<MedtronicStatus> disconnect(String uid) async {
    callUids.add(uid);
    calls.add('disconnect');
    if (disconnectError case final error?) {
      throw error;
    }
    status = MedtronicStatus(
      status: MedtronicConnectionStatus.disconnected,
      connectedAt: status.connectedAt,
      disconnectedAt: medtronicTestNow,
      lastSyncAt: status.lastSyncAt,
    );
    return status;
  }

  @override
  Future<MedtronicSyncResult> sync(String uid) async {
    callUids.add(uid);
    calls.add('sync');
    await syncGate?.future;
    if (syncError case final error?) {
      throw error;
    }
    return syncResult;
  }

  @override
  Future<LatestGlucose> getLatestGlucose(String uid) async {
    callUids.add(uid);
    calls.add('latest');
    if (latestError case final error?) {
      throw error;
    }
    return latest ?? const LatestGlucose(stale: true);
  }

  @override
  Future<GlucoseHistory> getGlucoseHistory(
    String uid,
    GlucosePeriod period,
  ) async {
    callUids.add(uid);
    calls.add('history:${period.apiValue}');
    await historyGates[period]?.future;
    if (failingHistory.contains(period)) {
      throw const MedtronicException(MedtronicErrorKind.network);
    }
    return history[period] ?? emptyHistory(period);
  }
}

MedtronicStatus medtronicConnectedStatus({
  DateTime? lastSyncAt,
  String? lastSyncResult,
}) {
  return MedtronicStatus(
    status: MedtronicConnectionStatus.connected,
    connectedAt: medtronicTestNow.subtract(const Duration(days: 3)),
    lastSyncAt:
        lastSyncAt ?? medtronicTestNow.subtract(const Duration(minutes: 4)),
    lastSyncResult: lastSyncResult ?? 'SUCCESS',
  );
}

// Just connected: nothing synced yet. With [automatic] the backend scheduler will
// do the first sync on its own.
MedtronicStatus awaitingFirstSyncStatus({bool automatic = true}) {
  return MedtronicStatus(
    status: MedtronicConnectionStatus.connected,
    connectedAt: medtronicTestNow.subtract(const Duration(minutes: 1)),
    automaticSync: automatic,
  );
}

const needsReauthStatus = MedtronicStatus(
  status: MedtronicConnectionStatus.needsReauth,
  statusReason: 'REFRESH_FAILED',
);

const disconnectedStatus = MedtronicStatus(
  status: MedtronicConnectionStatus.disconnected,
);

LatestGlucose latestReading({
  double value = 128,
  int minutesAgo = 4,
  GlucoseTrend? trend,
  bool stale = false,
}) {
  return LatestGlucose(
    reading: GlucoseReading(
      recordedAt: medtronicTestNow.subtract(Duration(minutes: minutesAgo)),
      value: value,
      trend: trend,
    ),
    stale: stale,
    ageMinutes: minutesAgo,
    lastSyncAt: medtronicTestNow.subtract(const Duration(minutes: 2)),
  );
}

GlucoseHistory emptyHistory(GlucosePeriod period) {
  return GlucoseHistory(
    period: period,
    from: medtronicTestNow.subtract(period.duration),
    to: medtronicTestNow,
    readings: const [],
    statistics: GlucoseStatistics.empty,
  );
}

// Readings every 5 minutes at [minutesAgo] offsets with the given values.
GlucoseHistory historyWith(
  GlucosePeriod period,
  List<(int minutesAgo, double value)> points, {
  GlucoseStatistics? statistics,
}) {
  final readings = [
    for (final (minutesAgo, value) in points)
      GlucoseReading(
        recordedAt: medtronicTestNow.subtract(Duration(minutes: minutesAgo)),
        value: value,
      ),
  ]..sort((a, b) => a.recordedAt.compareTo(b.recordedAt));
  return GlucoseHistory(
    period: period,
    from: medtronicTestNow.subtract(period.duration),
    to: medtronicTestNow,
    readings: readings,
    statistics:
        statistics ??
        GlucoseStatistics(
          count: readings.length,
          min: 92,
          max: 214,
          average: 141.5,
          belowRangePercent: 0,
          inRangePercent: 75,
          aboveRangePercent: 25,
          coveragePercent: 31.3,
        ),
  );
}

// Signed-in user stream that tests can switch or sign out. Single
// subscription, so events added before Riverpod listens are buffered.
class FakeAuth {
  FakeAuth([String? uid = 'user-a']) {
    _controller.add(uid == null ? null : FakeUser(uid));
  }

  final _controller = StreamController<User?>();

  Stream<User?> get stream => _controller.stream;

  void signIn(String uid) => _controller.add(FakeUser(uid));

  void signOut() => _controller.add(null);

  Future<void> dispose() => _controller.close();
}

// Provider overrides for any widget/controller test that renders Medtronic.
List<Override> medtronicOverrides(
  MedtronicRepository repository, {
  Stream<User?>? auth,
  Future<bool> Function(Uri)? launcher,
  DateTime Function()? clock,
}) {
  return [
    medtronicRepositoryProvider.overrideWith((ref) => repository),
    authStateChangesProvider.overrideWith(
      (ref) => auth ?? Stream<User?>.value(FakeUser('user-a')),
    ),
    medtronicClockProvider.overrideWith(
      (ref) => clock ?? () => medtronicTestNow,
    ),
    medtronicBrowserLauncherProvider.overrideWith(
      (ref) => launcher ?? (_) async => true,
    ),
  ];
}
