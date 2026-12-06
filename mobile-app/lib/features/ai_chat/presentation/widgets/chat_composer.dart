import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';

/// Longest question the backend accepts.
const int chatMaxCharacters = 4000;

/// The character counter appears from this length on.
const int _counterFrom = 3800;

/// Floating chat composer: a white rounded bar with a multi-line field
/// (1–5 lines, then it scrolls) and a round send button, and the medical
/// disclaimer under it. The bar gets a brand outline and focus ring while
/// focused or filled. The field's direction follows what is typed.
class ChatComposer extends StatefulWidget {
  const ChatComposer({
    required this.controller,
    required this.focusNode,
    required this.busy,
    required this.onSend,
    this.sending = false,
    this.onChanged,
    super.key,
  });

  final TextEditingController controller;
  final FocusNode focusNode;

  /// Sending is not possible right now (a question is being sent, its
  /// outcome is uncertain, or the conversation is loading).
  final bool busy;

  /// A question is being sent: the button shows a progress ring.
  final bool sending;
  final VoidCallback onSend;
  final VoidCallback? onChanged;

  /// Send arrow; points toward the end edge (mirrored in RTL).
  static const IconData sendIcon = Icons.arrow_forward_rounded;

  static const double sendButtonSize = 44;

  @override
  State<ChatComposer> createState() => _ChatComposerState();
}

class _ChatComposerState extends State<ChatComposer> {
  @override
  void initState() {
    super.initState();
    widget.focusNode.addListener(_refresh);
    widget.controller.addListener(_refresh);
  }

  @override
  void didUpdateWidget(ChatComposer oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.focusNode != widget.focusNode) {
      oldWidget.focusNode.removeListener(_refresh);
      widget.focusNode.addListener(_refresh);
    }
    if (oldWidget.controller != widget.controller) {
      oldWidget.controller.removeListener(_refresh);
      widget.controller.addListener(_refresh);
    }
  }

  @override
  void dispose() {
    widget.focusNode.removeListener(_refresh);
    widget.controller.removeListener(_refresh);
    super.dispose();
  }

  void _refresh() {
    if (mounted) setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = widget.controller.text;
    final count = text.trim().length;
    final canSend = !widget.busy && count > 0 && count <= chatMaxCharacters;
    final active = widget.focusNode.hasFocus || text.isNotEmpty;
    final radius = BorderRadius.circular(AppRadius.xl);

    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (count > _counterFrom)
          Padding(
            padding: const EdgeInsetsDirectional.only(end: 12, bottom: 6),
            child: Text(
              '${l10n.chatCharacters}: '
              '${bidiLtrIsolate('$count/$chatMaxCharacters')}',
              key: const ValueKey('chat-composer-counter'),
              textAlign: TextAlign.end,
              style: AppTextStyles.caption.copyWith(
                color: count > chatMaxCharacters
                    ? AppColors.highText
                    : AppColors.brand,
              ),
            ),
          ),
        AnimatedContainer(
          key: const ValueKey('chat-composer'),
          duration: const Duration(milliseconds: 160),
          padding: const EdgeInsetsDirectional.fromSTEB(6, 7, 7, 7),
          decoration: BoxDecoration(
            color: AppColors.surface,
            borderRadius: radius,
            border: Border.all(
              color: active ? AppColors.brandFocus : AppColors.border,
            ),
            boxShadow: active
                ? AppShadows.elevatedFocused
                : AppShadows.elevated,
          ),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Expanded(
                child: TextField(
                  key: const ValueKey('chat-composer-field'),
                  controller: widget.controller,
                  focusNode: widget.focusNode,
                  onChanged: (_) => widget.onChanged?.call(),
                  minLines: 1,
                  maxLines: 5,
                  maxLength: chatMaxCharacters + 1,
                  keyboardType: TextInputType.multiline,
                  textCapitalization: TextCapitalization.sentences,
                  textDirection: text.trim().isEmpty
                      ? null
                      : bidiContentDirection(
                          text,
                          fallback: Directionality.of(context),
                        ),
                  style: AppTextStyles.body,
                  buildCounter:
                      (
                        _, {
                        required currentLength,
                        required isFocused,
                        maxLength,
                      }) => null,
                  decoration: InputDecoration(
                    hintText: l10n.chatPlaceholder,
                    hintStyle: AppTextStyles.body.copyWith(
                      color: AppColors.textTertiary,
                    ),
                    filled: false,
                    border: InputBorder.none,
                    enabledBorder: InputBorder.none,
                    focusedBorder: InputBorder.none,
                    isDense: true,
                    contentPadding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 12,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              _SendButton(
                enabled: canSend,
                sending: widget.sending,
                tooltip: l10n.chatSend,
                onPressed: widget.onSend,
              ),
            ],
          ),
        ),
        const SizedBox(height: 8),
        Text(
          l10n.chatDisclaimer,
          key: const ValueKey('chat-disclaimer'),
          textAlign: TextAlign.center,
          style: AppTextStyles.micro.copyWith(color: AppColors.textTertiary),
        ),
      ],
    );
  }
}

/// 44 round send button: the AI gradient with a white arrow when enabled,
/// neutral when disabled, a progress ring while sending.
class _SendButton extends StatelessWidget {
  const _SendButton({
    required this.enabled,
    required this.sending,
    required this.tooltip,
    required this.onPressed,
  });

  final bool enabled;
  final bool sending;
  final String tooltip;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    final lit = enabled || sending;
    return Tooltip(
      message: tooltip,
      excludeFromSemantics: true,
      child: Semantics(
        button: true,
        enabled: enabled,
        label: tooltip,
        excludeSemantics: true,
        onTap: enabled ? onPressed : null,
        child: AnimatedContainer(
          key: const ValueKey('chat-send-button'),
          duration: const Duration(milliseconds: 160),
          width: ChatComposer.sendButtonSize,
          height: ChatComposer.sendButtonSize,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: lit ? null : AppColors.neutralTint,
            gradient: lit ? AppGradients.askButton : null,
            boxShadow: enabled ? AppShadows.logo : null,
          ),
          child: Material(
            type: MaterialType.transparency,
            shape: const CircleBorder(),
            clipBehavior: Clip.antiAlias,
            child: InkWell(
              onTap: enabled ? onPressed : null,
              customBorder: const CircleBorder(),
              child: Center(
                child: sending
                    ? const SizedBox.square(
                        key: ValueKey('chat-send-progress'),
                        dimension: 18,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          color: AppColors.onDark,
                        ),
                      )
                    : Icon(
                        ChatComposer.sendIcon,
                        size: 20,
                        color: enabled
                            ? AppColors.onDark
                            : AppColors.neutralMark,
                      ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
