import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/cache/session_cache.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/core/locale/app_locale_controller.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/alerts/presentation/providers/health_push_providers.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/pages/trends_page.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';
import 'package:mobile/main.dart';

import '../locale/fake_app_locale_store.dart';

// Sign-out sets the "signed out" flag (caches are dropped when their screen
// closes); the next sign-in in the same app session must clear it, through
// the app's own auth listener, so the new account is cached again.
void main() {
  testWidgets('sign out, then sign in as another account: Trends is cached '
      'again and reopens instantly, without a skeleton', (tester) async {
    tester.view.physicalSize = const Size(420, 2600);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final auth = StreamController<User?>();
    addTearDown(auth.close);
    final repository = _Trends();
    final router = GoRouter(
      initialLocation: '/',
      observers: [appRouteObserver],
      routes: [
        GoRoute(
          path: '/',
          builder: (_, _) => const Scaffold(body: Text('home')),
        ),
        GoRoute(path: AppRoutes.trends, builder: (_, _) => const TrendsPage()),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          initialAppLocalePreferenceProvider.overrideWithValue(
            AppLocalePreference.system,
          ),
          appLocaleStoreProvider.overrideWithValue(FakeAppLocaleStore()),
          healthPushCoordinatorProvider.overrideWithValue(null),
          authStateChangesProvider.overrideWith((ref) => auth.stream),
          trendsUserIdProvider.overrideWith(
            (ref) => ref.watch(authStateChangesProvider).asData?.value?.uid,
          ),
          trendsRepositoryProvider.overrideWithValue(repository),
          profileOptionalDetailsBadgeProvider.overrideWith(
            (ref) => const AsyncData(false),
          ),
        ],
        child: RepoCareApp(router: router),
      ),
    );
    final container = ProviderScope.containerOf(
      tester.element(find.text('home')),
    );
    UserDataSession session() => container.read(userDataSessionProvider);

    auth.add(_User('user-a'));
    await tester.pumpAndSettle();
    expect(session().signedOut, isFalse);

    // Sign out, then sign in as B (no app restart).
    auth.add(null);
    await tester.pumpAndSettle();
    expect(session().signedOut, isTrue);
    auth.add(_User('user-b'));
    await tester.pumpAndSettle();
    expect(session().signedOut, isFalse);

    // B opens Trends, then leaves it: the trends stay in memory.
    router.go(AppRoutes.trends);
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('trends-empty')), findsOneWidget);
    expect(repository.calls, 1);
    router.go('/');
    await tester.pumpAndSettle();
    expect(find.byType(TrendsPage), findsNothing);
    expect(container.exists(trendsControllerProvider('user-b')), isTrue);

    // Reopened: the cached trends on the first frame (still entering, so
    // offstage), never the skeleton; then a background refresh.
    router.go(AppRoutes.trends);
    await tester.pump();
    expect(
      find.byKey(const ValueKey('trends-skeleton'), skipOffstage: false),
      findsNothing,
    );
    expect(
      find.byKey(const ValueKey('trends-empty'), skipOffstage: false),
      findsOneWidget,
    );
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('trends-skeleton')), findsNothing);
    expect(find.byKey(const ValueKey('trends-empty')), findsOneWidget);
    expect(repository.calls, 2);
  });
}

class _User extends Fake implements User {
  _User(this.uid);

  @override
  final String uid;
}

class _Trends implements TrendsRepository {
  int calls = 0;

  @override
  Future<GetTrendsResponse> getTrends() async {
    calls++;
    return GetTrendsResponse(
      biomarkerTrends: const [],
      sensorTrends: const [],
      healthScoreTrend: null,
      generatedAt: DateTime.utc(2026, 10, 12),
    );
  }
}
