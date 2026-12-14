import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../../authentication/data/repositories/auth_repository.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/datasources/profile_remote_datasource.dart';
import '../../data/repositories/profile_repository.dart';
import '../controllers/profile_edit_controller.dart';
import '../controllers/profile_controller.dart';

// Provides the profile datasource dependency to the presentation layer.
final profileRemoteDatasourceProvider = Provider<ProfileRemoteDatasource>((
  ref,
) {
  return ProfileRemoteDatasource(ref.watch(dioClientProvider));
});

// Provides the profile repository so screens do not create API classes directly.
final profileRepositoryProvider = Provider<ProfileRepository>((ref) {
  return ProfileRepository(ref.watch(profileRemoteDatasourceProvider));
});

// Keeps Profile screen logout on the existing auth boundary.
final profileAuthRepositoryProvider = Provider<AuthRepository>((ref) {
  return ref.watch(authRepositoryProvider);
});

// Kept for the whole session (see ProfileController.build), dropped on
// sign-out.
final profileControllerProvider =
    AsyncNotifierProvider.autoDispose<ProfileController, ProfileState>(
      ProfileController.new,
    );

// Lightweight badge state for shared navigation surfaces. AutoDispose so it
// never keeps the profile in memory past sign-out.
final profileOptionalDetailsBadgeProvider =
    Provider.autoDispose<AsyncValue<bool>>((ref) {
      return ref
          .watch(profileControllerProvider)
          .whenData((state) => state.hasMissingOptionalHealthDetails);
    });

// Edit form state: dropped when the edit screen closes.
final profileEditControllerProvider =
    NotifierProvider.autoDispose<ProfileEditController, ProfileEditState>(
      ProfileEditController.new,
    );
