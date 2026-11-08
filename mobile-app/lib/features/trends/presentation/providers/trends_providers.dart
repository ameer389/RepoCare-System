import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../../../../core/network/dio_client_provider.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/datasources/trends_remote_datasource.dart';
import '../../data/models/trends_response.dart';
import '../../data/repositories/trends_repository.dart';
import '../controllers/trends_controller.dart';

final trendsRemoteDatasourceProvider = Provider<TrendsRemoteDatasource>(
  (ref) => TrendsRemoteDatasource(ref.watch(dioClientProvider)),
);
final trendsRepositoryProvider = Provider<TrendsRepository>(
  (ref) => TrendsRepository(ref.watch(trendsRemoteDatasourceProvider)),
);
final trendsUserIdProvider = Provider<String?>((ref) {
  ref.watch(authStateChangesProvider);
  return ref.read(authRepositoryProvider).getCurrentFirebaseUser()?.uid;
});
final trendsControllerProvider = AsyncNotifierProvider.autoDispose
    .family<TrendsController, GetTrendsResponse, String>(
      (userId) => TrendsController(userId),
      retry: (_, _) => null,
    );
