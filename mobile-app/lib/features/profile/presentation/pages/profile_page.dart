import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/profile_model.dart';
import '../controllers/profile_controller.dart';
import '../providers/profile_providers.dart';

class ProfilePage extends ConsumerWidget {
  const ProfilePage({super.key});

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
                child: profileState.hasValue
                    ? _ProfileContent(state: profileState.requireValue)
                    : profileState.hasError
                    ? _ProfileError(
                        onRetry: () => ref
                            .read(profileControllerProvider.notifier)
                            .retry(),
                      )
                    : const _ProfileLoading(),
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

class _ProfileContent extends ConsumerWidget {
  const _ProfileContent({required this.state});

  final ProfileState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final profile = state.profile;

    return RefreshIndicator(
      onRefresh: () => ref.read(profileControllerProvider.notifier).refresh(),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          AppSpacing.md,
          AppSpacing.md,
          128,
        ),
        children: [
          const _ProfileHeader(),
          const SizedBox(height: AppSpacing.lg),
          _IdentitySection(profile: profile),
          const SizedBox(height: AppSpacing.lg),
          _HealthProfileCard(profile: profile),
          const SizedBox(height: AppSpacing.lg),
          _ConditionsGoalsCard(profile: profile),
          const SizedBox(height: AppSpacing.lg),
          const _SettingsSection(),
          const SizedBox(height: AppSpacing.md),
          const _LanguageSection(),
          const SizedBox(height: AppSpacing.lg),
          const _SignOutButton(),
        ],
      ),
    );
  }
}

class _ProfileHeader extends StatelessWidget {
  const _ProfileHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 64,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(24),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          IconButton(
            tooltip: l10n.backTooltip,
            onPressed: () => context.go(AppRoutes.dashboard),
            icon: const BackButtonIcon(),
            color: Colors.white,
          ),
          Expanded(
            child: Text(
              l10n.profile,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
          IconButton(
            tooltip: l10n.editProfile,
            onPressed: () => context.go(AppRoutes.profileEdit),
            icon: const Icon(Icons.edit_outlined),
            color: Colors.white,
          ),
        ],
      ),
    );
  }
}

class _IdentitySection extends StatelessWidget {
  const _IdentitySection({required this.profile});

  final ProfileModel profile;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = profile.fullName.trim().isEmpty
        ? l10n.notProvided
        : profile.fullName.trim();
    final email = profile.email.trim().isEmpty
        ? l10n.notProvided
        : profile.email.trim();
    final age = profile.age;

    return Column(
      children: [
        CircleAvatar(
          radius: 50,
          backgroundColor: AppColors.sky.withValues(alpha: 0.14),
          child: Text(
            _initialFrom(profile.fullName),
            style: Theme.of(context).textTheme.displaySmall?.copyWith(
              color: AppColors.blue,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          name,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.headlineSmall?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        Text(
          email,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.bodyMedium?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
        if (age != null) ...[
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.yearsOld(age),
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w700,
            ),
          ),
        ],
      ],
    );
  }
}

class _HealthProfileCard extends StatelessWidget {
  const _HealthProfileCard({required this.profile});

  final ProfileModel profile;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _SectionTitle(l10n.profileHealthProfile),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Column(
            children: [
              _InfoRow(
                label: l10n.age,
                value: profile.age == null
                    ? l10n.notProvided
                    : l10n.yearsOld(profile.age!),
              ),
              _InfoRow(
                label: l10n.gender,
                value: _formatGender(profile.gender, l10n),
              ),
              _InfoRow(
                label: l10n.height,
                value: _formatMeasurement(
                  profile.heightCm,
                  l10n.centimetersUnit,
                  l10n,
                ),
              ),
              _InfoRow(
                label: l10n.weight,
                value: _formatMeasurement(
                  profile.weightKg,
                  l10n.kilogramsUnit,
                  l10n,
                ),
                showDivider: false,
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _ConditionsGoalsCard extends StatelessWidget {
  const _ConditionsGoalsCard({required this.profile});

  final ProfileModel profile;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _SectionTitle(l10n.conditionsAndGoals),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (profile.hasMissingOptionalHealthDetails) ...[
                _CompletionHint(l10n: l10n),
                const SizedBox(height: AppSpacing.md),
              ],
              _ChipGroup(
                title: l10n.chronicConditions,
                values: profile.chronicConditions,
                emptyText: l10n.noChronicConditionsAdded,
                color: const Color(0xFFFFB74D),
              ),
              const SizedBox(height: AppSpacing.md),
              _ChipGroup(
                title: l10n.healthGoals,
                values: profile.healthGoals,
                emptyText: l10n.noHealthGoalsAdded,
                color: AppColors.sky,
              ),
              const SizedBox(height: AppSpacing.md),
              _ChipGroup(
                title: l10n.allergies,
                values: profile.allergies,
                emptyText: l10n.noAllergiesAdded,
                color: const Color(0xFFFF8AA3),
                emptyStateKey: const ValueKey('missing-allergies-warning'),
                emptyStateStyle: _ChipGroupEmptyStateStyle.warning,
              ),
              const SizedBox(height: AppSpacing.md),
              _ChipGroup(
                title: l10n.medications,
                values: profile.medications,
                emptyText: l10n.noMedicationsAdded,
                color: AppColors.teal,
                emptyStateKey: const ValueKey('missing-medications-warning'),
                emptyStateStyle: _ChipGroupEmptyStateStyle.warning,
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _CompletionHint extends StatelessWidget {
  const _CompletionHint({required this.l10n});

  final AppLocalizations l10n;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: const Color(0xFFFFEEF2),
        borderRadius: BorderRadius.circular(AppRadius.md),
        border: Border.all(color: const Color(0xFFFFB3C3)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Padding(
            padding: EdgeInsets.only(top: 4),
            child: DecoratedBox(
              decoration: BoxDecoration(
                color: Color(0xFFFF3B5C),
                shape: BoxShape.circle,
              ),
              child: SizedBox(width: 8, height: 8),
            ),
          ),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.completeYourHealthProfile,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  l10n.addAllergiesAndMedicationsWhenAvailable,
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _SettingsSection extends StatelessWidget {
  const _SettingsSection();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _SectionTitle(l10n.settings),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              _SettingsRow(
                icon: Icons.verified_user_outlined,
                label: l10n.privacyAndConsent,
                onTap: () => _comingSoon(context),
              ),
              const Divider(height: 1, color: Color(0xFFE6EDF5)),
              _SettingsRow(
                icon: Icons.notifications_none_rounded,
                label: l10n.notificationsAndAlerts,
                onTap: () => _comingSoon(context),
              ),
              // Debug builds only; kDebugMode is const-false in release, so
              // this row is compiled out there.
              if (kDebugMode) ...[
                const Divider(height: 1, color: Color(0xFFE6EDF5)),
                _SettingsRow(
                  key: const ValueKey('profile-design-system-dev'),
                  icon: Icons.palette_outlined,
                  label: l10n.designSystemDev,
                  onTap: () => context.push(AppRoutes.devDesignSystem),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }
}

class _SettingsRow extends StatelessWidget {
  const _SettingsRow({
    required this.icon,
    required this.label,
    required this.onTap,
    super.key,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: Colors.transparent,
      child: ListTile(
        onTap: onTap,
        leading: Icon(icon, color: AppColors.textSecondary),
        title: Text(
          label,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        trailing: const Icon(
          Icons.chevron_right_rounded,
          color: AppColors.textSecondary,
        ),
      ),
    );
  }
}

class _LanguageSection extends StatelessWidget {
  const _LanguageSection();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final isArabic = Directionality.of(context) == TextDirection.rtl;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _SectionTitle(l10n.language),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Row(
            children: [
              Expanded(
                child: _LanguageChoice(
                  label: l10n.languageEnglish,
                  isSelected: !isArabic,
                  onTap: () => _comingSoon(context),
                ),
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: _LanguageChoice(
                  label: l10n.languageArabic,
                  isSelected: isArabic,
                  onTap: () => _comingSoon(context),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _LanguageChoice extends StatelessWidget {
  const _LanguageChoice({
    required this.label,
    required this.isSelected,
    required this.onTap,
  });

  final String label;
  final bool isSelected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: isSelected
          ? AppColors.sky.withValues(alpha: 0.09)
          : AppColors.background,
      borderRadius: BorderRadius.circular(AppRadius.md),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(AppRadius.md),
        child: Container(
          height: 48,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(AppRadius.md),
            border: Border.all(
              color: isSelected ? AppColors.sky : const Color(0xFFE2EAF4),
              width: isSelected ? 2 : 1,
            ),
          ),
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.titleSmall?.copyWith(
              color: isSelected ? AppColors.blue : AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
      ),
    );
  }
}

class _SignOutButton extends ConsumerStatefulWidget {
  const _SignOutButton();

  @override
  ConsumerState<_SignOutButton> createState() => _SignOutButtonState();
}

class _SignOutButtonState extends ConsumerState<_SignOutButton> {
  bool _isSigningOut = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return SizedBox(
      height: 56,
      child: OutlinedButton.icon(
        key: const ValueKey('profile-sign-out-button'),
        onPressed: _isSigningOut ? null : _signOut,
        style: OutlinedButton.styleFrom(
          foregroundColor: const Color(0xFFE91E63),
          backgroundColor: const Color(0xFFFFE8EF),
          side: const BorderSide(color: Color(0xFFFF9FBA)),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        icon: _isSigningOut
            ? const SizedBox(
                width: 18,
                height: 18,
                child: CircularProgressIndicator(strokeWidth: 2),
              )
            : const Icon(Icons.logout_rounded),
        label: Text(
          l10n.signOut,
          style: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
    );
  }

  Future<void> _signOut() async {
    setState(() => _isSigningOut = true);

    try {
      await ref.read(profileControllerProvider.notifier).signOut();
      if (!mounted) {
        return;
      }
      context.go(AppRoutes.splash);
    } on Object {
      if (!mounted) {
        return;
      }
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(AppLocalizations.of(context).authErrorDefault)),
      );
    } finally {
      if (mounted) {
        setState(() => _isSigningOut = false);
      }
    }
  }
}

class _InfoRow extends StatelessWidget {
  const _InfoRow({
    required this.label,
    required this.value,
    this.showDivider = true,
  });

  final String label;
  final String value;
  final bool showDivider;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(vertical: AppSpacing.sm),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  label,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.textSecondary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              Flexible(
                child: Text(
                  value,
                  textAlign: TextAlign.end,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
        ),
        if (showDivider) const Divider(height: 1, color: Color(0xFFE6EDF5)),
      ],
    );
  }
}

class _ChipGroup extends StatelessWidget {
  const _ChipGroup({
    required this.title,
    required this.values,
    required this.emptyText,
    required this.color,
    this.emptyStateKey,
    this.emptyStateStyle = _ChipGroupEmptyStateStyle.subtle,
  });

  final String title;
  final List<String> values;
  final String emptyText;
  final Color color;
  final Key? emptyStateKey;
  final _ChipGroupEmptyStateStyle emptyStateStyle;

  @override
  Widget build(BuildContext context) {
    final cleanValues = values
        .map((value) => value.trim())
        .where((value) => value.isNotEmpty)
        .toList(growable: false);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          title.toUpperCase(),
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        if (cleanValues.isEmpty)
          _ChipGroupEmptyText(
            key: emptyStateKey,
            text: emptyText,
            style: emptyStateStyle,
          )
        else
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final value in cleanValues) _ProfileChip(value, color),
            ],
          ),
      ],
    );
  }
}

enum _ChipGroupEmptyStateStyle { subtle, warning }

class _ChipGroupEmptyText extends StatelessWidget {
  const _ChipGroupEmptyText({
    super.key,
    required this.text,
    required this.style,
  });

  final String text;
  final _ChipGroupEmptyStateStyle style;

  @override
  Widget build(BuildContext context) {
    final textStyle = Theme.of(context).textTheme.bodySmall?.copyWith(
      color: style == _ChipGroupEmptyStateStyle.warning
          ? AppColors.error
          : AppColors.textSecondary,
      fontWeight: style == _ChipGroupEmptyStateStyle.warning
          ? FontWeight.w700
          : FontWeight.w600,
    );

    if (style == _ChipGroupEmptyStateStyle.subtle) {
      return Text(text, style: textStyle);
    }

    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.md,
        vertical: AppSpacing.sm,
      ),
      decoration: BoxDecoration(
        color: AppColors.error.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(18),
      ),
      child: Text(text, style: textStyle),
    );
  }
}

class _ProfileChip extends StatelessWidget {
  const _ProfileChip(this.label, this.color);

  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.md,
        vertical: AppSpacing.sm,
      ),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.18),
        borderRadius: BorderRadius.circular(18),
      ),
      child: Text(
        label,
        style: Theme.of(context).textTheme.bodySmall?.copyWith(
          color: Color.alphaBlend(color.withValues(alpha: 0.65), AppColors.ink),
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

class _ProfileLoading extends StatelessWidget {
  const _ProfileLoading();

  @override
  Widget build(BuildContext context) {
    return const Center(child: CircularProgressIndicator());
  }
}

class _ProfileError extends StatelessWidget {
  const _ProfileError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Center(
      child: Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.cloud_off_rounded,
              color: AppColors.textSecondary,
              size: 48,
            ),
            const SizedBox(height: AppSpacing.md),
            Text(
              l10n.unableToLoadProfile,
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            FilledButton.icon(
              onPressed: onRetry,
              icon: const Icon(Icons.refresh_rounded),
              label: Text(l10n.retry),
            ),
          ],
        ),
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({
    required this.child,
    this.padding = const EdgeInsets.all(AppSpacing.md),
  });

  final Widget child;
  final EdgeInsetsGeometry padding;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: padding,
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle(this.title);

  final String title;

  @override
  Widget build(BuildContext context) {
    return Text(
      title,
      style: Theme.of(context).textTheme.titleMedium?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w700,
      ),
    );
  }
}

String _initialFrom(String fullName) {
  final trimmed = fullName.trim();
  if (trimmed.isEmpty) {
    return '?';
  }

  return String.fromCharCode(trimmed.runes.first).toUpperCase();
}

String _formatGender(String value, AppLocalizations l10n) {
  final normalized = value.trim().toUpperCase();
  if (normalized.isEmpty) {
    return l10n.notProvided;
  }
  if (normalized == 'MALE') {
    return l10n.male;
  }
  if (normalized == 'FEMALE') {
    return l10n.female;
  }

  return value.trim();
}

String _formatMeasurement(double? value, String unit, AppLocalizations l10n) {
  if (value == null) {
    return l10n.notProvided;
  }

  final rounded = value.roundToDouble() == value
      ? value.toInt().toString()
      : value.toStringAsFixed(1);
  return '$rounded $unit';
}

void _comingSoon(BuildContext context) {
  ScaffoldMessenger.of(context).showSnackBar(
    SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
  );
}
