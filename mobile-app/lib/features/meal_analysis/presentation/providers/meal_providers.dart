import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image_picker/image_picker.dart';

import '../../../../core/cache/session_cache.dart';
import '../../../../core/network/dio_client_provider.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/datasources/meal_analysis_remote_datasource.dart';
import '../../data/models/meal_analysis.dart';
import '../../data/repositories/meal_analysis_repository.dart';

final mealRepositoryProvider = Provider<MealAnalysisRepository>(
  (ref) => MealAnalysisRepository(
    MealAnalysisRemoteDatasource(ref.watch(dioClientProvider)),
  ),
);

final mealPickerProvider = Provider<ImagePicker>((ref) => ImagePicker());

final mealUserIdProvider = Provider<String?>(
  (ref) => ref.watch(authStateChangesProvider).asData?.value?.uid,
);

// Keyed by the signed-in uid; kept in memory for a while after the screen
// closes (see cacheFor).
final mealHistoryProvider = FutureProvider.autoDispose
    .family<List<MealAnalysis>, String>((ref, uid) {
      ref.cacheFor(screenCacheDuration);
      return ref.watch(mealRepositoryProvider).list();
    });

final mealDetailsProvider = FutureProvider.autoDispose
    .family<MealAnalysis, (String, String)>((ref, key) {
      ref.cacheFor(screenCacheDuration);
      return ref.watch(mealRepositoryProvider).get(key.$2);
    });
