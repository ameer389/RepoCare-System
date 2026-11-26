import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/meal_providers.dart';
import '../widgets/meal_widgets.dart';

class MealDetailsPage extends ConsumerStatefulWidget {
  const MealDetailsPage({super.key, required this.mealId});
  final String mealId;
  @override
  ConsumerState<MealDetailsPage> createState() => _MealDetailsPageState();
}

class _MealDetailsPageState extends ConsumerState<MealDetailsPage> {
  bool _deleting = false;
  String? _deleteError;
  String? _lastLocale;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final language = Localizations.localeOf(context).languageCode;
    if (_lastLocale != null && _lastLocale != language) {
      final uid = ref.read(mealUserIdProvider);
      if (uid != null) {
        ref.invalidate(mealDetailsProvider((uid, widget.mealId)));
      }
    }
    _lastLocale = language;
  }

  Future<void> _delete(String uid) async {
    if (_deleting) return;
    final l10n = AppLocalizations.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.mealDeleteQuestion),
        content: Text(l10n.mealDeleteHint),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.delete),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    setState(() {
      _deleting = true;
      _deleteError = null;
    });
    try {
      await ref.read(mealRepositoryProvider).delete(widget.mealId);
      if (!mounted || ref.read(mealUserIdProvider) != uid) return;
      ref.invalidate(mealDetailsProvider((uid, widget.mealId)));
      ref.invalidate(mealHistoryProvider(uid));
      context.go(AppRoutes.meals);
    } catch (error) {
      if (error is DioException &&
          (error.type == DioExceptionType.connectionError ||
              error.type == DioExceptionType.receiveTimeout ||
              error.type == DioExceptionType.sendTimeout)) {
        try {
          final meals = await ref.read(mealRepositoryProvider).list();
          if (!mounted || ref.read(mealUserIdProvider) != uid) return;
          if (!meals.any((meal) => meal.mealId == widget.mealId)) {
            ref.invalidate(mealDetailsProvider((uid, widget.mealId)));
            ref.invalidate(mealHistoryProvider(uid));
            context.go(AppRoutes.meals);
            return;
          }
        } catch (_) {
          // Keep the detail visible when the delete outcome cannot be checked.
        }
      }
      if (mounted && ref.read(mealUserIdProvider) == uid) {
        ref.invalidate(mealHistoryProvider(uid));
        setState(() => _deleteError = l10n.mealDeleteFailed);
      }
    } finally {
      if (mounted) setState(() => _deleting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final uid = ref.watch(mealUserIdProvider);
    if (uid == null) return MealShell(children: [Text(l10n.mealLoginRequired)]);
    final detail = ref.watch(mealDetailsProvider((uid, widget.mealId)));
    return MealShell(
      children: [
        detail.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => Column(
            children: [
              Text(
                error is DioException &&
                        (error.response?.statusCode == 404 ||
                            error.response?.statusCode == 403)
                    ? l10n.mealNotFound
                    : l10n.mealUploadError,
              ),
              TextButton(
                onPressed: () =>
                    ref.invalidate(mealDetailsProvider((uid, widget.mealId))),
                child: Text(l10n.retry),
              ),
            ],
          ),
          data: (meal) => Column(
            children: [
              MealResults(meal: meal),
              if (_deleteError != null)
                Text(
                  _deleteError!,
                  style: const TextStyle(color: AppColors.error),
                ),
              if (_deleting) const CircularProgressIndicator(),
              TextButton.icon(
                onPressed: _deleting ? null : () => _delete(uid),
                icon: const Icon(Icons.delete_outline),
                label: Text(l10n.mealDelete),
                style: TextButton.styleFrom(
                  foregroundColor: const Color(0xFFFF3156),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
