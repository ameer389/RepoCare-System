import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_formatting.dart';
import '../../data/models/alert_response.dart';
import '../alert_presentation.dart';

/// One alert: reason tile (with a brand dot while unread) · title · one
/// plain sentence · severity and time · the action, and an overflow menu
/// to dismiss. The whole row opens the alert.
///
/// Unread rows get a very light brand fill; read rows are white. The alert
/// a push notification pointed at ([isHighlighted]) gets a brand outline.
class AlertRow extends StatelessWidget {
  const AlertRow({
    required this.alert,
    required this.now,
    required this.onOpen,
    required this.onDismiss,
    this.isMutating = false,
    this.isHighlighted = false,
    super.key,
  });

  final AlertResponse alert;

  /// Clock for the relative time.
  final DateTime now;
  final VoidCallback onOpen;
  final VoidCallback onDismiss;

  /// A status update for this alert is in flight: taps are ignored and the
  /// menu shows a spinner.
  final bool isMutating;
  final bool isHighlighted;

  /// Fill of an unread row: the brand tint, lightened toward white.
  static final Color unreadFill = Color.alphaBlend(
    AppColors.brandTint.withValues(alpha: 0.6),
    AppColors.surface,
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final presentation = alertPresentation(alert, l10n);
    final unread = alert.isUnread;
    final fill = unread ? unreadFill : AppColors.surface;
    final radius = BorderRadius.circular(AppRadius.lg);
    final id = alert.alertId;

    return DecoratedBox(
      key: ValueKey('alert-card-$id'),
      decoration: BoxDecoration(
        borderRadius: radius,
        boxShadow: AppShadows.card,
      ),
      child: Material(
        color: fill,
        surfaceTintColor: Colors.transparent,
        clipBehavior: Clip.antiAlias,
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(
            color: isHighlighted
                ? AppColors.brand
                : unread
                ? AppColors.brandTintBorder
                : AppColors.border,
            width: isHighlighted ? 1.5 : 1,
          ),
        ),
        child: InkWell(
          onTap: isMutating ? null : onOpen,
          child: Padding(
            padding: const EdgeInsetsDirectional.fromSTEB(14, 14, 4, 10),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _ReasonTile(
                  alertId: id,
                  presentation: presentation,
                  unread: unread,
                  dotBorder: fill,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        presentation.title,
                        key: ValueKey('alert-title-$id'),
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: unread
                            ? AppTextStyles.itemTitle
                            : AppTextStyles.itemTitle.copyWith(
                                fontWeight: FontWeight.w500,
                                color: AppColors.textBody,
                              ),
                      ),
                      if (presentation.message != null) ...[
                        const SizedBox(height: 2),
                        Text(
                          presentation.message!,
                          key: ValueKey('alert-message-$id'),
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: AppTextStyles.bodySmall.copyWith(
                            color: AppColors.textSecondary,
                          ),
                        ),
                      ],
                      const SizedBox(height: 8),
                      _MetaLine(alert: alert, now: now),
                      if (presentation.actionLabel != null)
                        _ActionLink(
                          key: ValueKey('alert-action-$id'),
                          label: presentation.actionLabel!,
                          onPressed: isMutating ? null : onOpen,
                        ),
                    ],
                  ),
                ),
                const SizedBox(width: 2),
                _OverflowMenu(
                  alertId: id,
                  isMutating: isMutating,
                  onDismiss: onDismiss,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// The reason's icon tile, with a brand dot at its top-start corner while
/// the alert is unread.
class _ReasonTile extends StatelessWidget {
  const _ReasonTile({
    required this.alertId,
    required this.presentation,
    required this.unread,
    required this.dotBorder,
  });

  final String alertId;
  final AlertPresentation presentation;
  final bool unread;
  final Color dotBorder;

  @override
  Widget build(BuildContext context) {
    return Stack(
      clipBehavior: Clip.none,
      children: [
        AppIconTile(
          key: ValueKey('alert-icon-$alertId'),
          icon: presentation.icon,
          color: presentation.color,
          tint: presentation.tint,
          size: 40,
          iconSize: 20,
        ),
        if (unread)
          PositionedDirectional(
            top: -3,
            start: -3,
            child: Container(
              key: ValueKey('alert-unread-dot-$alertId'),
              width: 11,
              height: 11,
              decoration: BoxDecoration(
                color: AppColors.brand,
                shape: BoxShape.circle,
                border: Border.all(color: dotBorder, width: 2),
              ),
            ),
          ),
      ],
    );
  }
}

/// Severity chip (or the "Unsupported" badge), the "Dismissed" chip when
/// listed, and the localized relative time.
class _MetaLine extends StatelessWidget {
  const _MetaLine({required this.alert, required this.now});

  final AlertResponse alert;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final severityLabel = alertSeverityLabel(alert.severity, l10n);
    return Wrap(
      spacing: 8,
      runSpacing: 4,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        if (alertIsUnsupportedReport(alert))
          AppStatusChip.neutral(
            key: const ValueKey('alert-unsupported-badge'),
            label: l10n.unsupported,
            dense: true,
          )
        else if (severityLabel != null)
          AppStatusChip(
            key: ValueKey('alert-severity-${alert.severity.apiValue}'),
            tone: alertSeverityTone(alert.severity),
            label: severityLabel,
            dense: true,
          ),
        if (alert.status == AlertStatus.dismissed)
          AppStatusChip.neutral(
            key: ValueKey('alert-status-${alert.status.apiValue}'),
            label: l10n.dismissed,
            dense: true,
          ),
        Text(
          bidiIsolate(
            dashboardRelativeTime(alert.createdAt.toLocal(), now, l10n),
          ),
          key: ValueKey('alert-time-${alert.alertId}'),
          style: AppTextStyles.caption.copyWith(color: AppColors.textTertiary),
        ),
      ],
    );
  }
}

/// Small brand text button with a forward arrow ("View report →").
class _ActionLink extends StatelessWidget {
  const _ActionLink({required this.label, required this.onPressed, super.key});

  final String label;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: AlignmentDirectional.centerStart,
      child: TextButton.icon(
        onPressed: onPressed,
        // Forward arrow mirrors in RTL (matchTextDirection), so it always
        // points toward the end edge.
        icon: const Icon(Icons.arrow_forward_rounded, size: 16),
        iconAlignment: IconAlignment.end,
        label: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis),
        style: TextButton.styleFrom(
          foregroundColor: AppColors.brand,
          textStyle: AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
          // Text lines up with the title above; the tap target stays 32 high.
          padding: const EdgeInsetsDirectional.only(end: 8),
          minimumSize: const Size(44, 32),
          tapTargetSize: MaterialTapTargetSize.shrinkWrap,
          visualDensity: VisualDensity.compact,
        ),
      ),
    );
  }
}

enum _AlertMenuAction { dismiss }

class _OverflowMenu extends StatelessWidget {
  const _OverflowMenu({
    required this.alertId,
    required this.isMutating,
    required this.onDismiss,
  });

  final String alertId;
  final bool isMutating;
  final VoidCallback onDismiss;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    if (isMutating) {
      return const Padding(
        padding: EdgeInsets.all(12),
        child: SizedBox.square(
          dimension: 18,
          child: CircularProgressIndicator(strokeWidth: 2),
        ),
      );
    }
    return PopupMenuButton<_AlertMenuAction>(
      key: ValueKey('alert-dismiss-menu-$alertId'),
      tooltip: l10n.alertActions,
      color: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      onSelected: (_) => onDismiss(),
      itemBuilder: (_) => [
        PopupMenuItem(
          key: ValueKey('alert-dismiss-action-$alertId'),
          value: _AlertMenuAction.dismiss,
          child: Row(
            children: [
              const Icon(
                Icons.visibility_off_outlined,
                size: 20,
                color: AppColors.textSecondary,
              ),
              const SizedBox(width: 10),
              Text(l10n.dismiss, style: AppTextStyles.label),
            ],
          ),
        ),
      ],
      icon: const Icon(
        Icons.more_vert_rounded,
        size: 20,
        color: AppColors.textSecondary,
      ),
    );
  }
}
