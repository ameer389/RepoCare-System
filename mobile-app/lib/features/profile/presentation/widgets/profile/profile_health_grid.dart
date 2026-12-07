import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/profile_model.dart';
import 'profile_display_format.dart';
import 'profile_health_tile.dart';

/// "Health profile at a glance": Age, Gender, Height and Weight in a 2×2
/// grid. Values are shown as stored; nothing is calculated from them.
class ProfileHealthGrid extends StatelessWidget {
  const ProfileHealthGrid({required this.profile, super.key});

  final ProfileModel profile;

  /// Gap between the tiles.
  static const double gap = 10;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    void openEdit() => context.go(AppRoutes.profileEdit);
    final height = profile.heightCm;
    final weight = profile.weightKg;

    final age = ProfileHealthTile(
      id: 'age',
      icon: Icons.cake_outlined,
      label: l10n.age,
      value: profile.age?.toString(),
      unit: l10n.yearsUnit,
      onAdd: openEdit,
    );
    final gender = ProfileHealthTile(
      id: 'gender',
      icon: Icons.wc_rounded,
      iconColor: AppColors.fluctuatingText,
      iconTint: AppColors.fluctuatingTint,
      label: l10n.gender,
      value: profileGenderLabel(profile.gender, l10n),
      isolateValue: false,
      onAdd: openEdit,
    );
    final heightTile = ProfileHealthTile(
      id: 'height',
      icon: Icons.height_rounded,
      iconColor: AppColors.normalText,
      iconTint: AppColors.normalTint,
      label: l10n.height,
      value: height == null ? null : profileNumber(height),
      unit: l10n.centimetersUnit,
      onAdd: openEdit,
    );
    final weightTile = ProfileHealthTile(
      id: 'weight',
      icon: Icons.monitor_weight_outlined,
      iconColor: AppColors.lowText,
      iconTint: AppColors.lowTint,
      label: l10n.weight,
      value: weight == null ? null : profileNumber(weight),
      unit: l10n.kilogramsUnit,
      onAdd: openEdit,
    );

    return Column(
      key: const ValueKey('profile-health-grid'),
      children: [
        _GridRow(first: age, second: gender),
        const SizedBox(height: gap),
        _GridRow(first: heightTile, second: weightTile),
      ],
    );
  }
}

class _GridRow extends StatelessWidget {
  const _GridRow({required this.first, required this.second});

  final Widget first;
  final Widget second;

  @override
  Widget build(BuildContext context) {
    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(child: first),
          const SizedBox(width: ProfileHealthGrid.gap),
          Expanded(child: second),
        ],
      ),
    );
  }
}
