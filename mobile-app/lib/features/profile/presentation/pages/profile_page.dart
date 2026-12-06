import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../providers/profile_providers.dart';
import '../widgets/profile/profile_content.dart';
import '../widgets/profile/profile_loading_skeleton.dart';

/// Profile tab: the user's account and health profile, settings, language
/// and sign out, above the floating navigation.
class ProfilePage extends ConsumerWidget {
  const ProfilePage({super.key});

  static const retryKey = ValueKey('profile-retry-button');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final profileState = ref.watch(profileControllerProvider);
    final showProfileBadge =
        profileState.asData?.value.hasMissingOptionalHealthDetails ?? false;

    return RouteLifecycleListener(
      onInitialVisible: profileState.hasValue
          ? () => unawaited(
              ref.read(profileControllerProvider.notifier).refresh(),
            )
          : null,
      onVisibleAgain: () =>
          unawaited(ref.read(profileControllerProvider.notifier).refresh()),
      onResumed: () =>
          unawaited(ref.read(profileControllerProvider.notifier).refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                bottom: false,
                child: profileState.hasValue
                    ? ProfileContent(state: profileState.requireValue)
                    : profileState.hasError
                    ? Center(
                        child: Padding(
                          padding: EdgeInsets.fromLTRB(
                            AppSpacing.screenPadding,
                            AppSpacing.md,
                            AppSpacing.screenPadding,
                            DashboardBottomNavigation.scrollClearance(context),
                          ),
                          child: AppErrorState(
                            key: const ValueKey('profile-error'),
                            title: AppLocalizations.of(
                              context,
                            ).unableToLoadProfile,
                            icon: Icons.cloud_off_rounded,
                            retryKey: retryKey,
                            onRetry: () => ref
                                .read(profileControllerProvider.notifier)
                                .retry(),
                          ),
                        ),
                      )
                    : const ProfileLoadingSkeleton(),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.profile,
                showProfileBadge: showProfileBadge,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
