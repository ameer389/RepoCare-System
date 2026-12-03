import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/chat_models.dart';
import '../controllers/chat_controller.dart';

TextDirection chatContentDirection(String content, TextDirection fallback) {
  final arabic = RegExp(r'[\u0600-\u06FF]').firstMatch(content)?.start;
  final latin = RegExp(r'[A-Za-z]').firstMatch(content)?.start;
  if (arabic == null && latin == null) return fallback;
  return arabic != null && (latin == null || arabic < latin)
      ? TextDirection.rtl
      : TextDirection.ltr;
}

String chatHistoryTimestamp(
  DateTime? updatedAt,
  DateTime now,
  AppLocalizations l,
  String locale,
) {
  if (updatedAt == null) return '';
  final local = updatedAt.toLocal();
  final localNow = now.toLocal();
  final today = DateTime.utc(localNow.year, localNow.month, localNow.day);
  final date = DateTime.utc(local.year, local.month, local.day);
  final daysAgo = today.difference(date).inDays;
  final time = intl.DateFormat.jm(locale).format(local);
  if (daysAgo == 0) return l.chatTimestampToday(time);
  if (daysAgo == 1) return l.chatTimestampYesterday(time);
  return intl.DateFormat.MMMd(locale).format(local);
}

class ChatHistoryPage extends ConsumerStatefulWidget {
  const ChatHistoryPage({super.key});

  @override
  ConsumerState<ChatHistoryPage> createState() => _ChatHistoryPageState();
}

class _ChatHistoryPageState extends ConsumerState<ChatHistoryPage> {
  String? _deletingId;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) ref.read(chatControllerProvider.notifier).loadHistory();
    });
  }

  void _newChat() => context.push(AppRoutes.aiChat);

  Future<void> _delete(String id) async {
    if (_deletingId != null) return;
    final l = AppLocalizations.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: Text(l.chatDelete),
        content: Text(l.chatConfirmDelete),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialog, false),
            child: Text(l.cancel),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialog, true),
            child: Text(l.delete),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    setState(() => _deletingId = id);
    final success = await ref.read(chatControllerProvider.notifier).delete(id);
    if (!mounted) return;
    setState(() => _deletingId = null);
    if (!success) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text(l.chatDeleteFailed)));
    }
  }

  @override
  Widget build(BuildContext context) {
    final l = AppLocalizations.of(context);
    final state = ref.watch(chatControllerProvider);
    final locale = Localizations.localeOf(context).languageCode;
    return Scaffold(
      backgroundColor: const Color(0xFFF2F7FD),
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 14, 14, 0),
              child: _HistoryHeader(l: l, onNewChat: _newChat),
            ),
            if (state.historyLoading && state.sessions.isNotEmpty)
              const LinearProgressIndicator(minHeight: 2),
            Expanded(child: _buildContent(state, l, locale)),
          ],
        ),
      ),
    );
  }

  Widget _buildContent(ChatState state, AppLocalizations l, String locale) {
    if (state.historyLoading && state.sessions.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    if (state.error != null && state.sessions.isEmpty) {
      return _HistoryState(
        icon: Icons.cloud_off_rounded,
        message: l.chatHistoryError,
        action: l.retry,
        onAction: () => ref.read(chatControllerProvider.notifier).loadHistory(),
      );
    }
    if (state.sessions.isEmpty) {
      return Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(18, 18, 18, 0),
            child: _ConversationCount(count: 0, l: l, locale: locale),
          ),
          Expanded(
            child: _HistoryState(
              icon: Icons.forum_outlined,
              message: l.chatNoHistory,
              action: l.chatNew,
              onAction: _newChat,
            ),
          ),
        ],
      );
    }
    final now = DateTime.now();
    return RefreshIndicator(
      onRefresh: () => ref.read(chatControllerProvider.notifier).loadHistory(),
      child: ListView.builder(
        padding: const EdgeInsets.fromLTRB(18, 18, 18, 24),
        itemCount: state.sessions.length + 1,
        itemBuilder: (context, index) {
          if (index == 0) {
            return Padding(
              padding: const EdgeInsetsDirectional.only(end: 4, bottom: 12),
              child: _ConversationCount(
                count: state.sessions.length,
                l: l,
                locale: locale,
              ),
            );
          }
          final session = state.sessions[index - 1];
          return _HistoryCard(
            session: session,
            selected: state.session?.sessionId == session.sessionId,
            deleting: _deletingId == session.sessionId,
            timestamp: chatHistoryTimestamp(session.updatedAt, now, l, locale),
            l: l,
            onOpen: () =>
                context.push(AppRoutes.aiChatSession(session.sessionId)),
            onDelete: () => _delete(session.sessionId),
          );
        },
      ),
    );
  }
}

class _ConversationCount extends StatelessWidget {
  const _ConversationCount({
    required this.count,
    required this.l,
    required this.locale,
  });
  final int count;
  final AppLocalizations l;
  final String locale;

  @override
  Widget build(BuildContext context) => Align(
    alignment: AlignmentDirectional.centerStart,
    child: Text(
      l.chatConversationCount(
        intl.NumberFormat.decimalPattern(locale).format(count),
      ),
      key: const ValueKey('chat-history-count'),
      style: const TextStyle(
        color: Color(0xFF8499B2),
        fontSize: 12,
        fontWeight: FontWeight.w700,
      ),
    ),
  );
}

class _HistoryHeader extends StatelessWidget {
  const _HistoryHeader({required this.l, required this.onNewChat});
  final AppLocalizations l;
  final VoidCallback onNewChat;

  @override
  Widget build(BuildContext context) {
    return Container(
      constraints: const BoxConstraints(minHeight: 76),
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 9),
      decoration: BoxDecoration(
        gradient: const LinearGradient(colors: [AppColors.sky, AppColors.blue]),
        borderRadius: BorderRadius.circular(38),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          IconButton(
            tooltip: l.backTooltip,
            onPressed: () =>
                context.canPop() ? context.pop() : context.go(AppRoutes.aiChat),
            icon: const BackButtonIcon(),
            style: IconButton.styleFrom(
              backgroundColor: Colors.white.withValues(alpha: 0.14),
              foregroundColor: Colors.white,
              minimumSize: const Size(44, 44),
            ),
          ),
          const SizedBox(width: 5),
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.95),
              borderRadius: BorderRadius.circular(14),
            ),
            child: const Icon(
              Icons.history_rounded,
              color: AppColors.blue,
              size: 22,
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  l.chatHistory,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 16,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                Text(
                  l.chatHistorySubtitle,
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
          const SizedBox(width: 4),
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 132),
            child: FilledButton.icon(
              key: const ValueKey('chat-history-new-chat'),
              onPressed: onNewChat,
              icon: const Icon(Icons.add_rounded, size: 17),
              label: Text(
                l.chatNew,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
              style: FilledButton.styleFrom(
                backgroundColor: Colors.white,
                foregroundColor: AppColors.blue,
                minimumSize: const Size(44, 44),
                padding: const EdgeInsets.symmetric(horizontal: 9),
                textStyle: const TextStyle(
                  fontSize: 11,
                  fontWeight: FontWeight.w700,
                ),
                shape: const StadiumBorder(),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({
    required this.session,
    required this.selected,
    required this.deleting,
    required this.timestamp,
    required this.l,
    required this.onOpen,
    required this.onDelete,
  });
  final ChatSessionSummary session;
  final bool selected;
  final bool deleting;
  final String timestamp;
  final AppLocalizations l;
  final VoidCallback onOpen;
  final VoidCallback onDelete;

  @override
  Widget build(BuildContext context) {
    final title = session.title.isEmpty ? l.chatUntitled : session.title;
    final generic =
        title.trim().toLowerCase() == 'new chat' ||
        title.trim() == 'محادثة جديدة';
    final ambientDirection = Directionality.of(context);
    return Padding(
      padding: const EdgeInsets.only(bottom: 9),
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: Colors.white,
          borderRadius: BorderRadius.circular(20),
          border: Border.all(
            color: selected ? const Color(0xFF9BCBFF) : const Color(0xFFE0EAF5),
          ),
          boxShadow: AppShadows.card,
        ),
        child: Material(
          color: Colors.transparent,
          borderRadius: BorderRadius.circular(20),
          child: InkWell(
            key: ValueKey('chat-history-session-${session.sessionId}'),
            borderRadius: BorderRadius.circular(20),
            onTap: deleting ? null : onOpen,
            child: Padding(
              padding: const EdgeInsetsDirectional.fromSTEB(12, 11, 8, 11),
              child: Row(
                children: [
                  Container(
                    width: 42,
                    height: 42,
                    decoration: BoxDecoration(
                      color: const Color(0xFFE7F1FD),
                      borderRadius: BorderRadius.circular(13),
                    ),
                    child: const Icon(
                      Icons.chat_bubble_outline_rounded,
                      color: AppColors.blue,
                      size: 20,
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          children: [
                            Expanded(
                              child: Directionality(
                                textDirection: chatContentDirection(
                                  title,
                                  ambientDirection,
                                ),
                                child: Text(
                                  title,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  textAlign: TextAlign.start,
                                  style: TextStyle(
                                    color: generic
                                        ? const Color(0xFF8399B3)
                                        : AppColors.ink,
                                    fontSize: 13,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                              ),
                            ),
                            if (timestamp.isNotEmpty) ...[
                              const SizedBox(width: 6),
                              Flexible(
                                child: Text(
                                  timestamp,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(
                                    color: Color(0xFF8CA1B9),
                                    fontSize: 10,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ),
                            ],
                          ],
                        ),
                        if (session.lastMessagePreview.isNotEmpty) ...[
                          const SizedBox(height: 4),
                          Directionality(
                            textDirection: chatContentDirection(
                              session.lastMessagePreview,
                              ambientDirection,
                            ),
                            child: Text(
                              session.lastMessagePreview,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              textAlign: TextAlign.start,
                              style: TextStyle(
                                color: generic
                                    ? AppColors.ink
                                    : const Color(0xFF60758A),
                                fontSize: 13,
                                height: 1.35,
                                fontWeight: generic
                                    ? FontWeight.w700
                                    : FontWeight.w400,
                              ),
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                  const SizedBox(width: 4),
                  SizedBox(
                    width: 44,
                    height: 44,
                    child: deleting
                        ? const Padding(
                            padding: EdgeInsets.all(12),
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : IconButton(
                            key: ValueKey(
                              'chat-history-delete-${session.sessionId}',
                            ),
                            tooltip: l.chatDelete,
                            onPressed: onDelete,
                            icon: const Icon(
                              Icons.delete_outline_rounded,
                              color: Color(0xFF8BA0BA),
                              size: 19,
                            ),
                          ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _HistoryState extends StatelessWidget {
  const _HistoryState({
    required this.icon,
    required this.message,
    required this.action,
    required this.onAction,
  });
  final IconData icon;
  final String message;
  final String action;
  final VoidCallback onAction;

  @override
  Widget build(BuildContext context) => Center(
    child: Padding(
      padding: const EdgeInsets.all(24),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, color: AppColors.blue, size: 40),
          const SizedBox(height: 12),
          Text(message, textAlign: TextAlign.center),
          const SizedBox(height: 10),
          TextButton(onPressed: onAction, child: Text(action)),
        ],
      ),
    ),
  );
}
