import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';

/// Page header that replaces the old blue pill headers:
/// `[back] · optional small centred title · [optional trailing action]`,
/// optionally followed by a large title + subtitle block. With no back
/// button, small title or trailing action, only the large title block is
/// shown (tab roots such as Reports).
class AppPageHeader extends StatelessWidget {
  const AppPageHeader({
    this.title,
    this.largeTitle,
    this.subtitle,
    this.trailing,
    this.showBack = true,
    this.onBack,
    this.fallbackRoute,
    this.titleKey,
    this.titleTextDirection,
    super.key,
  });

  /// Small centred title (Alexandria 15/500, secondary colour).
  final String? title;

  /// Optional key on the small title's [Text], so screens can find it.
  final Key? titleKey;

  /// Direction of the small title's own text, e.g. LTR for an English name
  /// in an Arabic screen so a long title is cut at its end. Defaults to the
  /// ambient direction.
  final TextDirection? titleTextDirection;

  /// Large title below the bar (`AppTextStyles.display`).
  final String? largeTitle;
  final String? subtitle;

  /// Usually an [AppHeaderButton].
  final Widget? trailing;
  final bool showBack;

  /// Overrides the default back behaviour.
  final VoidCallback? onBack;

  /// Where to go when there is nothing to pop.
  final String? fallbackRoute;

  /// Back icon; auto-mirrors so it always points toward the start edge.
  static const IconData backIcon = Icons.arrow_back_ios_new_rounded;

  void _handleBack(BuildContext context) {
    if (onBack != null) {
      onBack!();
      return;
    }
    final router = GoRouter.maybeOf(context);
    if (router != null && router.canPop()) {
      router.pop();
    } else if (router != null && fallbackRoute != null) {
      router.go(fallbackRoute!);
    } else {
      Navigator.maybePop(context);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const slot = AppHeaderButton.size;

    final bar = Row(
      children: [
        if (showBack)
          AppHeaderButton(
            key: const ValueKey('app-page-header-back'),
            // Start-pointing icon with matchTextDirection: Flutter mirrors
            // it in RTL, so it points right in Arabic and left in English.
            // Never swap it manually — that would flip it twice.
            icon: AppPageHeader.backIcon,
            semanticLabel: l10n.backTooltip,
            onPressed: () => _handleBack(context),
          )
        else if (title != null)
          const SizedBox(width: slot),
        Expanded(
          child: title == null
              ? const SizedBox.shrink()
              : Text(
                  title!,
                  key: titleKey,
                  textDirection: titleTextDirection,
                  textAlign: TextAlign.center,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.cardTitle.copyWith(
                    color: AppColors.textSecondary,
                  ),
                ),
        ),
        if (trailing != null)
          trailing!
        else if (title != null)
          const SizedBox(width: slot),
      ],
    );

    if (largeTitle == null && subtitle == null) return bar;

    // A tab root (no back, no small title, no action) has no bar at all:
    // the large title block starts at the top.
    final hasBar = showBack || title != null || trailing != null;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        if (hasBar) ...[bar, const SizedBox(height: 16)],
        if (largeTitle != null)
          Semantics(
            header: true,
            child: Text(largeTitle!, style: AppTextStyles.display),
          ),
        if (subtitle != null) ...[
          const SizedBox(height: 4),
          Text(subtitle!, style: AppTextStyles.bodySecondary),
        ],
      ],
    );
  }
}

/// 44×44 white square header button with a border (back, share, filter…).
class AppHeaderButton extends StatelessWidget {
  const AppHeaderButton({
    required this.icon,
    required this.semanticLabel,
    required this.onPressed,
    this.badge = false,
    this.badgeKey,
    this.dimension = size,
    super.key,
  });

  /// Default edge length.
  static const double size = 44;

  /// Compact edge length (e.g. the two actions of the AI chat header).
  static const double compactSize = 42;

  /// Edge length of this button; defaults to [size].
  final double dimension;

  /// Corner radius of the square header buttons.
  static const double radius = 14;

  final IconData icon;
  final String semanticLabel;
  final VoidCallback? onPressed;

  /// Small red dot at the top-end corner (e.g. unread alerts).
  final bool badge;

  /// Optional key on the badge dot, so callers can find it in tests.
  final Key? badgeKey;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(AppHeaderButton.radius);
    return Semantics(
      container: true,
      button: true,
      label: semanticLabel,
      excludeSemantics: true,
      onTap: onPressed,
      child: SizedBox.square(
        dimension: dimension,
        child: Material(
          color: AppColors.surface,
          shape: RoundedRectangleBorder(
            borderRadius: radius,
            side: const BorderSide(color: AppColors.border),
          ),
          child: InkWell(
            onTap: onPressed,
            borderRadius: radius,
            child: Stack(
              alignment: Alignment.center,
              children: [
                Icon(icon, size: 20, color: AppColors.ink),
                if (badge)
                  PositionedDirectional(
                    top: 9,
                    end: 10,
                    child: Container(
                      key: badgeKey,
                      width: 9,
                      height: 9,
                      decoration: BoxDecoration(
                        color: AppColors.high,
                        shape: BoxShape.circle,
                        border: Border.all(color: AppColors.surface, width: 2),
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
