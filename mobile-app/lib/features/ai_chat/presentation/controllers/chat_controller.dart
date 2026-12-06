import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/models/chat_models.dart';
import '../../data/repositories/chat_repository.dart';
import '../../../../core/network/dio_client_provider.dart';

final chatRepositoryProvider = Provider<ChatRepository>(
  (ref) => ChatRepository(ref.watch(dioClientProvider)),
);
final chatControllerProvider = NotifierProvider<ChatController, ChatState>(
  ChatController.new,
);

class ChatLaunchIntent {
  ChatLaunchIntent({
    required this.question,
    required this.contextType,
    this.contextId,
    this.reportId,
    this.biomarkerCode,
    this.biomarkerName,
    this.insightText,
  });
  final String question;
  final String contextType;

  /// Null for contexts that are not tied to one record (e.g. HEALTH_SUMMARY).
  final String? contextId;

  /// Report-based intents only.
  final String? reportId;
  final String? biomarkerCode;
  final String? biomarkerName;
  final String? insightText;
  bool consumed = false;
}

class ChatState {
  const ChatState({
    this.session,
    this.contextType = 'GENERAL',
    this.contextId,
    this.sessions = const [],
    this.loading = false,
    this.historyLoading = false,
    this.sending = false,
    this.pending,
    this.failedDraft,
    this.error,
    this.uncertain = false,
    this.deleted = false,
  });
  final ChatSession? session;
  final String contextType;
  final String? contextId;
  final List<ChatSessionSummary> sessions;
  final bool loading;
  final bool historyLoading;
  final bool sending;
  final String? pending;
  final String? failedDraft;
  final ChatFailure? error;
  final bool uncertain;
  final bool deleted;

  ChatState copy({
    ChatSession? session,
    bool clearSession = false,
    String? contextType,
    String? contextId,
    bool clearContextId = false,
    List<ChatSessionSummary>? sessions,
    bool? loading,
    bool? historyLoading,
    bool? sending,
    String? pending,
    bool clearPending = false,
    String? failedDraft,
    bool clearDraft = false,
    ChatFailure? error,
    bool clearError = false,
    bool? uncertain,
    bool? deleted,
  }) => ChatState(
    session: clearSession ? null : session ?? this.session,
    contextType: contextType ?? this.contextType,
    contextId: clearContextId ? null : contextId ?? this.contextId,
    sessions: sessions ?? this.sessions,
    loading: loading ?? this.loading,
    historyLoading: historyLoading ?? this.historyLoading,
    sending: sending ?? this.sending,
    pending: clearPending ? null : pending ?? this.pending,
    failedDraft: clearDraft ? null : failedDraft ?? this.failedDraft,
    error: clearError ? null : error ?? this.error,
    uncertain: uncertain ?? this.uncertain,
    deleted: deleted ?? this.deleted,
  );
}

enum ChatFailure {
  network,
  timeout,
  auth,
  missing,
  validation,
  generation,
  capacity,
  malformed,
  unknown,
}

ChatFailure classifyChatError(Object error) {
  if (error is FormatException) return ChatFailure.malformed;
  if (error is DioException) {
    final status = error.response?.statusCode;
    if (status == 401 || status == 403) return ChatFailure.auth;
    if (status == 404) return ChatFailure.missing;
    if (status == 400 || status == 422) return ChatFailure.validation;
    if (status == 409 || status == 413 || status == 429) {
      return ChatFailure.capacity;
    }
    if (status == 500 &&
        error.response?.data is Map &&
        (error.response!.data as Map)['message'] ==
            'Unable to generate a response. Please try again later.') {
      return ChatFailure.generation;
    }
    if (error.type == DioExceptionType.receiveTimeout ||
        error.type == DioExceptionType.sendTimeout ||
        error.type == DioExceptionType.connectionTimeout) {
      return ChatFailure.timeout;
    }
    if (error.type == DioExceptionType.connectionError) {
      return ChatFailure.network;
    }
  }
  return ChatFailure.unknown;
}

class ChatController extends Notifier<ChatState> {
  int _epoch = 0;
  bool _creating = false;
  bool _sending = false;
  Set<String> _beforeSendIds = const {};
  String _pendingContextType = 'GENERAL';
  String? _pendingContextId;

  @override
  ChatState build() {
    ref.watch(
      authStateChangesProvider,
    ); // Rebuild and discard private state on account changes.
    _epoch++;
    _creating = false;
    _sending = false;
    _pendingContextType = 'GENERAL';
    _pendingContextId = null;
    _beforeSendIds = const {};
    return const ChatState();
  }

  bool _current(int epoch) => epoch == _epoch;
  ChatRepository get _repo => ref.read(chatRepositoryProvider);

  void newChat() {
    _epoch++;
    _creating = false;
    _sending = false;
    _pendingContextType = 'GENERAL';
    _pendingContextId = null;
    _beforeSendIds = const {};
    state = const ChatState();
  }

  void startFromIntent(ChatLaunchIntent intent) {
    newChat();
    state = state.copy(
      contextType: intent.contextType,
      contextId: intent.contextId,
    );
  }

  Future<void> open(String id) async {
    final epoch = ++_epoch;
    _creating = false;
    _sending = false;
    _pendingContextType = 'GENERAL';
    _pendingContextId = null;
    _beforeSendIds = const {};
    state = state.copy(
      clearSession: true,
      contextType: 'GENERAL',
      clearContextId: true,
      loading: true,
      sending: false,
      uncertain: false,
      clearError: true,
      clearPending: true,
      clearDraft: true,
      deleted: false,
    );
    try {
      final session = await _repo.get(id);
      if (_current(epoch)) state = state.copy(session: session, loading: false);
    } catch (error) {
      if (_current(epoch)) {
        state = state.copy(loading: false, error: classifyChatError(error));
      }
    }
  }

  Future<void> loadHistory() async {
    final epoch = _epoch;
    state = state.copy(historyLoading: true, clearError: true);
    try {
      final sessions = await _repo.list();
      if (_current(epoch)) {
        state = state.copy(sessions: sessions, historyLoading: false);
      }
    } catch (error) {
      if (_current(epoch)) {
        state = state.copy(
          historyLoading: false,
          error: classifyChatError(error),
        );
      }
    }
  }

  Future<bool> delete(String id) async {
    final epoch = _epoch;
    try {
      await _repo.delete(id);
      if (!_current(epoch)) return false;
      final deletingActive = state.session?.sessionId == id;
      if (deletingActive) {
        _pendingContextType = 'GENERAL';
        _pendingContextId = null;
        _beforeSendIds = const {};
      }
      state = state.copy(
        sessions: state.sessions.where((s) => s.sessionId != id).toList(),
        clearSession: deletingActive,
        contextType: deletingActive ? 'GENERAL' : state.contextType,
        clearContextId: deletingActive,
        clearPending: deletingActive,
        clearDraft: deletingActive,
        uncertain: deletingActive ? false : state.uncertain,
        deleted: deletingActive,
        clearError: true,
      );
      return true;
    } catch (error) {
      if (_current(epoch)) state = state.copy(error: classifyChatError(error));
      return false;
    }
  }

  Future<bool> send(String text) =>
      _send(text, contextType: state.contextType, contextId: state.contextId);

  Future<bool> _send(
    String text, {
    required String contextType,
    required String? contextId,
  }) async {
    final content = text.trim();
    if (content.isEmpty ||
        content.length > 4000 ||
        _sending ||
        _creating ||
        state.uncertain ||
        state.loading) {
      return false;
    }
    _sending = true;
    final epoch = _epoch;
    _pendingContextType = contextType;
    _pendingContextId = contextId;
    state = state.copy(
      sending: true,
      pending: content,
      clearDraft: true,
      clearError: true,
      uncertain: false,
    );
    try {
      var session = state.session;
      if (session == null) {
        _creating = true;
        session = await _repo.create();
        _creating = false;
        if (!_current(epoch)) return false;
        state = state.copy(session: session);
      }
      _beforeSendIds = session.messages.map((m) => m.messageId).toSet();
      final result = await _repo.send(
        session.sessionId,
        content,
        contextType: contextType,
        contextId: contextId,
      );
      if (!_current(epoch)) return false;
      state = state.copy(
        session: session.withExchange(result),
        sending: false,
        clearPending: true,
        clearDraft: true,
      );
      return true;
    } catch (error) {
      if (!_current(epoch)) return false;
      final failure = classifyChatError(error);
      final uncertain =
          failure == ChatFailure.timeout ||
          failure == ChatFailure.network ||
          failure == ChatFailure.unknown ||
          failure == ChatFailure.malformed;
      state = state.copy(
        sending: false,
        clearPending: true,
        failedDraft: content,
        error: failure,
        uncertain: uncertain,
      );
      if (uncertain && state.session != null) await reconcile();
      return false;
    } finally {
      if (_current(epoch)) {
        _creating = false;
        _sending = false;
      }
    }
  }

  Future<bool> reconcile() async {
    final session = state.session;
    final draft = state.failedDraft;
    if (session == null || draft == null) return false;
    final epoch = _epoch;
    try {
      final fresh = await _repo.get(session.sessionId);
      if (!_current(epoch)) return false;
      final found = fresh.messages.any(
        (m) =>
            !_beforeSendIds.contains(m.messageId) &&
            m.role == 'USER' &&
            m.content.trim() == draft,
      );
      state = state.copy(
        session: fresh,
        clearDraft: found,
        clearError: found,
        uncertain: !found,
      );
      return found;
    } catch (_) {
      return false;
    }
  }

  Future<bool> retryFailed() async {
    final draft = state.failedDraft;
    if (draft == null || state.sending) return false;
    if (state.uncertain) {
      if (await reconcile()) return true;
      // The server may still finish. Keep the draft and avoid an unsafe second POST.
      return false;
    }
    return _send(
      draft,
      contextType: _pendingContextType,
      contextId: _pendingContextId,
    );
  }
}
