import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_detail_frame.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/profile_providers.dart';
import '../widgets/edit_profile/edit_profile_action_bar.dart';
import '../widgets/edit_profile/edit_profile_form.dart';
import '../widgets/edit_profile/edit_profile_navigation.dart';

/// Edit profile: a sub-page of Profile with no bottom navigation. The form
/// sits between a header (back asks before discarding unsaved changes) and a
/// sticky Cancel / Save bar at the bottom (above the safe area), so the page
/// is left only through back or Cancel, which both confirm a discard.
class EditProfilePage extends ConsumerWidget {
  const EditProfilePage({super.key});

  static const headerKey = ValueKey('edit-profile-header');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(profileEditControllerProvider);
    final l10n = AppLocalizations.of(context);
    final ready = state.isReady;

    return AppDetailFrame(
      header: AppPageHeader(
        key: headerKey,
        title: l10n.editProfile,
        onBack: ready
            ? () => leaveEditProfile(
                context,
                ref.read(profileEditControllerProvider),
              )
            : null,
        fallbackRoute: AppRoutes.profile,
      ),
      body: state.isLoading
          ? const _EditProfileLoading()
          : ready
          ? EditProfileForm(state: state)
          : Center(
              child: Padding(
                padding: EdgeInsets.fromLTRB(
                  AppSpacing.screenPadding,
                  AppSpacing.screenPadding,
                  AppSpacing.screenPadding,
                  AppSpacing.screenPadding +
                      MediaQuery.paddingOf(context).bottom,
                ),
                child: AppErrorState(
                  key: const ValueKey('edit-profile-error'),
                  title: l10n.unableToLoadProfile,
                  icon: Icons.cloud_off_rounded,
                  onRetry: () =>
                      ref.read(profileControllerProvider.notifier).retry(),
                ),
              ),
            ),
      actionBar: ready ? EditProfileActionBar(state: state) : null,
    );
  }
}

class _EditProfileLoading extends StatelessWidget {
  const _EditProfileLoading();

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: const ValueKey('edit-profile-loading'),
      physics: const NeverScrollableScrollPhysics(),
      padding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.screenPadding,
        vertical: AppSpacing.sm,
      ),
      children: const [
        Center(child: AppSkeleton.circle(size: 72)),
        SizedBox(height: AppSpacing.lg),
        AppSkeleton.box(
          width: double.infinity,
          height: 260,
          radius: AppRadius.lg,
        ),
        SizedBox(height: AppSpacing.lg),
        AppSkeleton.box(
          width: double.infinity,
          height: 120,
          radius: AppRadius.lg,
        ),
      ],
    );
  }
}
