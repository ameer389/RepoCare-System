package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.retrieval.FollowUpScopeResolver;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Google Health and CGM glucose turns of a chat, marked by the sourceType already stored on their USER message (no
 * schema change). While provider processing of this data is not allowed, {@link #withoutHealthDataTurns} keeps those
 * turns (question and answer) out of everything sent to a provider: conversation history and intent understanding.
 * The chat itself is never restricted. Independent of the feature flags, so turns stored earlier stay protected after
 * the flags are turned off.
 */
public final class HealthDataTurns {

    public static final String GOOGLE_HEALTH = "GOOGLE_HEALTH";
    public static final String CGM_GLUCOSE = "CGM_GLUCOSE";
    private static final Set<String> SOURCES = Set.of(GOOGLE_HEALTH, CGM_GLUCOSE);

    private HealthDataTurns() {
    }

    /** True when the turn's stored USER scope is a Google Health or CGM glucose turn. */
    public static boolean healthDataTurn(FollowUpScopeResolver.PreviousTurn previous) {
        return source(previous) != null;
    }

    public static String source(FollowUpScopeResolver.PreviousTurn previous) {
        if (previous == null || previous.scope() == null) return null;
        return HealthDataChatService.PURPOSE_GLUCOSE_SOURCE_CLARIFICATION.equals(previous.scope().purpose())
                ? CGM_GLUCOSE : isSource(previous.scope().sourceType()) ? previous.scope().sourceType() : null;
    }

    public static boolean isSource(String source) {
        return source != null && SOURCES.contains(source);
    }

    /** The current health-data topic's earlier questions, newest first. A different topic ends the chain. */
    public static List<String> questions(List<ChatMessageDocument> messages) {
        List<String> questions = new ArrayList<>();
        if (messages == null) return questions;
        for (int i = messages.size() - 1; i >= 0; i--) {
            var message = messages.get(i);
            if (message == null || !"USER".equals(message.role())) continue;
            if (!healthDataUser(message)) break;
            if (HealthDataChatService.PURPOSE_GLUCOSE_SOURCE_CLARIFICATION.equals(message.scope().purpose())) {
                int next = questions.size() - 1;
                if (next >= 0 && HealthDataChatService.sensorReply(questions.get(next)))
                    questions.set(next, message.content() + " " + questions.get(next));
                break;
            }
            if (message.content() != null && message.scope().safetyResponse() == null
                    && !HealthDataChatService.PURPOSE_UNAVAILABLE.equals(message.scope().purpose()))
                questions.add(message.content());
        }
        return questions;
    }

    /** The messages without health-data turns: each such USER message and the ASSISTANT answer right after it. */
    public static List<ChatMessageDocument> withoutHealthDataTurns(List<ChatMessageDocument> messages) {
        if (messages == null) return List.of();
        List<ChatMessageDocument> kept = null;
        for (int i = 0; i < messages.size(); i++) {
            if (healthDataUser(messages.get(i))) {
                if (kept == null) kept = new ArrayList<>(messages.subList(0, i));
                if (i + 1 < messages.size() && messages.get(i + 1) != null
                        && "ASSISTANT".equals(messages.get(i + 1).role())) i++;
            } else if (kept != null) {
                kept.add(messages.get(i));
            }
        }
        return kept == null ? messages : kept;
    }

    private static boolean healthDataUser(ChatMessageDocument message) {
        return message != null && "USER".equals(message.role()) && message.scope() != null
                && (isSource(message.scope().sourceType())
                    || HealthDataChatService.PURPOSE_GLUCOSE_SOURCE_CLARIFICATION.equals(message.scope().purpose()));
    }
}
