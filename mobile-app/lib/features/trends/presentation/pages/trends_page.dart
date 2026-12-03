import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../providers/trends_providers.dart';
import '../widgets/trend_card.dart';

class TrendsPage extends ConsumerWidget {
  const TrendsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final provider = trendsControllerProvider(
      ref.watch(trendsUserIdProvider) ?? '',
    );
    final response = ref.watch(provider);
    return RouteLifecycleListener(
      onVisibleAgain: () => unawaited(ref.read(provider.notifier).refresh()),
      onResumed: () => unawaited(ref.read(provider.notifier).refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: RefreshIndicator(
                  onRefresh: () => ref.read(provider.notifier).refresh(),
                  child: ListView(
                    physics: const AlwaysScrollableScrollPhysics(),
                    padding: const EdgeInsets.fromLTRB(16, 16, 16, 130),
                    children: [
                      const TrendsHeader(),
                      const SizedBox(height: 20),
                      if (response.hasValue) ...[
                        if (response.requireValue.allTrends.isEmpty)
                          const _TrendsEmpty(),
                        for (final trend
                            in response.requireValue.allTrends) ...[
                          TrendCard(trend: trend),
                          const SizedBox(height: 14),
                        ],
                      ] else if (response.hasError)
                        _TrendsError(
                          onRetry: () => ref.read(provider.notifier).refresh(),
                        )
                      else
                        const Padding(
                          padding: EdgeInsets.only(top: 110),
                          child: Center(child: CircularProgressIndicator()),
                        ),
                    ],
                  ),
                ),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(activeTab: null),
            ),
          ],
        ),
      ),
    );
  }
}

class TrendsHeader extends StatelessWidget {
  const TrendsHeader({super.key});
  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: 5),
      decoration: BoxDecoration(
        gradient: const LinearGradient(colors: [AppColors.sky, AppColors.blue]),
        borderRadius: BorderRadius.circular(29),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          IconButton(
            tooltip: l10n.backTooltip,
            onPressed: () => context.canPop()
                ? context.pop()
                : context.go(AppRoutes.dashboard),
            icon: Icon(
              Directionality.of(context) == TextDirection.rtl
                  ? Icons.arrow_forward_ios_rounded
                  : Icons.arrow_back_ios_new_rounded,
            ),
            color: Colors.white,
          ),
          Expanded(
            child: Text(
              l10n.trends,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _TrendsEmpty extends StatelessWidget {
  const _TrendsEmpty();
  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      padding: const EdgeInsets.all(24),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Column(
        children: [
          const Icon(Icons.show_chart_rounded, color: AppColors.blue, size: 52),
          const SizedBox(height: 12),
          Text(
            l10n.trendNoTrendsYet,
            style: Theme.of(
              context,
            ).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 8),
          Text(
            l10n.trendEmptyExplanation,
            textAlign: TextAlign.center,
            style: Theme.of(
              context,
            ).textTheme.bodyMedium?.copyWith(color: AppColors.textSecondary),
          ),
          const SizedBox(height: 16),
          FilledButton.icon(
            onPressed: () => context.push(AppRoutes.reportsUpload),
            icon: const Icon(Icons.upload_rounded),
            label: Text(l10n.uploadReport),
          ),
        ],
      ),
    );
  }
}

class _TrendsError extends StatelessWidget {
  const _TrendsError({required this.onRetry});
  final VoidCallback onRetry;
  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.only(top: 110),
      child: Column(
        children: [
          const Icon(
            Icons.cloud_off_rounded,
            size: 48,
            color: AppColors.textSecondary,
          ),
          const SizedBox(height: 12),
          Text(l10n.trendUnableToLoad),
          TextButton.icon(
            onPressed: onRetry,
            icon: const Icon(Icons.refresh),
            label: Text(l10n.retry),
          ),
        ],
      ),
    );
  }
}
