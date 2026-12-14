import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show KeepAliveLink;

/// How long a screen's server data stays in memory after the screen closes.
const screenCacheDuration = Duration(minutes: 30);

/// Whether cached user data may outlive its screens. [signedOut] is set by
/// the user-data reset on sign-out (and cleared on the next sign-in); while
/// it is set, a cache is dropped as soon as its last screen closes.
class UserDataSession {
  bool signedOut = false;
}

final userDataSessionProvider = Provider<UserDataSession>(
  (ref) => UserDataSession(),
);

/// A controller kept for the session ([SessionCacheRef.keepAliveForSession])
/// that can reload in place, keeping its data on screen until the new data
/// arrives.
abstract interface class SessionDataController {
  Future<void> refresh();
}

/// In-memory caching for autoDispose providers of user data. Nothing is
/// written to disk: closing the app clears it.
extension SessionCacheRef on Ref {
  /// Reloads a session controller in place after a change it depends on.
  /// Use it instead of `invalidate`, which would drop the data of a screen
  /// that is not open, so it would load from zero with a skeleton. Does
  /// nothing when the controller is not loaded: its screen loads it fresh.
  void refreshSessionData(
    AsyncNotifierProvider<AsyncNotifier<Object?>, Object?> provider,
  ) {
    if (!exists(provider)) return;
    final controller = read(provider.notifier);
    if (controller is SessionDataController) {
      unawaited((controller as SessionDataController).refresh());
    }
  }

  /// Keeps this provider's state for [duration] after its last listener goes
  /// away, so reopening the screen within that time shows the data at once.
  /// A listener coming back cancels the countdown. Invalidating the provider
  /// drops the cache at once, and after sign-out it is dropped as soon as
  /// nothing listens. Call it from the provider's build. Closing the
  /// returned link ends the caching early (e.g. the item was deleted).
  KeepAliveLink cacheFor(Duration duration) => _keepUserData(duration);

  /// Like [cacheFor] without the countdown: the state stays until sign-out
  /// or until the provider is invalidated.
  KeepAliveLink keepAliveForSession() => _keepUserData(null);

  KeepAliveLink _keepUserData(Duration? duration) {
    // Read now: Ref cannot be used inside the life-cycle callbacks.
    final session = read(userDataSessionProvider);
    final link = keepAlive();
    Timer? timer;
    onCancel(() {
      timer?.cancel();
      if (session.signedOut) {
        link.close();
      } else if (duration != null) {
        timer = Timer(duration, link.close);
      }
    });
    onResume(() => timer?.cancel());
    onDispose(() => timer?.cancel());
    return link;
  }
}
