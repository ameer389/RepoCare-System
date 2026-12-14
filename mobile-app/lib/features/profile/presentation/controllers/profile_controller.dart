import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
import '../../../../core/cache/user_data_reset.dart';
import '../../../alerts/presentation/providers/health_push_providers.dart';
import '../../data/models/profile_model.dart';
import '../providers/profile_providers.dart';

// UI state for the authenticated user's backend profile.
class ProfileState {
  const ProfileState({required this.profile});

  final ProfileModel profile;

  bool get hasMissingOptionalHealthDetails =>
      profile.hasMissingOptionalHealthDetails;
}

// Coordinates profile loading and account actions for the Profile screen.
class ProfileController extends AsyncNotifier<ProfileState>
    implements SessionDataController {
  bool _refreshInFlight = false;

  @override
  Future<ProfileState> build() async {
    ref.keepAliveForSession();
    _refreshInFlight = true;
    try {
      return await _loadProfile();
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<void> retry() => refresh(showLoading: !state.hasValue);

  @override
  Future<void> refresh({bool showLoading = false}) async {
    if (_refreshInFlight) {
      return;
    }

    final current = state.asData?.value;
    if (showLoading || current == null) {
      state = const AsyncLoading();
    }

    _refreshInFlight = true;
    try {
      state = AsyncData(await _loadProfile());
    } catch (error, stackTrace) {
      if (current == null) {
        state = AsyncError(error, stackTrace);
      }
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<void> signOut() async {
    final push = ref.read(healthPushCoordinatorProvider);
    try {
      await push?.prepareForSignOut();
      await ref.read(profileAuthRepositoryProvider).signOut();
      // Drops every user cache now; the auth listener in main.dart does it
      // again when Firebase reports the change.
      ref.read(userDataResetProvider).reset(signedIn: false);
    } on Object {
      push?.resumeAfterFailedSignOut();
      rethrow;
    }
  }

  Future<ProfileState> _loadProfile() async {
    final profile = await ref.read(profileRepositoryProvider).getProfile();
    return ProfileState(profile: profile);
  }
}
