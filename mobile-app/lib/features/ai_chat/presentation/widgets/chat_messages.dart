import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/utils/markdown_text.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/chat_models.dart';
import '../chat_presentation.dart';
import '../controllers/chat_controller.dart';
import 'ai_identity.dart';
import 'chat_markdown.dart';

/// Size of the AI badge next to assistant rows.
const double _badgeSize = 28;

/// Gap between the badge and the assistant card.
const double _badgeGap = 8;

/// Where assistant content starts, measured from the start edge.
const double chatAssistantIndent = _badgeSize + _badgeGap;

/// Muted time under a message (11, tertiary).
class _MessageTime extends StatelessWidget {
  const _MessageTime(this.time);

  final DateTime time;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Text(
      bidiIsolate(chatTime(time, l10n.localeName)),
      style: AppTextStyles.micro.copyWith(color: AppColors.textTertiary),
    );
  }
}

/// The user's message: brand gradient bubble at the end edge, max ~82% wide.
/// Its text runs in its own direction ([bidiContentDirection]).
class ChatUserBubble extends StatelessWidget {
  const ChatUserBubble({required this.text, this.time, super.key});

  final String text;
  final DateTime? time;

  static const double maxWidthFactor = 0.82;

  @override
  Widget build(BuildContext context) {
    final direction = bidiContentDirection(
      text,
      fallback: Directionality.of(context),
    );
    return Column(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        LayoutBuilder(
          builder: (context, constraints) => Align(
            alignment: AlignmentDirectional.centerEnd,
            child: ConstrainedBox(
              constraints: BoxConstraints(
                maxWidth: constraints.maxWidth * maxWidthFactor,
              ),
              child: DecoratedBox(
                decoration: const BoxDecoration(
                  gradient: AppGradients.brandButton,
                  borderRadius: BorderRadiusDirectional.only(
                    topStart: Radius.circular(AppRadius.bubble),
                    topEnd: Radius.circular(AppRadius.bubble),
                    bottomStart: Radius.circular(AppRadius.bubble),
                    bottomEnd: Radius.circular(AppRadius.bubbleTail),
                  ),
                  boxShadow: AppShadows.userBubble,
                ),
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 15,
                    vertical: 12,
                  ),
                  child: Text(
                    bidiIsolateMeasurements(text),
                    textDirection: direction,
                    style: AppTextStyles.body.copyWith(
                      color: AppColors.onDark,
                      height: 1.65,
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
        if (time != null) ...[const SizedBox(height: 4), _MessageTime(time!)],
      ],
    );
  }
}

/// The 28 AI badge at the start and content filling the rest of the row.
class _AssistantRow extends StatelessWidget {
  const _AssistantRow({required this.child, this.leading});

  final Widget child;

  /// Replaces the AI badge (e.g. the error icon).
  final Widget? leading;

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.only(top: 2),
          child: leading ?? const AiBadge(size: _badgeSize),
        ),
        const SizedBox(width: _badgeGap),
        Expanded(child: child),
      ],
    );
  }
}

/// White assistant card (radius 20, start-top corner 6).
class _AssistantCard extends StatelessWidget {
  const _AssistantCard({
    required this.child,
    this.borderColor = AppColors.border,
    this.padding = const EdgeInsets.symmetric(horizontal: 15, vertical: 14),
  });

  final Widget child;
  final Color borderColor;
  final EdgeInsetsGeometry padding;

  static const radius = BorderRadiusDirectional.only(
    topStart: Radius.circular(AppRadius.bubbleTail),
    topEnd: Radius.circular(AppRadius.bubble),
    bottomStart: Radius.circular(AppRadius.bubble),
    bottomEnd: Radius.circular(AppRadius.bubble),
  );

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: padding,
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: radius,
        border: Border.all(color: borderColor),
      ),
      child: child,
    );
  }
}

/// An assistant answer: AI badge · white card with the Markdown answer in
/// its own direction; under the card the context reference chips (start)
/// and the time and copy button (end).
class ChatAssistantMessage extends StatelessWidget {
  const ChatAssistantMessage({required this.message, super.key});

  final ChatMessage message;

  Future<void> _copy(BuildContext context) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.maybeOf(context);
    await Clipboard.setData(
      ClipboardData(text: stripMarkdown(message.content, singleLine: false)),
    );
    messenger
      ?..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(l10n.chatReplyCopied)));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final references = [
      for (final r in message.contextReferences)
        if (r.label.trim().isNotEmpty) r,
    ];
    final direction = bidiContentDirection(
      message.content,
      fallback: Directionality.of(context),
    );
    return _AssistantRow(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _AssistantCard(
            child: Directionality(
              textDirection: direction,
              child: ChatMarkdown(message.content),
            ),
          ),
          const SizedBox(height: 8),
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Expanded(
                child: references.isEmpty
                    ? const SizedBox.shrink()
                    : Semantics(
                        container: true,
                        label: l10n.chatSources,
                        child: Wrap(
                          spacing: 6,
                          runSpacing: 6,
                          children: [
                            for (var i = 0; i < references.length; i++)
                              ChatReferenceChip(
                                key: ValueKey(
                                  'chat-reference-${message.messageId}-$i',
                                ),
                                reference: references[i],
                              ),
                          ],
                        ),
                      ),
              ),
              if (message.createdAt != null) ...[
                const SizedBox(width: 8),
                _MessageTime(message.createdAt!),
              ],
              SizedBox.square(
                dimension: 36,
                child: IconButton(
                  key: ValueKey('chat-copy-${message.messageId}'),
                  tooltip: l10n.chatCopyReply,
                  padding: EdgeInsets.zero,
                  iconSize: 17,
                  color: AppColors.textTertiary,
                  onPressed: () => _copy(context),
                  icon: const Icon(Icons.copy_rounded),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

/// A context reference under an answer: brand-tint pill with an icon by
/// context type and the isolated label. Report references open the report.
class ChatReferenceChip extends StatelessWidget {
  const ChatReferenceChip({required this.reference, super.key});

  final ChatContextReference reference;

  @override
  Widget build(BuildContext context) {
    final id = reference.contextId;
    final opensReport =
        chatReportContextTypes.contains(reference.contextType.toUpperCase()) &&
        id != null &&
        id.isNotEmpty;
    final radius = BorderRadius.circular(AppRadius.sm);
    return Material(
      color: AppColors.brandTint,
      borderRadius: radius,
      child: InkWell(
        borderRadius: radius,
        onTap: opensReport
            ? () => context.push(AppRoutes.reportDetails(id))
            : null,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(
                chatContextIcon(reference.contextType),
                size: 13,
                color: AppColors.brandDark,
              ),
              const SizedBox(width: 5),
              Flexible(
                child: Text(
                  bidiIsolate(reference.label.trim()),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.caption.copyWith(
                    color: AppColors.brandDark,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Follow-up questions after the latest answer: white chips with a brand
/// outline, aligned with the answer card.
class ChatFollowUps extends StatelessWidget {
  const ChatFollowUps({required this.onSelect, super.key});

  final ValueChanged<String> onSelect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final questions = [l10n.chatFollowUpSimpler, l10n.chatFollowUpDoctor];
    final radius = BorderRadius.circular(AppRadius.md);
    return Padding(
      padding: const EdgeInsetsDirectional.only(start: chatAssistantIndent),
      child: Wrap(
        spacing: 6,
        runSpacing: 6,
        children: [
          for (var i = 0; i < questions.length; i++)
            Material(
              key: ValueKey('chat-follow-up-$i'),
              color: AppColors.surface,
              shape: RoundedRectangleBorder(
                borderRadius: radius,
                side: const BorderSide(color: AppColors.brandOutline),
              ),
              child: InkWell(
                borderRadius: radius,
                onTap: () => onSelect(questions[i]),
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 12,
                    vertical: 7,
                  ),
                  child: Text(questions[i], style: AppTextStyles.bodySmall),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

/// "RepoCare is preparing a reply…": AI badge and a small card with three
/// pulsing dots (still with reduced motion).
class ChatTypingIndicator extends StatefulWidget {
  const ChatTypingIndicator({super.key});

  static const cycle = Duration(milliseconds: 1200);

  @override
  State<ChatTypingIndicator> createState() => _ChatTypingIndicatorState();
}

class _ChatTypingIndicatorState extends State<ChatTypingIndicator>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: ChatTypingIndicator.cycle,
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (reduceMotion) {
      _controller
        ..stop()
        ..value = 0;
    } else if (!_controller.isAnimating) {
      _controller.repeat();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    return Semantics(
      liveRegion: true,
      label: l10n.chatTyping,
      excludeSemantics: true,
      child: _AssistantRow(
        child: Align(
          alignment: AlignmentDirectional.centerStart,
          child: _AssistantCard(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                for (var i = 0; i < 3; i++)
                  AnimatedBuilder(
                    animation: _controller,
                    builder: (context, _) {
                      // Each dot peaks a third of a cycle after the previous.
                      final phase = (_controller.value - i / 3) % 1;
                      final wave = reduceMotion
                          ? 0.6
                          : (phase < 0.5 ? phase * 2 : (1 - phase) * 2);
                      return Container(
                        margin: const EdgeInsetsDirectional.only(end: 4),
                        width: 6,
                        height: 6,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: AppColors.brand.withValues(
                            alpha: 0.3 + 0.7 * wave,
                          ),
                        ),
                      );
                    },
                  ),
                const SizedBox(width: 6),
                Flexible(
                  child: Text(l10n.chatTyping, style: AppTextStyles.caption),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Localized message of a chat failure.
String chatFailureMessage(ChatFailure? failure, AppLocalizations l10n) {
  return switch (failure) {
    ChatFailure.auth => l10n.chatAuthError,
    ChatFailure.missing => l10n.chatMissing,
    ChatFailure.validation => l10n.chatValidation,
    ChatFailure.capacity => l10n.chatCapacity,
    ChatFailure.generation => l10n.chatGenerationError,
    ChatFailure.timeout => l10n.chatTimeout,
    ChatFailure.network => l10n.chatNetworkError,
    _ => l10n.chatUnknownError,
  };
}

/// Compact inline error aligned like an answer: error icon, the message,
/// the failed question (kept for recovery) and the action: "Check
/// conversation status" when the send is uncertain, "Retry" when it failed,
/// or a reload when nothing was being sent.
class ChatInlineError extends StatelessWidget {
  const ChatInlineError({
    required this.state,
    required this.onRetry,
    required this.onReload,
    required this.onNewChat,
    super.key,
  });

  final ChatState state;
  final VoidCallback onRetry;
  final VoidCallback onReload;
  final VoidCallback onNewChat;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final draft = state.failedDraft;
    return _AssistantRow(
      leading: Container(
        width: _badgeSize,
        height: _badgeSize,
        decoration: const BoxDecoration(
          shape: BoxShape.circle,
          color: AppColors.highTint,
        ),
        child: const Icon(
          Icons.error_outline_rounded,
          size: 16,
          color: AppColors.highText,
        ),
      ),
      child: _AssistantCard(
        borderColor: AppColors.highTintBorder,
        padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              chatFailureMessage(state.error, l10n),
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textBody,
              ),
            ),
            if (draft != null) ...[
              const SizedBox(height: 6),
              Text(
                bidiIsolateMeasurements(draft),
                maxLines: 3,
                overflow: TextOverflow.ellipsis,
                textDirection: bidiContentDirection(
                  draft,
                  fallback: Directionality.of(context),
                ),
                style: AppTextStyles.bodySmall.copyWith(
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                AppButton(
                  key: const ValueKey('chat-error-action'),
                  label: state.uncertain ? l10n.chatCheckStatus : l10n.retry,
                  icon: Icons.refresh_rounded,
                  variant: AppButtonVariant.soft,
                  dense: true,
                  expand: false,
                  onPressed: draft == null ? onReload : onRetry,
                ),
                if (state.error == ChatFailure.capacity)
                  AppButton(
                    key: const ValueKey('chat-error-new-chat'),
                    label: l10n.chatNew,
                    icon: Icons.add_rounded,
                    variant: AppButtonVariant.secondary,
                    dense: true,
                    expand: false,
                    onPressed: onNewChat,
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// Placeholder while a conversation loads: three alternating rows.
class ChatMessagesSkeleton extends StatelessWidget {
  const ChatMessagesSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    Widget assistant(double height) => Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const AppSkeleton.circle(size: _badgeSize),
        const SizedBox(width: _badgeGap),
        Expanded(
          child: AppSkeleton.box(width: double.infinity, height: height),
        ),
      ],
    );
    return Column(
      key: const ValueKey('chat-loading-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const Align(
          alignment: AlignmentDirectional.centerEnd,
          child: FractionallySizedBox(
            widthFactor: 0.62,
            child: AppSkeleton.box(width: double.infinity, height: 46),
          ),
        ),
        const SizedBox(height: 14),
        assistant(112),
        const SizedBox(height: 14),
        const Align(
          alignment: AlignmentDirectional.centerEnd,
          child: FractionallySizedBox(
            widthFactor: 0.48,
            child: AppSkeleton.box(width: double.infinity, height: 46),
          ),
        ),
      ],
    );
  }
}
