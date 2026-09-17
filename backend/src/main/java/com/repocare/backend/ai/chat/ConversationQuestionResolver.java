package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ConversationQuestionResolver {

    // No reusable canonical topic catalog exists in v1. Keep this aligned with Phase 5.
    private static final List<String> TOPICS = List.of(
            "ALT", "AST", "glucose", "cholesterol", "creatinine", "hemoglobin", "HbA1c");
    private static final Pattern PERSONAL = Pattern.compile("\\b(?:my|mine|my result|that value)\\b");
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "(?:what about (?:mine|that)|is (?:mine|my result) (?:high|low)|what does that mean"
                    + "|is that (?:dangerous|serious)|was that value (?:high|low))\\??");

    public Resolution resolve(String currentQuestion, List<ConversationHistoryMessage> history) {
        List<String> currentTopics = topics(currentQuestion);
        if (!currentTopics.isEmpty()) {
            return new Resolution(currentQuestion, currentTopics.size() == 1 ? currentTopics.get(0) : null, false);
        }
        String followUp = currentQuestion.toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
        if (!FOLLOW_UP.matcher(followUp).matches()) {
            return new Resolution(currentQuestion, null, false);
        }
        for (int index = history.size() - 1; index >= 0; index--) {
            ConversationHistoryMessage previous = history.get(index);
            if (!"USER".equals(previous.role())) {
                continue;
            }
            List<String> subjects = topics(previous.content());
            if (subjects.isEmpty()) {
                continue;
            }
            if (subjects.size() != 1) {
                return new Resolution(currentQuestion, null, true);
            }
            String topic = subjects.get(0);
            boolean personal = PERSONAL.matcher(followUp).find()
                    || PERSONAL.matcher(previous.content().toLowerCase(Locale.ROOT)).find();
            return new Resolution(template(followUp, topic, personal), topic, false);
        }
        return new Resolution(currentQuestion, null, true);
    }

    private String template(String followUp, String topic, boolean personal) {
        // Only an allowlisted history-derived topic and a fixed template can reach embedding.
        if (followUp.startsWith("what about mine")) {
            return "What is my " + topic + " value?";
        }
        String subject = personal ? "my " + topic + " result" : topic;
        if (followUp.endsWith("high?") || followUp.endsWith("high")) {
            return "Explain whether " + subject + " is high.";
        }
        if (followUp.endsWith("low?") || followUp.endsWith("low")) {
            return "Explain whether " + subject + " is low.";
        }
        if (followUp.contains("dangerous") || followUp.contains("serious")) {
            return "Explain the health significance of " + subject + ".";
        }
        return "Explain " + subject + ".";
    }

    private List<String> topics(String text) {
        return TOPICS.stream()
                .filter(topic -> Pattern.compile("\\b" + Pattern.quote(topic) + "\\b", Pattern.CASE_INSENSITIVE)
                        .matcher(text).find())
                .toList();
    }

    public record Resolution(String retrievalQuestion, String resolvedTopic, boolean requiresClarification) {
    }
}
