import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/cache/session_cache.dart';
import 'package:mobile/core/cache/user_data_reset.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/controllers/reports_controller.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';

void main() {
  // testWidgets for its fake clock: the 30-minute timers elapse instantly.
  group('cacheFor', () {
    testWidgets('keeps the state after the screen closes until the duration '
        'passes without a listener, then disposes it', (tester) async {
      var builds = 0;
      var disposals = 0;
      final provider = FutureProvider.autoDispose<int>((ref) async {
        ref.cacheFor(const Duration(minutes: 30));
        ref.onDispose(() => disposals++);
        return ++builds;
      });
      final container = ProviderContainer();
      addTearDown(container.dispose);

      final screen = container.listen(provider, (_, _) {});
      await tester.pump();
      expect(container.read(provider).value, 1);
      screen.close();

      await tester.pump(const Duration(minutes: 29));
      expect(container.exists(provider), isTrue);

      // Reopened within the window: the same data, no new load, and the
      // countdown starts again when it closes.
      final again = container.listen(provider, (_, _) {});
      expect(container.read(provider).value, 1);
      expect(builds, 1);
      await tester.pump(const Duration(hours: 1));
      expect(container.exists(provider), isTrue);
      again.close();

      await tester.pump(const Duration(minutes: 29));
      expect(container.exists(provider), isTrue);
      expect(disposals, 0);

      await tester.pump(const Duration(minutes: 2));
      expect(container.exists(provider), isFalse);
      expect(disposals, 1);
    });

    test(
      'after sign-out a cache is dropped as soon as its screen closes',
      () async {
        final provider = FutureProvider.autoDispose<int>((ref) async {
          ref.cacheFor(const Duration(minutes: 30));
          return 1;
        });
        final container = ProviderContainer();
        addTearDown(container.dispose);
        final screen = container.listen(provider, (_, _) {});
        await container.read(provider.future);

        container.read(userDataResetProvider).reset(signedIn: false);
        screen.close();
        await container.pump();

        expect(container.exists(provider), isFalse);
      },
    );
  });

  group('sign-out', () {
    test('drops the session and screen caches, so the next account never '
        'sees the previous one\'s data', () async {
      final reports = _AccountReports()..account = 'A';
      final trends = _AccountTrends();
      final container = ProviderContainer(
        overrides: [
          reportsRepositoryProvider.overrideWithValue(reports),
          trendsRepositoryProvider.overrideWithValue(trends),
          trendsUserIdProvider.overrideWith((ref) => reports.account),
        ],
      );
      addTearDown(container.dispose);

      // Account A opens Reports and Trends, then leaves both screens.
      final reportsScreen = container.listen(
        reportsControllerProvider,
        (_, _) {},
      );
      await container.read(reportsControllerProvider.future);
      final trendsScreen = container.listen(
        trendsControllerProvider('A'),
        (_, _) {},
      );
      await container.read(trendsControllerProvider('A').future);
      reportsScreen.close();
      trendsScreen.close();
      await container.pump();
      expect(container.exists(reportsControllerProvider), isTrue);
      expect(container.exists(trendsControllerProvider('A')), isTrue);

      container.read(userDataResetProvider).reset(signedIn: false);
      await container.pump();
      expect(container.exists(reportsControllerProvider), isFalse);
      expect(container.exists(trendsControllerProvider('A')), isFalse);

      // Account B signs in and opens Reports: never A's list, not even
      // while B's loads.
      reports.account = 'B';
      container.read(userDataResetProvider).reset(signedIn: true);
      final seen = <AsyncValue<ReportsState>>[];
      container.listen(
        reportsControllerProvider,
        (_, next) => seen.add(next),
        fireImmediately: true,
      );
      expect(seen.single.hasValue, isFalse);
      final state = await container.read(reportsControllerProvider.future);
      expect(state.reports.single.reportName, 'B');
      expect(
        seen.where((s) => s.value?.reports.single.reportName == 'A'),
        isEmpty,
      );
    });

    test(
      'a screen still open at sign-out loses its data when it closes',
      () async {
        final reports = _AccountReports()..account = 'A';
        final container = ProviderContainer(
          overrides: [reportsRepositoryProvider.overrideWithValue(reports)],
        );
        addTearDown(container.dispose);
        final screen = container.listen(reportsControllerProvider, (_, _) {});
        await container.read(reportsControllerProvider.future);

        container.read(userDataResetProvider).reset(signedIn: false);
        await container.pump();
        screen.close();
        await container.pump();

        expect(container.exists(reportsControllerProvider), isFalse);
      },
    );
  });
}

/// Returns one report named after the signed-in account.
class _AccountReports implements ReportsRepository {
  String account = '';

  @override
  Future<GetMedicalReportsResponse> getReports() async =>
      GetMedicalReportsResponse(
        reports: [
          MedicalReportSummary(
            reportId: 'rep-$account',
            reportName: account,
            reportType: 'CBC',
            detectedReportTypes: const ['CBC'],
            status: 'COMPLETED',
            reportDate: '2026-09-16',
            uploadedAt: '2026-09-16T12:00:00Z',
          ),
        ],
      );

  @override
  Object? noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _AccountTrends implements TrendsRepository {
  @override
  Future<GetTrendsResponse> getTrends() async => GetTrendsResponse(
    biomarkerTrends: const [],
    sensorTrends: const [],
    healthScoreTrend: null,
    generatedAt: DateTime.utc(2026, 10, 12),
  );
}
