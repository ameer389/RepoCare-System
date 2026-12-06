import 'package:flutter/material.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';

/// The AI prompt row: sparkle + suggestion text (max 2 lines) + a white
/// "Ask" pill. The whole row is one button.
///
/// [onDark] = glass style for use inside an [AppHeroCard]; otherwise a
/// [AppColors.brandTint] row for white surfaces.
class AppAskBar extends StatelessWidget {
  const AppAskBar({
    required this.text,
    required this.onAsk,
    this.onDark = true,
    super.key,
  });

  final String text;
  final VoidCallback? onAsk;
  final bool onDark;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final radius = BorderRadius.circular(onDark ? 18 : 16);

    return Semantics(
      button: true,
      label: '$text, ${l10n.ask}',
      excludeSemantics: true,
      onTap: onAsk,
      child: Material(
        color: onDark
            ? AppColors.onDark.withValues(alpha: 0.08)
            : AppColors.brandTint,
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: onDark
              ? BorderSide(color: AppColors.onDark.withValues(alpha: 0.14))
              : BorderSide.none,
        ),
        child: InkWell(
          onTap: onAsk,
          borderRadius: radius,
          child: Padding(
            padding: const EdgeInsetsDirectional.fromSTEB(14, 12, 12, 12),
            child: Row(
              children: [
                Icon(
                  Icons.auto_awesome,
                  size: 20,
                  color: onDark ? AppColors.onDarkMuted : AppColors.brand,
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    text,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.bodySmall.copyWith(
                      color: onDark ? AppColors.onDark : AppColors.ink,
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 12,
                    vertical: 6,
                  ),
                  decoration: BoxDecoration(
                    color: onDark ? AppColors.onDark : AppColors.brand,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Text(
                    l10n.ask,
                    style: AppTextStyles.caption.copyWith(
                      fontWeight: FontWeight.w600,
                      color: onDark ? AppColors.brandDark : AppColors.onDark,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
