import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../profile/presentation/providers/profile_providers.dart';

// Existing tabs navigate; unfinished dashboard tabs remain safe placeholders.
enum DashboardBottomNavTab { home, reports, ask, devices, profile }

/// Floating bottom navigation: white rounded bar with Home · Reports ·
/// [raised Ask] · Devices · Profile (mirrored automatically in RTL).
///
/// Screens position it themselves (start/end [AppSpacing.navHorizontalInset],
/// bottom [AppSpacing.navBottomInset] + safe area). The widget is
/// [totalHeight] tall: the bar plus the part of the Ask button that rises
/// above it, so the whole button stays tappable.
class DashboardBottomNavigation extends ConsumerWidget {
  const DashboardBottomNavigation({
    super.key,
    this.activeTab = DashboardBottomNavTab.home,
    this.showProfileBadge,
  });

  final DashboardBottomNavTab? activeTab;
  final bool? showProfileBadge;

  static const double barHeight = AppSpacing.navBarHeight;
  static const double askLift = AppSpacing.navAskLift;

  /// Height of this widget (bar + raised Ask button overhang).
  static double get totalHeight => barHeight + askLift;

  /// Bottom padding a scroll view needs to clear the floating navigation,
  /// including the device's bottom safe area.
  static double scrollClearance(BuildContext context) {
    return AppSpacing.navClearance + MediaQuery.paddingOf(context).bottom;
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final profileBadge =
        showProfileBadge ??
        (ref.watch(profileOptionalDetailsBadgeProvider).asData?.value ?? false);

    return SizedBox(
      height: totalHeight,
      child: Stack(
        clipBehavior: Clip.none,
        alignment: Alignment.bottomCenter,
        children: [
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            height: barHeight,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 6),
              decoration: BoxDecoration(
                color: AppColors.surface,
                borderRadius: BorderRadius.circular(AppRadius.xl),
                border: Border.all(color: AppColors.border),
                boxShadow: AppShadows.elevated,
              ),
              child: Row(
                children: [
                  _BottomNavItem(
                    label: l10n.home,
                    icon: Icons.home_outlined,
                    activeIcon: Icons.home_rounded,
                    isActive: activeTab == DashboardBottomNavTab.home,
                    onTap: () => _goIfInactive(
                      context,
                      DashboardBottomNavTab.home,
                      AppRoutes.dashboard,
                    ),
                  ),
                  _BottomNavItem(
                    label: l10n.reports,
                    icon: Icons.description_outlined,
                    activeIcon: Icons.description_rounded,
                    isActive: activeTab == DashboardBottomNavTab.reports,
                    onTap: () => _goIfInactive(
                      context,
                      DashboardBottomNavTab.reports,
                      AppRoutes.reports,
                    ),
                  ),
                  const SizedBox(width: _AskButton.outerSize + 8),
                  _BottomNavItem(
                    label: l10n.devices,
                    icon: Icons.watch_outlined,
                    activeIcon: Icons.watch_rounded,
                    isActive: activeTab == DashboardBottomNavTab.devices,
                    onTap: () => _goIfInactive(
                      context,
                      DashboardBottomNavTab.devices,
                      AppRoutes.devices,
                    ),
                  ),
                  _BottomNavItem(
                    label: l10n.profile,
                    icon: Icons.person_outline_rounded,
                    activeIcon: Icons.person_rounded,
                    isActive: activeTab == DashboardBottomNavTab.profile,
                    showBadge: profileBadge,
                    onTap: () => _goIfInactive(
                      context,
                      DashboardBottomNavTab.profile,
                      AppRoutes.profile,
                    ),
                  ),
                ],
              ),
            ),
          ),
          Positioned(
            top: 0,
            child: _AskButton(
              label: l10n.ask,
              isActive: activeTab == DashboardBottomNavTab.ask,
              onTap: () => _goIfInactive(
                context,
                DashboardBottomNavTab.ask,
                AppRoutes.aiChat,
              ),
            ),
          ),
        ],
      ),
    );
  }

  void _goIfInactive(
    BuildContext context,
    DashboardBottomNavTab destination,
    String route,
  ) {
    if (activeTab == destination) {
      return;
    }

    context.go(route);
  }
}

class _AskButton extends StatelessWidget {
  const _AskButton({
    required this.label,
    required this.isActive,
    required this.onTap,
  });

  static const double innerSize = 58;
  static const double ring = 4;
  static const double outerSize = innerSize + ring * 2;

  final String label;
  final bool isActive;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: label,
      button: true,
      selected: isActive,
      excludeSemantics: true,
      onTap: onTap,
      child: Container(
        key: ValueKey('bottom-nav-${label.toLowerCase()}-$isActive'),
        width: outerSize,
        height: outerSize,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: AppColors.background,
          boxShadow: [
            if (isActive) ...[
              BoxShadow(
                color: Colors.white.withValues(alpha: 0.95),
                spreadRadius: 3,
              ),
              BoxShadow(
                color: AppColors.brandLight.withValues(alpha: 0.35),
                blurRadius: 18,
                spreadRadius: 4,
              ),
            ],
            ...AppShadows.askButton,
          ],
        ),
        padding: const EdgeInsets.all(ring),
        child: Material(
          shape: const CircleBorder(),
          clipBehavior: Clip.antiAlias,
          color: Colors.transparent,
          child: Ink(
            decoration: const BoxDecoration(
              shape: BoxShape.circle,
              gradient: AppGradients.askButton,
            ),
            child: InkWell(
              customBorder: const CircleBorder(),
              onTap: onTap,
              child: const Center(
                child: Icon(Icons.auto_awesome, color: Colors.white, size: 26),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _BottomNavItem extends StatelessWidget {
  const _BottomNavItem({
    required this.label,
    required this.icon,
    required this.activeIcon,
    required this.onTap,
    this.isActive = false,
    this.showBadge = false,
  });

  final String label;
  final IconData icon;
  final IconData activeIcon;
  final VoidCallback onTap;
  final bool isActive;
  final bool showBadge;

  @override
  Widget build(BuildContext context) {
    final color = isActive ? AppColors.brand : AppColors.textSecondary;
    final content = Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        Stack(
          clipBehavior: Clip.none,
          children: [
            Icon(isActive ? activeIcon : icon, color: color, size: 22),
            if (showBadge)
              PositionedDirectional(
                top: -2,
                end: -3,
                child: Container(
                  key: const ValueKey('profile-optional-details-badge'),
                  width: 10,
                  height: 10,
                  decoration: BoxDecoration(
                    color: AppColors.high,
                    shape: BoxShape.circle,
                    border: Border.all(color: Colors.white, width: 2),
                  ),
                ),
              ),
          ],
        ),
        const SizedBox(height: 3),
        Text(
          label,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: AppTextStyles.micro.copyWith(
            color: color,
            fontWeight: isActive ? FontWeight.w600 : FontWeight.w400,
          ),
        ),
      ],
    );

    return Expanded(
      child: Semantics(
        selected: isActive,
        child: Material(
          key: ValueKey('bottom-nav-${label.toLowerCase()}-$isActive'),
          color: Colors.transparent,
          borderRadius: BorderRadius.circular(AppRadius.md),
          child: InkWell(
            onTap: onTap,
            borderRadius: BorderRadius.circular(AppRadius.md),
            child: SizedBox.expand(child: content),
          ),
        ),
      ),
    );
  }
}
