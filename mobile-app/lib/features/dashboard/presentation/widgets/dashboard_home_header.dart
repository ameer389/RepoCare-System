import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../alerts/data/models/alert_response.dart';
import '../../../alerts/presentation/providers/alerts_providers.dart';

/// Home header: logo + greeting/first name at the start, alerts bell (with
/// the unread dot) and profile avatar at the end.
///
/// Uses the current auth session's display name; no extra profile call.
class DashboardHomeHeader extends ConsumerWidget {
  const DashboardHomeHeader({required this.displayName, this.now, super.key});

  final String? displayName;

  /// Clock override for tests; defaults to [DateTime.now].
  final DateTime? now;

  static const double logoSize = 42;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final alertsState = ref.watch(alertsControllerProvider);
    final hasUnreadAlerts =
        alertsState.hasValue &&
        alertsState.requireValue.alerts.any(
          (alert) => alert.status == AlertStatus.unread,
        );
    final firstName = dashboardFirstName(displayName);
    final greeting = dashboardGreeting(l10n, now ?? DateTime.now());

    return Row(
      children: [
        Container(
          width: logoSize,
          height: logoSize,
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(AppRadius.sm),
            boxShadow: AppShadows.logo,
          ),
          child: ClipRRect(
            borderRadius: BorderRadius.circular(AppRadius.sm),
            child: Image.asset(
              'assets/images/repocare_app_icon.png',
              width: logoSize,
              height: logoSize,
              fit: BoxFit.cover,
              excludeFromSemantics: true,
              errorBuilder: (_, _, _) =>
                  const ColoredBox(color: AppColors.brandTint),
            ),
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: firstName == null
              // No name: the greeting alone is the headline.
              ? Text(
                  greeting,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.headlineSmall,
                )
              : Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      greeting,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.caption,
                    ),
                    Text(
                      firstName,
                      key: const ValueKey('dashboard-header-name'),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.headlineSmall,
                    ),
                  ],
                ),
        ),
        const SizedBox(width: 8),
        AppHeaderButton(
          key: const ValueKey('dashboard-alerts-button'),
          icon: Icons.notifications_none_rounded,
          semanticLabel: l10n.alerts,
          badge: hasUnreadAlerts,
          badgeKey: const ValueKey('dashboard-unread-alerts-badge'),
          onPressed: () => context.push(AppRoutes.alerts),
        ),
        const SizedBox(width: 8),
        _AvatarButton(
          initial: firstName?.characters.first.toUpperCase(),
          semanticLabel: l10n.profile,
          onPressed: () => context.go(AppRoutes.profile),
        ),
      ],
    );
  }
}

/// Time-of-day greeting (unchanged logic from the previous header).
String dashboardGreeting(AppLocalizations l10n, DateTime now) {
  if (now.hour < 12) return l10n.goodMorning;
  if (now.hour < 17) return l10n.goodAfternoon;
  return l10n.goodEvening;
}

/// First word of the display name, or null when there is none.
String? dashboardFirstName(String? displayName) {
  final parts = (displayName ?? '')
      .trim()
      .split(RegExp(r'\s+'))
      .where((part) => part.isNotEmpty);
  return parts.isEmpty ? null : parts.first;
}

class _AvatarButton extends StatelessWidget {
  const _AvatarButton({
    required this.initial,
    required this.semanticLabel,
    required this.onPressed,
  });

  final String? initial;
  final String semanticLabel;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(AppHeaderButton.radius);
    return Semantics(
      button: true,
      label: semanticLabel,
      excludeSemantics: true,
      onTap: onPressed,
      child: SizedBox.square(
        key: const ValueKey('dashboard-avatar-button'),
        dimension: AppHeaderButton.size,
        child: Material(
          color: AppColors.brandTint,
          shape: RoundedRectangleBorder(borderRadius: radius),
          child: InkWell(
            onTap: onPressed,
            borderRadius: radius,
            child: Center(
              child: initial == null
                  ? const Icon(
                      Icons.person_outline_rounded,
                      size: 20,
                      color: AppColors.brand,
                    )
                  : Text(
                      initial!,
                      style: AppTextStyles.title.copyWith(
                        color: AppColors.brand,
                      ),
                    ),
            ),
          ),
        ),
      ),
    );
  }
}
