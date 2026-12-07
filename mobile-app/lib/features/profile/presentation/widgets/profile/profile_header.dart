import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/widgets/app_page_header.dart';
import '../../../../../l10n/app_localizations.dart';

/// Profile tab header: the large title with an edit (pencil) button at the
/// end edge. No back button: Profile is a tab root.
class ProfileHeader extends StatelessWidget {
  const ProfileHeader({super.key});

  static const editButtonKey = ValueKey('profile-edit-button');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        Expanded(
          child: AppPageHeader(showBack: false, largeTitle: l10n.profile),
        ),
        const SizedBox(width: AppSpacing.sm),
        AppHeaderButton(
          key: editButtonKey,
          icon: Icons.edit_outlined,
          semanticLabel: l10n.editProfile,
          onPressed: () => context.go(AppRoutes.profileEdit),
        ),
      ],
    );
  }
}
