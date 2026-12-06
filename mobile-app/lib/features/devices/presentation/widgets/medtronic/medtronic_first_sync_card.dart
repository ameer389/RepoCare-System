import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_icon_tile.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/medtronic_controller.dart';

/// A connected account whose first sync has not completed yet. With
/// automatic sync the backend does it on its own (a soft spinning ring while
/// the screen checks; the hero says "Fetching your first readings…");
/// otherwise the user is told to sync. Null when it does not apply.
Widget? medtronicFirstSyncCard(MedtronicState state, AppLocalizations l10n) {
  if (!state.status.awaitingFirstSync) {
    return null;
  }
  if (state.firstSyncPending) {
    return _FirstSyncCard(
      key: const ValueKey('medtronic-first-sync-pending'),
      text: l10n.medtronicFirstSyncPendingHint,
      leading: const _SoftSpinner(),
    );
  }
  final slow = state.firstSyncTimedOut;
  return _FirstSyncCard(
    key: ValueKey(
      slow ? 'medtronic-first-sync-slow' : 'medtronic-first-sync-manual',
    ),
    text: slow ? l10n.medtronicFirstSyncSlow : l10n.medtronicFirstSyncManual,
    leading: AppIconTile(
      icon: slow ? Icons.schedule_rounded : Icons.touch_app_outlined,
      color: slow ? AppColors.lowText : AppColors.brand,
      tint: slow ? AppColors.lowTint : AppColors.brandTint,
      size: 40,
    ),
  );
}

class _FirstSyncCard extends StatelessWidget {
  const _FirstSyncCard({required this.text, required this.leading, super.key});

  final String text;
  final Widget leading;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      liveRegion: true,
      child: AppCard(
        child: Row(
          children: [
            leading,
            const SizedBox(width: 12),
            Expanded(child: Text(text, style: AppTextStyles.bodyLong)),
          ],
        ),
      ),
    );
  }
}

/// A thin brand ring turning slowly on a brand-tint disc; a fixed ring when
/// animations are disabled.
class _SoftSpinner extends StatelessWidget {
  const _SoftSpinner();

  static const double size = 40;

  @override
  Widget build(BuildContext context) {
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    return Container(
      width: size,
      height: size,
      padding: const EdgeInsets.all(10),
      decoration: const BoxDecoration(
        color: AppColors.brandTint,
        shape: BoxShape.circle,
      ),
      child: CircularProgressIndicator(
        key: const ValueKey('medtronic-first-sync-indicator'),
        value: reduceMotion ? 0.75 : null,
        strokeWidth: 2,
        color: AppColors.brand,
        backgroundColor: AppColors.brandOutline,
      ),
    );
  }
}
