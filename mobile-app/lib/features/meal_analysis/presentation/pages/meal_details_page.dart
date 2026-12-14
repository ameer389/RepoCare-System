import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../meal_presentation.dart';
import '../providers/meal_providers.dart';
import '../widgets/meal_results.dart';
import '../widgets/meal_shell.dart';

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
    final confirmed = await showAppConfirmDialog(
      context,
      dialogKey: const ValueKey('meal-delete-dialog'),
      confirmKey: const ValueKey('meal-delete-confirm'),
      cancelKey: const ValueKey('meal-delete-cancel'),
      icon: Icons.delete_outline_rounded,
      destructive: true,
      title: l10n.mealDeleteQuestion,
      message: l10n.mealDeleteHint,
      confirmLabel: l10n.delete,
    );
    if (!confirmed || !mounted) return;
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
    if (uid == null) {
      return MealShell(
        title: l10n.mealDetailsTitle,
        children: [
          AppEmptyState(
            icon: Icons.lock_outline_rounded,
            title: l10n.mealLoginRequired,
          ),
        ],
      );
    }
    final provider = mealDetailsProvider((uid, widget.mealId));
    final detail = ref.watch(provider);
    void refresh() => ref.invalidate(provider);
    final error = detail.error;
    final notFound =
        error is DioException &&
        (error.response?.statusCode == 404 ||
            error.response?.statusCode == 403);
    return RouteLifecycleListener(
      // Reopened with a cached meal: show it and refresh in the background.
      onInitialVisible: detail.hasValue ? refresh : null,
      onVisibleAgain: refresh,
      onResumed: refresh,
      child: MealShell(
        title: mealDetailsTitle(detail.asData?.value, l10n),
        children: [
          detail.when(
            // A failed background refresh keeps the meal shown, unless the
            // meal is gone (deleted).
            skipError: !notFound,
            loading: () => const _MealDetailsSkeleton(),
            error: (_, _) => AppErrorState(
              key: const ValueKey('meal-details-error'),
              title: notFound ? l10n.mealNotFound : l10n.mealUploadError,
              retryKey: const ValueKey('meal-details-retry'),
              onRetry: refresh,
            ),
            data: (meal) => Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                MealResults(
                  meal: meal,
                  onRetry: () => context.go(AppRoutes.meals),
                ),
                const SizedBox(height: AppSpacing.lg),
                if (_deleteError != null) ...[
                  Text(
                    _deleteError!,
                    key: const ValueKey('meal-delete-error'),
                    textAlign: TextAlign.center,
                    style: AppTextStyles.bodySmall.copyWith(
                      color: AppColors.highText,
                    ),
                  ),
                  const SizedBox(height: 10),
                ],
                AppButton(
                  key: const ValueKey('meal-delete-button'),
                  label: l10n.mealDelete,
                  icon: Icons.delete_outline_rounded,
                  variant: AppButtonVariant.destructiveSoft,
                  isLoading: _deleting,
                  onPressed: () => _delete(uid),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Placeholder while a saved analysis loads.
class _MealDetailsSkeleton extends StatelessWidget {
  const _MealDetailsSkeleton();

  @override
  Widget build(BuildContext context) {
    return const Column(
      key: ValueKey('meal-details-loading'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              FractionallySizedBox(
                widthFactor: 0.55,
                child: AppSkeleton.line(height: 18),
              ),
              SizedBox(height: 10),
              AppSkeleton.line(width: 120, height: 11),
              SizedBox(height: 14),
              AppSkeleton.box(width: 110, height: 22, radius: AppRadius.sm),
            ],
          ),
        ),
        SizedBox(height: AppSpacing.sectionGap),
        AppSkeleton.box(
          width: double.infinity,
          height: 130,
          radius: AppRadius.xl,
          color: AppColors.navy,
        ),
        SizedBox(height: AppSpacing.sectionGap),
        AppSkeleton.box(
          width: double.infinity,
          height: 150,
          radius: AppRadius.lg,
        ),
      ],
    );
  }
}
