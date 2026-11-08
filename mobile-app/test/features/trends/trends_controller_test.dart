import 'dart:async';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';

void main() {
  test('initial loading, success, and empty result', () async {
    final first = Completer<GetTrendsResponse>();
    final repo = _QueueRepository([first.future]);
    final container = _container(repo);
    addTearDown(container.dispose);
    expect(
      container.read(trendsControllerProvider('test-user')).isLoading,
      true,
    );
    first.complete(_data());
    expect(
      (await container.read(
        trendsControllerProvider('test-user').future,
      )).allTrends,
      isEmpty,
    );
  });

  test('error can be retried', () async {
    final repo = _QueueRepository([
      Future<GetTrendsResponse>.delayed(
        Duration.zero,
        () => throw Exception('offline'),
      ),
      Future.value(_data()),
    ]);
    final container = _container(repo);
    addTearDown(container.dispose);
    await expectLater(
      container.read(trendsControllerProvider('test-user').future),
      throwsException,
    );
    expect(
      container.read(trendsControllerProvider('test-user')).hasError,
      true,
    );
    await container
        .read(trendsControllerProvider('test-user').notifier)
        .refresh();
    expect(
      container.read(trendsControllerProvider('test-user')).hasValue,
      true,
    );
  });

  test('silent refresh keeps content, ignores overlap and failure', () async {
    final second = Completer<GetTrendsResponse>();
    final repo = _QueueRepository([Future.value(_data()), second.future]);
    final container = _container(repo);
    addTearDown(container.dispose);
    await container.read(trendsControllerProvider('test-user').future);
    final refresh = container
        .read(trendsControllerProvider('test-user').notifier)
        .refresh();
    await container
        .read(trendsControllerProvider('test-user').notifier)
        .refresh();
    expect(repo.calls, 2);
    expect(
      container.read(trendsControllerProvider('test-user')).hasValue,
      true,
    );
    second.completeError(Exception('offline'));
    await refresh;
    expect(
      container.read(trendsControllerProvider('test-user')).hasValue,
      true,
    );
  });

  test(
    'account change drops cached response and fetches new account',
    () async {
      final uid = NotifierProvider<_Uid, String>(_Uid.new);
      final next = Completer<GetTrendsResponse>();
      final repo = _QueueRepository([Future.value(_data()), next.future]);
      final container = ProviderContainer(
        overrides: [
          trendsUserIdProvider.overrideWith((ref) => ref.watch(uid)),
          trendsRepositoryProvider.overrideWithValue(repo),
        ],
      );
      addTearDown(container.dispose);
      await container.read(trendsControllerProvider('account-a').future);
      container.read(uid.notifier).set('account-b');
      await container.pump();
      expect(
        container.read(trendsControllerProvider('account-b')).hasValue,
        false,
      );
      next.complete(_data());
      await container.read(trendsControllerProvider('account-b').future);
      expect(repo.calls, 2);
    },
  );
}

ProviderContainer _container(TrendsRepository repository) => ProviderContainer(
  overrides: [
    trendsUserIdProvider.overrideWith((ref) => 'test-user'),
    trendsRepositoryProvider.overrideWithValue(repository),
  ],
);

GetTrendsResponse _data() => GetTrendsResponse(
  biomarkerTrends: const [],
  sensorTrends: const [],
  healthScoreTrend: null,
  generatedAt: DateTime.utc(2026, 10, 12),
);

class _QueueRepository implements TrendsRepository {
  _QueueRepository(this.results);
  final List<Future<GetTrendsResponse>> results;
  int calls = 0;
  @override
  Future<GetTrendsResponse> getTrends() => results[calls++];
}

class _Uid extends Notifier<String> {
  @override
  String build() => 'account-a';
  void set(String value) => state = value;
}
