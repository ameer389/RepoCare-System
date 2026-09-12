import 'package:flutter_riverpod/flutter_riverpod.dart';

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
class ProfileController extends AsyncNotifier<ProfileState> {
  @override
  Future<ProfileState> build() {
    return _loadProfile();
  }

  Future<void> retry() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(_loadProfile);
  }

  Future<void> signOut() {
    return ref.read(profileAuthRepositoryProvider).signOut();
  }

  Future<ProfileState> _loadProfile() async {
    final profile = await ref.read(profileRepositoryProvider).getProfile();
    return ProfileState(profile: profile);
  }
}
