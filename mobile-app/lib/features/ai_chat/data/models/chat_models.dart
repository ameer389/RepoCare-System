Map<String, dynamic> chatMap(Object? value) =>
    value is Map<String, dynamic> ? value : const {};

class ChatContextReference {
  const ChatContextReference({
    required this.contextType,
    required this.contextId,
    required this.label,
  });
  final String contextType;
  final String? contextId;
  final String label;

  factory ChatContextReference.fromJson(Map<String, dynamic> json) =>
      ChatContextReference(
        contextType: json['contextType'] as String? ?? '',
        contextId: json['contextId'] as String?,
        label: json['label'] as String? ?? '',
      );
}

List<ChatContextReference> chatReferences(Object? value) => value is List
    ? value
          .whereType<Map<String, dynamic>>()
          .map(ChatContextReference.fromJson)
          .toList(growable: false)
    : const [];

class ChatMessage {
  const ChatMessage({
    required this.messageId,
    required this.role,
    required this.content,
    required this.contextReferences,
    this.createdAt,
  });
  final String messageId;
  final String role;
  final String content;
  final List<ChatContextReference> contextReferences;
  final DateTime? createdAt;

  factory ChatMessage.fromJson(Map<String, dynamic> json) => ChatMessage(
    messageId: json['messageId'] as String? ?? '',
    role: json['role'] as String? ?? '',
    content: json['content'] as String? ?? '',
    contextReferences: chatReferences(json['contextReferences']),
    createdAt: DateTime.tryParse(json['createdAt'] as String? ?? ''),
  );
}

class ChatSession {
  const ChatSession({
    required this.sessionId,
    required this.title,
    required this.messages,
    required this.contextReferences,
    this.createdAt,
    this.updatedAt,
  });
  final String sessionId;
  final String title;
  final List<ChatMessage> messages;
  final List<ChatContextReference> contextReferences;
  final DateTime? createdAt;
  final DateTime? updatedAt;

  factory ChatSession.fromJson(Map<String, dynamic> json) => ChatSession(
    sessionId: json['sessionId'] as String? ?? '',
    title: json['title'] as String? ?? '',
    messages: json['messages'] is List
        ? (json['messages'] as List)
              .whereType<Map<String, dynamic>>()
              .map(ChatMessage.fromJson)
              .toList(growable: false)
        : const [],
    contextReferences: chatReferences(json['contextReferences']),
    createdAt: DateTime.tryParse(json['createdAt'] as String? ?? ''),
    updatedAt: DateTime.tryParse(json['updatedAt'] as String? ?? ''),
  );

  ChatSession withExchange(SendChatResult result) => ChatSession(
    sessionId: sessionId,
    title: result.title ?? title,
    messages: [...messages, result.userMessage, result.assistantMessage],
    contextReferences: contextReferences,
    createdAt: createdAt,
    updatedAt: result.updatedAt ?? updatedAt,
  );
}

class ChatSessionSummary {
  const ChatSessionSummary({
    required this.sessionId,
    required this.title,
    required this.lastMessagePreview,
    this.createdAt,
    this.updatedAt,
  });
  final String sessionId;
  final String title;
  final String lastMessagePreview;
  final DateTime? createdAt;
  final DateTime? updatedAt;

  factory ChatSessionSummary.fromJson(Map<String, dynamic> json) =>
      ChatSessionSummary(
        sessionId: json['sessionId'] as String? ?? '',
        title: json['title'] as String? ?? '',
        lastMessagePreview: json['lastMessagePreview'] as String? ?? '',
        createdAt: DateTime.tryParse(json['createdAt'] as String? ?? ''),
        updatedAt: DateTime.tryParse(json['updatedAt'] as String? ?? ''),
      );
}

class SendChatResult {
  const SendChatResult({
    required this.userMessage,
    required this.assistantMessage,
    this.title,
    this.updatedAt,
  });
  final ChatMessage userMessage;
  final ChatMessage assistantMessage;
  final String? title;
  final DateTime? updatedAt;

  factory SendChatResult.fromJson(Map<String, dynamic> json) {
    final session = chatMap(json['session']);
    return SendChatResult(
      userMessage: ChatMessage.fromJson(chatMap(json['userMessage'])),
      assistantMessage: ChatMessage.fromJson(chatMap(json['assistantMessage'])),
      title: session['title'] as String?,
      updatedAt: DateTime.tryParse(session['updatedAt'] as String? ?? ''),
    );
  }
}
