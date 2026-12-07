import 'dart:math';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/models/glucose_meal_models.dart';
import '../../data/repositories/glucose_meals_repository.dart';
import 'nightscout_providers.dart';

final glucoseMealsRepositoryProvider = Provider<GlucoseMealsRepository>(
  (ref) => GlucoseMealsRepository(ref.watch(dioClientProvider)),
);

// A new id for one log attempt; reused on retry so a log is never created
// twice. Overridable in tests.
final mealRequestIdProvider = Provider<String Function()>((ref) {
  final random = Random.secure();
  return () =>
      'log-${List.generate(24, (_) => random.nextInt(36).toRadixString(36)).join()}';
});

// The saved meals of the signed-in account.
final mealLibraryProvider = FutureProvider<List<MealItem>>((ref) {
  ref.watch(nightscoutUserIdProvider);
  return ref.watch(glucoseMealsRepositoryProvider).getMeals();
}, retry: (_, _) => null);

// Recent meal logs (newest first).
final mealLogsProvider = FutureProvider<List<MealLogItem>>((ref) {
  ref.watch(nightscoutUserIdProvider);
  return ref.watch(glucoseMealsRepositoryProvider).getLogs();
}, retry: (_, _) => null);

final mealResponseProvider = FutureProvider.family<MealResponse, String>((
  ref,
  logId,
) {
  ref.watch(nightscoutUserIdProvider);
  return ref.watch(glucoseMealsRepositoryProvider).getResponse(logId);
}, retry: (_, _) => null);

final mealComparisonProvider =
    FutureProvider.family<MealComparison, (String, String)>((ref, ids) {
      ref.watch(nightscoutUserIdProvider);
      return ref
          .watch(glucoseMealsRepositoryProvider)
          .getComparison(ids.$1, ids.$2);
    }, retry: (_, _) => null);

// Suggestions and the pending question. available == false: the feature is
// not enabled on this backend, so no meal UI is shown at all.
class MealPromptsState {
  const MealPromptsState({required this.available, this.prompts});

  final bool available;
  final MealPrompts? prompts;
}

final mealPromptsProvider =
    AsyncNotifierProvider<MealPromptsController, MealPromptsState>(
      MealPromptsController.new,
      retry: (_, _) => null,
    );

class MealPromptsController extends AsyncNotifier<MealPromptsState> {
  @override
  Future<MealPromptsState> build() async {
    ref.watch(nightscoutUserIdProvider);
    try {
      final prompts = await ref
          .watch(glucoseMealsRepositoryProvider)
          .getPrompts();
      return MealPromptsState(available: true, prompts: prompts);
    } on MealException catch (error) {
      if (error.kind == MealErrorKind.notAvailable) {
        return const MealPromptsState(available: false);
      }
      rethrow;
    }
  }

  Future<void> refresh() async {
    ref.invalidateSelf();
    await future;
  }

  // NOT_A_MEAL or SKIPPED; the suggestion is never shown again.
  Future<void> decide(MealSuggestion suggestion, String decision) async {
    await ref
        .read(glucoseMealsRepositoryProvider)
        .decide(suggestion.token, decision);
    await refresh();
  }

  Future<void> link(MealSuggestion suggestion, String logId) async {
    await ref
        .read(glucoseMealsRepositoryProvider)
        .link(suggestion.token, logId);
    ref.invalidate(mealLogsProvider);
    await refresh();
  }

  Future<void> skipQuestion(String logId) async {
    await ref.read(glucoseMealsRepositoryProvider).skipQuestion(logId);
    ref.invalidate(mealResponseProvider(logId));
    await refresh();
  }

  Future<void> setEnabled(bool enabled) async {
    await ref.read(glucoseMealsRepositoryProvider).setPromptsEnabled(enabled);
    await refresh();
  }
}

// After a log or its context changed: everything derived is read again.
void refreshMealDataFromWidget(WidgetRef ref, {String? logId}) {
  ref.invalidate(mealLogsProvider);
  ref.invalidate(mealLibraryProvider);
  ref.invalidate(mealPromptsProvider);
  if (logId != null) {
    ref.invalidate(mealResponseProvider(logId));
  }
  ref.invalidate(mealComparisonProvider);
}
