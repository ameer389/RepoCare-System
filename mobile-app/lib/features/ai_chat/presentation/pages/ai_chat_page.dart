import 'package:flutter/material.dart';
import 'package:flutter_markdown_plus/flutter_markdown_plus.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/chat_models.dart';
import '../controllers/chat_controller.dart';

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

  @override
  void initState() {
    super.initState();
  }

  void _activate() {
    if (_started) return;
    _started = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      final controller = ref.read(chatControllerProvider.notifier);
      if (widget.intent case final intent? when !intent.consumed) {
        intent.consumed = true;
        controller.newChat();
        _input.text = intent.question;
        _send(contextType: intent.contextType, contextId: intent.contextId);
      } else if (widget.sessionId case final id?) {
        controller.open(id);
      } else {
        controller.newChat();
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

  Future<void> _send({
    String contextType = 'GENERAL',
    String? contextId,
  }) async {
    final text = _input.text.trim();
    final chat = ref.read(chatControllerProvider);
    if (text.isEmpty ||
        text.length > 4000 ||
        chat.sending ||
        chat.uncertain ||
        chat.loading) {
      return;
    }
    final send = ref
        .read(chatControllerProvider.notifier)
        .send(text, contextType: contextType, contextId: contextId);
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

  @override
  Widget build(BuildContext context) {
    final l = AppLocalizations.of(context);
    if (ref.watch(authStateChangesProvider).asData?.value != null) _activate();
    final state = ref.watch(chatControllerProvider);
    final messages =
        state.session?.messages
            .where((m) => m.role == 'USER' || m.role == 'ASSISTANT')
            .toList() ??
        const <ChatMessage>[];
    _scrollAfterChange(messages.length + (state.pending == null ? 0 : 1));
    final keyboard = MediaQuery.viewInsetsOf(context).bottom > 0;

    return Scaffold(
      backgroundColor: const Color(0xFFF2F7FD),
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 12, 16, 6),
              child: Container(
                height: 76,
                padding: const EdgeInsets.symmetric(horizontal: 8),
                decoration: BoxDecoration(
                  gradient: const LinearGradient(
                    colors: [AppColors.sky, AppColors.blue],
                  ),
                  borderRadius: BorderRadius.circular(38),
                  boxShadow: AppShadows.card,
                ),
                child: Row(
                  children: [
                    IconButton(
                      tooltip: l.backTooltip,
                      onPressed: () => context.canPop()
                          ? context.pop()
                          : context.go(AppRoutes.dashboard),
                      icon: const Icon(
                        Icons.arrow_back_ios_new_rounded,
                        color: Colors.white,
                        size: 18,
                      ),
                    ),
                    Container(
                      width: 42,
                      height: 42,
                      decoration: BoxDecoration(
                        color: Colors.white,
                        borderRadius: BorderRadius.circular(14),
                      ),
                      child: const Icon(
                        Icons.auto_awesome_rounded,
                        color: AppColors.blue,
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Text(
                            l.askRepoCare,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: Colors.white,
                              fontSize: 17,
                              fontWeight: FontWeight.w900,
                            ),
                          ),
                          Text(
                            l.chatSubtitle,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: Colors.white,
                              fontSize: 10,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ],
                      ),
                    ),
                    IconButton(
                      tooltip: l.chatNew,
                      onPressed: () {
                        ref.read(chatControllerProvider.notifier).newChat();
                        _input.clear();
                      },
                      icon: const Icon(Icons.add_rounded, color: Colors.white),
                    ),
                    IconButton(
                      tooltip: l.chatHistory,
                      onPressed: () => context.push(AppRoutes.aiChatHistory),
                      icon: const Icon(
                        Icons.history_rounded,
                        color: Colors.white,
                      ),
                    ),
                  ],
                ),
              ),
            ),
            Expanded(
              child: state.loading
                  ? const Center(child: CircularProgressIndicator())
                  : ListView.builder(
                      controller: _scroll,
                      padding: const EdgeInsets.fromLTRB(16, 16, 16, 20),
                      itemCount:
                          messages.length +
                          (state.pending == null ? 0 : 1) +
                          (state.sending ? 1 : 0) +
                          (messages.isEmpty && state.pending == null ? 1 : 0) +
                          (state.error != null ? 1 : 0) +
                          (messages.isEmpty ? 1 : 0),
                      itemBuilder: (context, index) {
                        if (index < messages.length) {
                          return _MessageBubble(message: messages[index]);
                        }
                        index -= messages.length;
                        if (messages.isEmpty && state.pending == null) {
                          if (index-- == 0) return _EmptyChat(l: l);
                        }
                        if (state.pending != null) {
                          if (index-- == 0) {
                            return _PendingBubble(state.pending!);
                          }
                        }
                        if (state.sending) {
                          if (index-- == 0) return _TypingIndicator(l: l);
                        }
                        if (state.error != null) {
                          if (index-- == 0) {
                            return _ErrorCard(
                              state: state,
                              l: l,
                              onRetry: () => ref
                                  .read(chatControllerProvider.notifier)
                                  .retryFailed(),
                              onReload: () => widget.sessionId == null
                                  ? ref
                                        .read(chatControllerProvider.notifier)
                                        .loadHistory()
                                  : ref
                                        .read(chatControllerProvider.notifier)
                                        .open(widget.sessionId!),
                            );
                          }
                        }
                        return _Suggestions(
                          l: l,
                          onSelect: (value) {
                            _input.text = value;
                            _input.selection = TextSelection.collapsed(
                              offset: value.length,
                            );
                            setState(() {});
                          },
                        );
                      },
                    ),
            ),
            _Composer(
              input: _input,
              focusNode: _inputFocus,
              sending: state.sending || state.uncertain,
              l: l,
              onChanged: () => setState(() {}),
              onSend: () => _send(),
            ),
            if (!keyboard)
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 8, 20, 12),
                child: const DashboardBottomNavigation(
                  activeTab: DashboardBottomNavTab.ask,
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _MessageBubble extends StatelessWidget {
  const _MessageBubble({required this.message});
  final ChatMessage message;

  @override
  Widget build(BuildContext context) {
    final user = message.role == 'USER';
    final rtlContent = RegExp(
      r'[\u0600-\u06FF]',
    ).hasMatch(message.content.split(RegExp(r'\s+')).take(5).join(' '));
    return Align(
      alignment: user
          ? AlignmentDirectional.centerEnd
          : AlignmentDirectional.centerStart,
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: MediaQuery.sizeOf(context).width * (user ? .81 : .87),
        ),
        child: Padding(
          padding: const EdgeInsets.only(bottom: 14),
          child: DecoratedBox(
            decoration: BoxDecoration(
              color: user ? AppColors.blue : Colors.white,
              borderRadius: BorderRadius.circular(22).copyWith(
                bottomLeft: Radius.circular(user ? 22 : 8),
                bottomRight: Radius.circular(user ? 8 : 22),
              ),
              border: user ? null : Border.all(color: const Color(0xFFDFE9F4)),
              boxShadow: AppShadows.card,
            ),
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  if (user)
                    Text(
                      message.content,
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 16,
                        height: 1.45,
                      ),
                    )
                  else
                    Directionality(
                      textDirection: rtlContent
                          ? TextDirection.rtl
                          : TextDirection.ltr,
                      child: MarkdownBody(
                        data: message.content,
                        selectable: true,
                        styleSheet:
                            MarkdownStyleSheet.fromTheme(
                              Theme.of(context),
                            ).copyWith(
                              p: const TextStyle(
                                color: Color(0xFF20344B),
                                fontSize: 16,
                                height: 1.5,
                              ),
                            ),
                        onTapLink: (_, href, _) async {
                          final uri = Uri.tryParse(href ?? '');
                          if (uri != null &&
                              (uri.scheme == 'https' || uri.scheme == 'http')) {
                            await launchUrl(
                              uri,
                              mode: LaunchMode.externalApplication,
                            );
                          }
                        },
                      ),
                    ),
                  if (!user && message.contextReferences.isNotEmpty) ...[
                    const Divider(height: 28),
                    Text(
                      AppLocalizations.of(context).chatSources.toUpperCase(),
                      style: const TextStyle(
                        color: Color(0xFF8399B2),
                        fontSize: 11,
                        fontWeight: FontWeight.w900,
                      ),
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 6,
                      runSpacing: 6,
                      children: message.contextReferences
                          .where((r) => r.label.trim().isNotEmpty)
                          .map((r) {
                            final navigable =
                                (r.contextType == 'MEDICAL_REPORT' ||
                                    r.contextType == 'REPORT_INSIGHT') &&
                                r.contextId != null &&
                                r.contextId!.isNotEmpty;
                            return ActionChip(
                              avatar: const Icon(
                                Icons.description_outlined,
                                size: 16,
                                color: AppColors.blue,
                              ),
                              label: Text(r.label),
                              onPressed: navigable
                                  ? () => context.push(
                                      AppRoutes.reportDetails(r.contextId!),
                                    )
                                  : null,
                              backgroundColor: const Color(0xFFE7F1FD),
                              side: BorderSide.none,
                              labelStyle: const TextStyle(
                                color: AppColors.blue,
                                fontWeight: FontWeight.w700,
                              ),
                            );
                          })
                          .toList(),
                    ),
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _PendingBubble extends StatelessWidget {
  const _PendingBubble(this.text);
  final String text;
  @override
  Widget build(BuildContext context) => Align(
    alignment: AlignmentDirectional.centerEnd,
    child: Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: AppColors.blue.withValues(alpha: .65),
        borderRadius: BorderRadius.circular(18),
      ),
      child: Text(text, style: const TextStyle(color: Colors.white)),
    ),
  );
}

class _TypingIndicator extends StatelessWidget {
  const _TypingIndicator({required this.l});
  final AppLocalizations l;
  @override
  Widget build(BuildContext context) => Align(
    alignment: AlignmentDirectional.centerStart,
    child: Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Chip(
        avatar: const SizedBox(
          width: 16,
          height: 16,
          child: CircularProgressIndicator(strokeWidth: 2),
        ),
        label: Text(l.chatTyping),
      ),
    ),
  );
}

class _EmptyChat extends StatelessWidget {
  const _EmptyChat({required this.l});
  final AppLocalizations l;
  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 32),
    child: Column(
      children: [
        const Icon(Icons.auto_awesome_rounded, color: AppColors.blue, size: 36),
        const SizedBox(height: 10),
        Text(
          l.chatEmpty,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.titleMedium,
        ),
        const SizedBox(height: 8),
        Text(
          l.chatDisclaimer,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ],
    ),
  );
}

class _Suggestions extends StatelessWidget {
  const _Suggestions({required this.l, required this.onSelect});
  final AppLocalizations l;
  final ValueChanged<String> onSelect;
  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Text(
          l.chatSuggested.toUpperCase(),
          style: const TextStyle(
            color: Color(0xFF8399B2),
            fontWeight: FontWeight.w900,
          ),
        ),
      ),
      for (final question in [
        l.chatSuggestionReport,
        l.chatSuggestionScore,
        l.chatSuggestionHemoglobin,
      ])
        Card(
          color: Colors.white,
          elevation: 0,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(18),
            side: const BorderSide(color: Color(0xFFDFE9F4)),
          ),
          child: ListTile(
            leading: const Icon(
              Icons.auto_awesome_outlined,
              color: AppColors.blue,
            ),
            title: Text(
              question,
              style: const TextStyle(fontWeight: FontWeight.w700),
            ),
            trailing: const Icon(Icons.chevron_right_rounded),
            onTap: () => onSelect(question),
          ),
        ),
    ],
  );
}

class _ErrorCard extends StatelessWidget {
  const _ErrorCard({
    required this.state,
    required this.l,
    required this.onRetry,
    required this.onReload,
  });
  final ChatState state;
  final AppLocalizations l;
  final VoidCallback onRetry;
  final VoidCallback onReload;
  @override
  Widget build(BuildContext context) {
    final message = switch (state.error) {
      ChatFailure.auth => l.chatAuthError,
      ChatFailure.missing => l.chatMissing,
      ChatFailure.validation => l.chatValidation,
      ChatFailure.capacity => l.chatCapacity,
      ChatFailure.generation => l.chatGenerationError,
      ChatFailure.timeout => l.chatTimeout,
      ChatFailure.network => l.chatNetworkError,
      _ => l.chatUnknownError,
    };
    return Card(
      color: const Color(0xFFFFF6F2),
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(message),
            if (state.failedDraft != null)
              Text(
                state.failedDraft!,
                maxLines: 3,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
            TextButton.icon(
              onPressed: state.failedDraft == null ? onReload : onRetry,
              icon: const Icon(Icons.refresh),
              label: Text(state.uncertain ? l.chatCheckStatus : l.retry),
            ),
            if (state.error == ChatFailure.capacity)
              TextButton(
                onPressed: () => context.go(AppRoutes.aiChat),
                child: Text(l.chatNew),
              ),
          ],
        ),
      ),
    );
  }
}

class _Composer extends StatelessWidget {
  const _Composer({
    required this.input,
    required this.focusNode,
    required this.sending,
    required this.l,
    required this.onChanged,
    required this.onSend,
  });
  final TextEditingController input;
  final FocusNode focusNode;
  final bool sending;
  final AppLocalizations l;
  final VoidCallback onChanged;
  final VoidCallback onSend;
  @override
  Widget build(BuildContext context) {
    final count = input.text.trim().length;
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 6, 12, 4),
      child: Column(
        children: [
          if (count > 3800)
            Align(
              alignment: AlignmentDirectional.centerEnd,
              child: Text(
                '${l.chatCharacters}: $count/4000',
                style: TextStyle(
                  color: count > 4000 ? Colors.red : AppColors.blue,
                ),
              ),
            ),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
            decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(30),
              border: Border.all(color: const Color(0xFFDFE9F4)),
              boxShadow: AppShadows.card,
            ),
            child: Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: input,
                    focusNode: focusNode,
                    onChanged: (_) => onChanged(),
                    minLines: 1,
                    maxLines: 5,
                    maxLength: 4001,
                    buildCounter:
                        (
                          _, {
                          required currentLength,
                          required isFocused,
                          maxLength,
                        }) => null,
                    decoration: InputDecoration(
                      hintText: l.chatPlaceholder,
                      border: InputBorder.none,
                      contentPadding: const EdgeInsets.symmetric(
                        horizontal: 10,
                        vertical: 12,
                      ),
                    ),
                  ),
                ),
                IconButton.filled(
                  onPressed: sending || count == 0 || count > 4000
                      ? null
                      : onSend,
                  tooltip: l.chatSend,
                  icon: const Icon(Icons.send_rounded),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
