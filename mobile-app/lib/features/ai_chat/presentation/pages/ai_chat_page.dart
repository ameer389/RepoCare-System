import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/chat_models.dart';
import '../chat_presentation.dart';
import '../controllers/chat_controller.dart';
import '../providers/chat_hints_provider.dart';
import '../widgets/chat_composer.dart';
import '../widgets/chat_header.dart';
import '../widgets/chat_messages.dart';
import '../widgets/chat_welcome.dart';

/// "Ask RepoCare": the AI chat. A new chat shows the welcome (orb, greeting,
/// suggestions); a conversation shows the messages. The composer floats
/// above the bottom navigation, or directly above the keyboard (the
/// navigation hides while typing).
class AiChatPage extends ConsumerStatefulWidget {
  const AiChatPage({super.key, this.sessionId, this.intent});
  final String? sessionId;
  final ChatLaunchIntent? intent;

  @override
  ConsumerState<AiChatPage> createState() => _AiChatPageState();
}

class _AiChatPageState extends ConsumerState<AiChatPage> {
  final _input = TextEditingController();
  final _inputFocus = FocusNode();
  final _scroll = ScrollController();
  int _messageCount = -1;
  bool _started = false;

  ChatController get _controller => ref.read(chatControllerProvider.notifier);

  void _activate() {
    if (_started) return;
    _started = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      if (widget.intent case final intent? when !intent.consumed) {
        intent.consumed = true;
        _startFromIntent(intent);
      } else if (widget.sessionId case final id?) {
        _controller.open(id);
      } else {
        _controller.newChat();
      }
    });
  }

  @override
  void dispose() {
    _input.dispose();
    _inputFocus.dispose();
    _scroll.dispose();
    super.dispose();
  }

  bool get _blocked {
    final chat = ref.read(chatControllerProvider);
    return chat.sending || chat.uncertain || chat.loading;
  }

  /// Starts a new conversation with [intent]'s context and sends its
  /// question: the path of launch intents and of the suggestion cards.
  void _startFromIntent(ChatLaunchIntent intent) {
    _controller.startFromIntent(intent);
    _input.text = intent.question;
    _send();
  }

  void _startSuggestion(ChatSuggestion suggestion) {
    if (_blocked) return;
    _startFromIntent(suggestion.toIntent());
  }

  /// Sends [text] in the current conversation and context (follow-ups).
  void _sendText(String text) {
    if (_blocked) return;
    _input.text = text;
    _send();
  }

  void _newChat() {
    _controller.newChat();
    _input.clear();
  }

  Future<void> _send() async {
    final text = _input.text.trim();
    if (text.isEmpty || text.length > chatMaxCharacters || _blocked) return;
    final send = _controller.send(text);
    // send() records the draft in pending state synchronously before its first await.
    final accepted = ref.read(chatControllerProvider);
    if (!accepted.sending || accepted.pending != text) {
      await send;
      return;
    }
    _input.clear();
    _inputFocus.unfocus();
    FocusManager.instance.primaryFocus?.unfocus();
    if (mounted) setState(() {});
    await send;
  }

  void _scrollAfterChange(int count) {
    if (count == _messageCount) return;
    final initial = _messageCount < 0;
    _messageCount = count;
    if (!_scroll.hasClients) return;
    final nearBottom = _scroll.position.maxScrollExtent - _scroll.offset < 180;
    if (!initial && !nearBottom) return;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _scroll.hasClients) {
        _scroll.animateTo(
          _scroll.position.maxScrollExtent,
          duration: const Duration(milliseconds: 240),
          curve: Curves.easeOut,
        );
      }
    });
  }

  void _back() {
    final router = GoRouter.maybeOf(context);
    if (router != null) {
      router.pop();
    } else {
      Navigator.maybePop(context);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    if (ref.watch(authStateChangesProvider).asData?.value != null) _activate();
    final state = ref.watch(chatControllerProvider);
    final hints = ref.watch(chatHintsProvider);
    final messages = chatVisibleMessages(state);
    _scrollAfterChange(messages.length + (state.pending == null ? 0 : 1));

    // Read above the Scaffold, which removes the keyboard inset for its body.
    final keyboardOpen = MediaQuery.viewInsetsOf(context).bottom > 0;
    final canPop =
        GoRouter.maybeOf(context)?.canPop() ?? Navigator.of(context).canPop();
    final busy = state.sending || state.uncertain;
    final welcome =
        !state.loading &&
        messages.isEmpty &&
        state.pending == null &&
        !state.sending &&
        state.error == null &&
        state.failedDraft == null;

    return Scaffold(
      extendBody: true,
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          Positioned.fill(
            child: IgnorePointer(
              child: AnimatedOpacity(
                key: const ValueKey('chat-aura'),
                opacity: welcome ? 1 : 0,
                duration: const Duration(milliseconds: 300),
                child: const DecoratedBox(
                  decoration: BoxDecoration(gradient: AppGradients.chatAura),
                ),
              ),
            ),
          ),
          Positioned.fill(
            child: SafeArea(
              bottom: false,
              child: Column(
                children: [
                  Padding(
                    padding: const EdgeInsets.fromLTRB(
                      AppSpacing.screenPadding,
                      AppSpacing.md,
                      AppSpacing.screenPadding,
                      AppSpacing.sm,
                    ),
                    child: ChatHeader(
                      onBack: canPop ? _back : null,
                      reportContext: chatReportContextLabel(state, hints, l10n),
                      onHistory: () => context.push(AppRoutes.aiChatHistory),
                      onNewChat: _newChat,
                    ),
                  ),
                  Expanded(
                    child: state.loading
                        ? const SingleChildScrollView(
                            padding: EdgeInsets.fromLTRB(
                              AppSpacing.screenPadding,
                              AppSpacing.xs,
                              AppSpacing.screenPadding,
                              AppSpacing.md,
                            ),
                            child: ChatMessagesSkeleton(),
                          )
                        : _buildList(state, messages, hints, busy),
                  ),
                  Padding(
                    padding: EdgeInsets.fromLTRB(
                      AppSpacing.navHorizontalInset,
                      AppSpacing.sm,
                      AppSpacing.navHorizontalInset,
                      keyboardOpen
                          ? 12
                          : DashboardBottomNavigation.scrollClearance(context),
                    ),
                    child: ChatComposer(
                      controller: _input,
                      focusNode: _inputFocus,
                      busy: busy || state.loading,
                      sending: state.sending,
                      onSend: _send,
                    ),
                  ),
                ],
              ),
            ),
          ),
          // Hidden while typing so the composer sits right above the
          // keyboard.
          if (!keyboardOpen)
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.ask,
              ),
            ),
        ],
      ),
    );
  }

  Widget _buildList(
    ChatState state,
    List<ChatMessage> messages,
    ChatHints hints,
    bool busy,
  ) {
    final latest = messages.isEmpty ? null : messages.last;
    final followUps =
        latest != null &&
        latest.role == 'ASSISTANT' &&
        !busy &&
        state.pending == null &&
        state.error == null;
    final welcome =
        messages.isEmpty &&
        state.pending == null &&
        !state.sending &&
        state.error == null &&
        state.failedDraft == null;

    final items = <Widget>[
      if (welcome)
        ChatWelcome(
          firstName: ref.watch(chatFirstNameProvider),
          suggestions: chatSuggestions(AppLocalizations.of(context), hints),
          onSuggestion: _startSuggestion,
        ),
      for (final message in messages)
        KeyedSubtree(
          key: ValueKey('chat-message-${message.messageId}'),
          child: message.role == 'USER'
              ? ChatUserBubble(text: message.content, time: message.createdAt)
              : Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    ChatAssistantMessage(message: message),
                    if (followUps && identical(message, latest)) ...[
                      const SizedBox(height: 10),
                      ChatFollowUps(
                        key: const ValueKey('chat-follow-ups'),
                        onSelect: _sendText,
                      ),
                    ],
                  ],
                ),
        ),
      if (state.pending != null)
        ChatUserBubble(
          key: const ValueKey('chat-pending'),
          text: state.pending!,
        ),
      if (state.sending)
        const ChatTypingIndicator(key: ValueKey('chat-typing')),
      if (state.error != null)
        ChatInlineError(
          key: const ValueKey('chat-error'),
          state: state,
          onRetry: _controller.retryFailed,
          onReload: () => widget.sessionId == null
              ? _controller.loadHistory()
              : _controller.open(widget.sessionId!),
          onNewChat: () {
            _newChat();
            if (widget.sessionId != null) context.go(AppRoutes.aiChat);
          },
        ),
    ];

    return ListView.separated(
      key: const ValueKey('chat-messages'),
      controller: _scroll,
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        welcome ? 0 : AppSpacing.xs,
        AppSpacing.screenPadding,
        AppSpacing.md,
      ),
      itemCount: items.length,
      separatorBuilder: (_, _) => const SizedBox(height: 14),
      itemBuilder: (_, index) => items[index],
    );
  }
}
