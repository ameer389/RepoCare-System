import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/utils/date_grouping.dart';
import '../../../../core/utils/markdown_text.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/chat_models.dart';
import '../chat_presentation.dart';
import '../controllers/chat_controller.dart';
import '../widgets/ai_identity.dart';

/// The user's previous conversations, grouped Today · Yesterday · Previous
/// 7 days · by month. Tap opens a conversation; swipe or long-press deletes
/// it after a confirmation.
class ChatHistoryPage extends ConsumerStatefulWidget {
  const ChatHistoryPage({super.key, this.now});

  /// Clock for the recency sections (tests); defaults to the current time.
  final DateTime? now;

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

  Future<void> _reload() =>
      ref.read(chatControllerProvider.notifier).loadHistory();

  /// Asks for confirmation, then deletes [id]. The row stays (with a
  /// spinner) until the server confirms; a failure shows a snackbar.
  Future<void> _delete(String id) async {
    if (_deletingId != null) return;
    final l10n = AppLocalizations.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialog) => const _DeleteDialog(),
    );
    if (confirmed != true || !mounted) return;
    setState(() => _deletingId = id);
    final success = await ref.read(chatControllerProvider.notifier).delete(id);
    if (!mounted) return;
    setState(() => _deletingId = null);
    if (!success) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text(l10n.chatDeleteFailed)));
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final state = ref.watch(chatControllerProvider);
    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(
                AppSpacing.screenPadding,
                AppSpacing.md,
                AppSpacing.screenPadding,
                AppSpacing.sm,
              ),
              child: AppPageHeader(
                key: const ValueKey('chat-history-header'),
                title: l10n.chatHistory,
                fallbackRoute: AppRoutes.aiChat,
                // Capped so large text ellipsizes the label instead of
                // pushing the header past the screen edge.
                trailing: ConstrainedBox(
                  constraints: BoxConstraints(
                    maxWidth: MediaQuery.sizeOf(context).width * 0.42,
                  ),
                  child: AppButton(
                    key: const ValueKey('chat-history-new-chat'),
                    label: l10n.chatNew,
                    icon: Icons.add_rounded,
                    variant: AppButtonVariant.soft,
                    dense: true,
                    expand: false,
                    onPressed: _newChat,
                  ),
                ),
              ),
            ),
            if (state.historyLoading && state.sessions.isNotEmpty)
              const LinearProgressIndicator(minHeight: 2),
            Expanded(child: _buildContent(state, l10n)),
          ],
        ),
      ),
    );
  }

  Widget _buildContent(ChatState state, AppLocalizations l10n) {
    if (state.historyLoading && state.sessions.isEmpty) {
      return const _HistorySkeleton();
    }
    if (state.error != null && state.sessions.isEmpty) {
      return Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(AppSpacing.screenPadding),
          child: AppErrorState(
            key: const ValueKey('chat-history-error'),
            title: l10n.chatHistoryError,
            retryKey: const ValueKey('chat-history-retry'),
            onRetry: _reload,
          ),
        ),
      );
    }
    if (state.sessions.isEmpty) {
      return Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(AppSpacing.screenPadding),
          child: AppEmptyState(
            key: const ValueKey('chat-history-empty'),
            title: l10n.chatNoHistory,
            icon: aiSparkleIcon,
            actionLabel: l10n.chatStartChat,
            actionIcon: Icons.add_rounded,
            actionKey: const ValueKey('chat-history-start'),
            onAction: _newChat,
          ),
        ),
      );
    }

    final now = widget.now ?? DateTime.now();
    final groups = groupByRecency(state.sessions, chatSessionDate, now: now);
    return RefreshIndicator(
      onRefresh: _reload,
      child: ListView(
        key: const ValueKey('chat-history-list'),
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          AppSpacing.sm,
          AppSpacing.screenPadding,
          AppSpacing.lg,
        ),
        children: [
          Text(
            l10n.chatConversationCount(state.sessions.length),
            key: const ValueKey('chat-history-count'),
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
          for (final group in groups) ...[
            const SizedBox(height: 18),
            Semantics(
              header: true,
              child: Text(
                chatRecencyTitle(group, l10n),
                key: ValueKey('chat-history-section-${_sectionId(group)}'),
                style: AppTextStyles.subheading.copyWith(
                  color: AppColors.textSecondary,
                ),
              ),
            ),
            const SizedBox(height: AppSpacing.sm),
            AppListGroup(
              children: [
                for (final session in group.items)
                  _HistoryRow(
                    session: session,
                    now: now,
                    deleting: _deletingId == session.sessionId,
                    onOpen: () => context.push(
                      AppRoutes.aiChatSession(session.sessionId),
                    ),
                    onDelete: () => _delete(session.sessionId),
                  ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

/// Stable id of a section for its key (`today`, `month-2026-11`…).
String _sectionId(RecencyGroup<Object?> group) {
  final month = group.month;
  return month == null
      ? group.bucket.name
      : 'month-${month.year}-${month.month.toString().padLeft(2, '0')}';
}

/// One conversation: chat tile · title and plain-text preview · time.
/// Swipe toward the start edge or long-press to delete.
class _HistoryRow extends StatefulWidget {
  const _HistoryRow({
    required this.session,
    required this.now,
    required this.deleting,
    required this.onOpen,
    required this.onDelete,
  });

  final ChatSessionSummary session;
  final DateTime now;
  final bool deleting;
  final VoidCallback onOpen;
  final VoidCallback onDelete;

  @override
  State<_HistoryRow> createState() => _HistoryRowState();
}

class _HistoryRowState extends State<_HistoryRow> {
  Offset? _pressPosition;

  Future<void> _showMenu() async {
    final l10n = AppLocalizations.of(context);
    final overlay = Overlay.of(context).context.findRenderObject() as RenderBox;
    final box = context.findRenderObject() as RenderBox;
    final at =
        _pressPosition ?? box.localToGlobal(box.size.center(Offset.zero));
    final action = await showMenu<String>(
      context: context,
      position: RelativeRect.fromRect(
        at & const Size(1, 1),
        Offset.zero & overlay.size,
      ),
      items: [
        PopupMenuItem(
          key: const ValueKey('chat-history-menu-delete'),
          value: 'delete',
          child: Row(
            children: [
              const Icon(
                Icons.delete_outline_rounded,
                size: 20,
                color: AppColors.highText,
              ),
              const SizedBox(width: 10),
              Text(
                l10n.delete,
                style: AppTextStyles.label.copyWith(color: AppColors.highText),
              ),
            ],
          ),
        ),
      ],
    );
    if (action == 'delete' && mounted) widget.onDelete();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final session = widget.session;
    final preview = bidiIsolateMeasurements(
      stripMarkdown(session.lastMessagePreview),
    );
    final date = chatSessionDate(session);

    final row = Material(
      color: AppColors.surface,
      child: InkWell(
        key: ValueKey('chat-history-session-${session.sessionId}'),
        onTap: widget.deleting ? null : widget.onOpen,
        onTapDown: (details) => _pressPosition = details.globalPosition,
        onLongPress: widget.deleting ? null : _showMenu,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
          child: Row(
            children: [
              const AppIconTile(
                icon: Icons.chat_bubble_outline_rounded,
                size: 40,
                iconSize: 19,
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  mainAxisSize: MainAxisSize.min,
                  children: isDefaultChatTitle(session.title)
                      ? [
                          _PreviewAsTitle(
                            sessionId: session.sessionId,
                            preview: preview.isEmpty
                                ? l10n.chatUntitled
                                : preview,
                          ),
                        ]
                      : [
                          BidiNameText(
                            session.title.trim(),
                            key: ValueKey(
                              'chat-history-title-${session.sessionId}',
                            ),
                            style: AppTextStyles.itemTitle,
                          ),
                          if (preview.isNotEmpty) ...[
                            const SizedBox(height: 2),
                            _HistoryPreview(
                              sessionId: session.sessionId,
                              text: preview,
                            ),
                          ],
                        ],
                ),
              ),
              const SizedBox(width: 10),
              if (widget.deleting)
                const SizedBox.square(
                  key: ValueKey('chat-history-deleting'),
                  dimension: 16,
                  child: CircularProgressIndicator(strokeWidth: 2),
                )
              else if (date != null)
                Text(
                  bidiIsolate(
                    chatHistoryTime(date, widget.now, l10n.localeName),
                  ),
                  key: ValueKey('chat-history-time-${session.sessionId}'),
                  style: AppTextStyles.caption.copyWith(
                    color: AppColors.textTertiary,
                  ),
                ),
            ],
          ),
        ),
      ),
    );

    return Dismissible(
      key: ValueKey('chat-history-dismiss-${session.sessionId}'),
      direction: widget.deleting
          ? DismissDirection.none
          : DismissDirection.endToStart,
      // The dialog decides; the row stays until the server confirms.
      confirmDismiss: (_) async {
        widget.onDelete();
        return false;
      },
      background: Container(
        color: AppColors.high,
        alignment: AlignmentDirectional.centerEnd,
        padding: const EdgeInsetsDirectional.only(end: 20),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.delete_outline_rounded,
              color: AppColors.onDark,
              size: 20,
            ),
            const SizedBox(width: 6),
            Text(
              l10n.delete,
              style: AppTextStyles.label.copyWith(
                color: AppColors.onDark,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      ),
      child: row,
    );
  }
}

/// Themed delete confirmation; pops `true` to delete.
class _DeleteDialog extends StatelessWidget {
  const _DeleteDialog();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      key: const ValueKey('chat-history-delete-dialog'),
      icon: const AppIconTile(
        icon: Icons.delete_outline_rounded,
        color: AppColors.highText,
        tint: AppColors.highTint,
      ),
      title: Text(l10n.chatDelete, textAlign: TextAlign.center),
      content: Text(l10n.chatConfirmDelete, textAlign: TextAlign.center),
      actionsPadding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
      actions: [
        Row(
          children: [
            Expanded(
              child: AppButton(
                key: const ValueKey('chat-history-cancel-delete'),
                label: l10n.cancel,
                variant: AppButtonVariant.secondary,
                onPressed: () => Navigator.pop(context, false),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: AppButton(
                key: const ValueKey('chat-history-confirm-delete'),
                label: l10n.delete,
                variant: AppButtonVariant.destructive,
                onPressed: () => Navigator.pop(context, true),
              ),
            ),
          ],
        ),
      ],
    );
  }
}

/// Placeholder rows while the history loads.
class _HistorySkeleton extends StatelessWidget {
  const _HistorySkeleton();

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: const ValueKey('chat-history-loading'),
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.md,
        AppSpacing.screenPadding,
        AppSpacing.lg,
      ),
      children: [
        const AppSkeleton.line(width: 110, height: 12),
        const SizedBox(height: 18),
        AppListGroup(
          children: [
            for (var i = 0; i < 4; i++)
              const Padding(
                padding: EdgeInsets.symmetric(horizontal: 16, vertical: 14),
                child: Row(
                  children: [
                    AppSkeleton.box(width: 40, height: 40, radius: 12),
                    SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          FractionallySizedBox(
                            widthFactor: 0.55,
                            child: AppSkeleton.line(height: 13),
                          ),
                          SizedBox(height: 8),
                          AppSkeleton.line(height: 10),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
          ],
        ),
      ],
    );
  }
}

/// Secondary line of a history row: up to two lines of the last message.
class _HistoryPreview extends StatelessWidget {
  const _HistoryPreview({required this.sessionId, required this.text});

  final String sessionId;
  final String text;

  @override
  Widget build(BuildContext context) {
    return Text(
      text,
      key: ValueKey('chat-history-preview-$sessionId'),
      maxLines: 2,
      overflow: TextOverflow.ellipsis,
      textDirection: bidiContentDirection(
        text,
        fallback: Directionality.of(context),
      ),
      style: AppTextStyles.bodySmall.copyWith(color: AppColors.textSecondary),
    );
  }
}

/// Row text of a session without a real title: the last message's first
/// line is the title (14/600) and the rest of it follows as the preview.
/// The split is measured, so the two parts read as one continuous text.
class _PreviewAsTitle extends StatelessWidget {
  const _PreviewAsTitle({required this.sessionId, required this.preview});

  final String sessionId;
  final String preview;

  static const titleStyle = TextStyle(fontWeight: FontWeight.w600);

  @override
  Widget build(BuildContext context) {
    final direction = bidiContentDirection(
      preview,
      fallback: Directionality.of(context),
    );
    final style = AppTextStyles.body.merge(titleStyle).copyWith(height: 1.4);
    return LayoutBuilder(
      builder: (context, constraints) {
        final painter = TextPainter(
          text: TextSpan(text: preview, style: style),
          textDirection: direction,
          textScaler: MediaQuery.textScalerOf(context),
          locale: Localizations.maybeLocaleOf(context),
        )..layout(maxWidth: constraints.maxWidth);
        final lineEnd = painter
            .getLineBoundary(const TextPosition(offset: 0))
            .end;
        painter.dispose();
        final rest = preview.substring(lineEnd).trim();
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              preview.substring(0, lineEnd).trim(),
              key: ValueKey('chat-history-title-$sessionId'),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              textDirection: direction,
              style: style,
            ),
            if (rest.isNotEmpty) ...[
              const SizedBox(height: 2),
              _HistoryPreview(sessionId: sessionId, text: rest),
            ],
          ],
        );
      },
    );
  }
}
