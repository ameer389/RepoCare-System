import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/google_health_models.dart';

/// The linked Google Health account: since when, what is shared with
/// RepoCare, and "Disconnect" (confirmed in a dialog by the caller).
class GoogleHealthAccountCard extends StatelessWidget {
  const GoogleHealthAccountCard({
    required this.status,
    required this.disconnecting,
    required this.onDisconnect,
    super.key,
  });

  final GoogleHealthStatus status;
  final bool disconnecting;
  final VoidCallback? onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final connectedAt = status.connectedAt;
    final scopes = [
      for (final scope in status.grantedScopes) ?_scopeLabel(scope, l10n),
    ];

    return AppCard(
      key: const ValueKey('google-health-account'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.googleHealthAccountTitle, style: AppTextStyles.title),
          if (connectedAt != null) ...[
            const SizedBox(height: 2),
            Text(
              l10n.googleHealthConnectedSince(
                bidiIsolate(
                  intl.DateFormat.yMMMd(
                    l10n.localeName,
                  ).format(connectedAt.toLocal()),
                ),
              ),
              style: AppTextStyles.caption,
            ),
          ],
          if (scopes.isNotEmpty) ...[
            const SizedBox(height: 12),
            Text(
              l10n.googleHealthSharedWithRepoCare,
              style: AppTextStyles.caption,
            ),
            const SizedBox(height: 6),
            Wrap(
              spacing: 6,
              runSpacing: 6,
              children: [
                for (final label in scopes)
                  AppStatusChip.info(label: label, dense: true),
              ],
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('google-health-disconnect'),
            label: l10n.googleHealthDisconnect,
            icon: Icons.link_off_rounded,
            variant: AppButtonVariant.destructiveSoft,
            isLoading: disconnecting,
            onPressed: onDisconnect,
          ),
        ],
      ),
    );
  }

  static String? _scopeLabel(String scope, AppLocalizations l10n) {
    if (scope.contains('activity_and_fitness')) {
      return l10n.googleHealthScopeActivity;
    }
    if (scope.contains('health_metrics_and_measurements')) {
      return l10n.googleHealthScopeHealthMetrics;
    }
    if (scope.contains('sleep')) {
      return l10n.googleHealthScopeSleep;
    }
    return null;
  }
}
