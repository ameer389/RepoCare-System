import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../l10n/app_localizations.dart';
import 'ai_identity.dart';

/// Header of the AI chat, transparent over the page: optional back · AI
/// badge, "Ask RepoCare" and a subtitle · history and new-chat buttons.
///
/// The subtitle is the default tagline, or — when the conversation is based
/// on a report — a green dot and [reportContext] ("Based on report cbc4").
class ChatHeader extends StatelessWidget {
  const ChatHeader({
    required this.onHistory,
    required this.onNewChat,
    this.onBack,
    this.reportContext,
    super.key,
  });

  /// Shows the back button when set (the page can pop).
  final VoidCallback? onBack;
  final VoidCallback onHistory;
  final VoidCallback onNewChat;
  final String? reportContext;

  static const double badgeSize = 38;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final subtitleStyle = AppTextStyles.micro;
    return Row(
      children: [
        if (onBack != null) ...[
          AppHeaderButton(
            key: const ValueKey('chat-header-back'),
            icon: AppPageHeader.backIcon,
            semanticLabel: l10n.backTooltip,
            dimension: AppHeaderButton.compactSize,
            onPressed: onBack,
          ),
          const SizedBox(width: 10),
        ],
        const AiBadge(size: badgeSize, shadow: true),
        const SizedBox(width: 10),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisSize: MainAxisSize.min,
            children: [
              Semantics(
                header: true,
                child: Text(
                  l10n.askRepoCare,
                  key: const ValueKey('chat-header-title'),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.title.copyWith(height: 1.3),
                ),
              ),
              if (reportContext == null)
                Text(
                  l10n.chatSubtitle,
                  key: const ValueKey('chat-header-subtitle'),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: subtitleStyle,
                )
              else
                Row(
                  key: const ValueKey('chat-header-context'),
                  children: [
                    Container(
                      width: 6,
                      height: 6,
                      decoration: const BoxDecoration(
                        shape: BoxShape.circle,
                        color: AppColors.normal,
                      ),
                    ),
                    const SizedBox(width: 5),
                    Flexible(
                      child: Text(
                        reportContext!,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: subtitleStyle.copyWith(
                          color: AppColors.normalText,
                        ),
                      ),
                    ),
                  ],
                ),
            ],
          ),
        ),
        const SizedBox(width: 8),
        AppHeaderButton(
          key: const ValueKey('chat-header-history'),
          icon: Icons.history_rounded,
          semanticLabel: l10n.chatHistory,
          dimension: AppHeaderButton.compactSize,
          onPressed: onHistory,
        ),
        const SizedBox(width: 8),
        AppHeaderButton(
          key: const ValueKey('chat-header-new'),
          icon: Icons.add_rounded,
          semanticLabel: l10n.chatNew,
          dimension: AppHeaderButton.compactSize,
          onPressed: onNewChat,
        ),
      ],
    );
  }
}
