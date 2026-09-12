import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';

// Existing tabs navigate; unfinished dashboard tabs remain safe placeholders.
class DashboardBottomNavigation extends StatelessWidget {
  const DashboardBottomNavigation({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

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
            isActive: true,
            onTap: () {},
          ),
          _BottomNavItem(
            label: l10n.reports,
            icon: Icons.description_outlined,
            activeIcon: Icons.description_rounded,
            onTap: () => context.go(AppRoutes.reports),
          ),
          _BottomNavItem(
            label: l10n.ask,
            icon: Icons.chat_bubble_outline_rounded,
            activeIcon: Icons.chat_bubble_rounded,
            onTap: () => _comingSoon(context),
          ),
          _BottomNavItem(
            label: l10n.devices,
            icon: Icons.watch_outlined,
            activeIcon: Icons.watch_rounded,
            onTap: () => _comingSoon(context),
          ),
          _BottomNavItem(
            label: l10n.profile,
            icon: Icons.person_outline_rounded,
            activeIcon: Icons.person_rounded,
            onTap: () => context.go(AppRoutes.profile),
          ),
        ],
      ),
    );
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
  });

  final String label;
  final IconData icon;
  final IconData activeIcon;
  final VoidCallback onTap;
  final bool isActive;

  @override
  Widget build(BuildContext context) {
    final content = Column(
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
    );

    return Expanded(
      child: Material(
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
