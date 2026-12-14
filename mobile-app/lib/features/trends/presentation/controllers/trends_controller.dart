import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../../../../core/cache/session_cache.dart';
import '../../data/models/trends_response.dart';
import '../providers/trends_providers.dart';

class TrendsController extends AsyncNotifier<GetTrendsResponse> {
  TrendsController(this._userId);
  bool _inFlight = false;
  final String _userId;

  @override
  Future<GetTrendsResponse> build() async {
    ref.cacheFor(screenCacheDuration);
    final userId = ref.watch(trendsUserIdProvider);
    if (userId == null || userId != _userId) {
      throw StateError('Authentication required');
    }
    _inFlight = true;
    try {
      return await ref.read(trendsRepositoryProvider).getTrends();
    } finally {
      _inFlight = false;
    }
  }

  Future<void> refresh() async {
    if (_inFlight) return;
    final userId = ref.read(trendsUserIdProvider);
    if (userId == null || userId != _userId) {
      ref.invalidateSelf();
      return;
    }
    final previous = state.asData?.value;
    _inFlight = true;
    if (previous == null) state = const AsyncLoading();
    try {
      final data = await ref.read(trendsRepositoryProvider).getTrends();
      if (ref.mounted && userId == ref.read(trendsUserIdProvider)) {
        state = AsyncData(data);
      }
    } catch (error, stack) {
      if (ref.mounted && previous == null) state = AsyncError(error, stack);
    } finally {
      _inFlight = false;
    }
  }
}
