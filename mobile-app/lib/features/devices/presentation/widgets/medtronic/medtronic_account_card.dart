import 'package:flutter/material.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/medtronic_models.dart';
import '../medtronic_formatting.dart';

/// The linked Medtronic account: since when, and "Disconnect" (confirmed in
/// a dialog by the caller; stored readings are kept).
class MedtronicAccountCard extends StatelessWidget {
  const MedtronicAccountCard({
    required this.status,
    required this.now,
    required this.disconnecting,
    required this.onDisconnect,
    super.key,
  });

  final MedtronicStatus status;
  final DateTime now;
  final bool disconnecting;
  final VoidCallback? onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final since = status.connectedAt;
    return AppCard(
      key: const ValueKey('medtronic-account'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.medtronicAccountTitle, style: AppTextStyles.title),
          if (since != null) ...[
            const SizedBox(height: 2),
            Text(
              l10n.medtronicConnectedSince(
                bidiIsolate(formatReadingTime(since, now, l10n.localeName)),
              ),
              style: AppTextStyles.caption,
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('medtronic-disconnect-action'),
            label: l10n.medtronicDisconnect,
            icon: Icons.link_off_rounded,
            variant: AppButtonVariant.destructiveSoft,
            isLoading: disconnecting,
            onPressed: onDisconnect,
          ),
        ],
      ),
    );
  }
}
