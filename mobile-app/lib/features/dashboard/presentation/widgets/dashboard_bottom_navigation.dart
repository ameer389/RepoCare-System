import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../profile/presentation/providers/profile_providers.dart';

// Existing tabs navigate; unfinished dashboard tabs remain safe placeholders.
enum DashboardBottomNavTab { home, reports, ask, devices, profile }

class DashboardBottomNavigation extends ConsumerWidget {
  const DashboardBottomNavigation({
    super.key,
    this.activeTab = DashboardBottomNavTab.home,
    this.showProfileBadge,
  });

  final DashboardBottomNavTab? activeTab;
  final bool? showProfileBadge;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final profileBadge =
        showProfileBadge ??
        (ref.watch(profileOptionalDetailsBadgeProvider).asData?.value ?? false);

    return Container(
      height: 74,
      padding: const EdgeInsets.all(AppSpacing.sm),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
        ),
        borderRadius: BorderRadius.circular(36),
        boxShadow: AppShadows.card,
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
          _BottomNavItem(
            label: l10n.ask,
            icon: Icons.chat_bubble_outline_rounded,
            activeIcon: Icons.chat_bubble_rounded,
            isActive: activeTab == DashboardBottomNavTab.ask,
            onTap: () => _goIfInactive(
              context,
              DashboardBottomNavTab.ask,
              AppRoutes.aiChat,
            ),
          ),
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

  static void _comingSoon(BuildContext context) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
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
    final content = Stack(
      alignment: Alignment.center,
      children: [
        Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(isActive ? activeIcon : icon, color: Colors.white, size: 24),
            const SizedBox(height: 2),
            Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.labelSmall?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w800,
              ),
            ),
          ],
        ),
        if (showBadge)
          const PositionedDirectional(
            top: 10,
            end: 15,
            child: DecoratedBox(
              key: ValueKey('profile-optional-details-badge'),
              decoration: BoxDecoration(
                color: Color(0xFFFF3B5C),
                shape: BoxShape.circle,
              ),
              child: SizedBox(width: 8, height: 8),
            ),
          ),
      ],
    );

    return Expanded(
      child: Material(
        key: ValueKey('bottom-nav-${label.toLowerCase()}-$isActive'),
        color: isActive
            ? Colors.white.withValues(alpha: 0.18)
            : Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: SizedBox.expand(child: content),
        ),
      ),
    );
  }
}
