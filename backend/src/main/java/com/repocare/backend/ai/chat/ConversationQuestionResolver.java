package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ConversationQuestionResolver {

    // No reusable canonical topic catalog exists in v1. Keep this aligned with Phase 5.
    private static final List<Topic> TOPICS = List.of(
            topic("ALT", "ALT"), topic("AST", "AST"),
            topic("glucose", "glucose", "blood sugar", "السكر", "سكر الدم"),
            topic("cholesterol", "cholesterol", "الكوليسترول"),
            topic("serum creatinine", "serum creatinine", "creatinine serum", "كرياتينين المصل", "كرياتينين السيرم"),
            topic("urine creatinine", "urine creatinine", "creatinine urine", "كرياتينين البول"),
            topic("creatinine clearance", "creatinine clearance", "تصفية الكرياتينين"),
            topic("creatinine", "creatinine", "الكرياتينين", "كرياتينين"),
            topic("hemoglobin", "hemoglobin", "haemoglobin", "hgb", "الهيموجلوبين", "هيموجلوبين"),
            topic("HbA1c", "HbA1c", "A1c", "السكر التراكمي"),
            topic("RDW-CV", "RDW-CV", "RDW CV"),
            topic("RDW-SD", "RDW-SD", "RDW SD", "RDW_SD", "red cell distribution width standard deviation"),
            topic("absolute neutrophil count", "absolute neutrophil count", "ANC"),
            topic("direct bilirubin", "direct bilirubin", "البيليروبين المباشر"),
            topic("LDL", "LDL", "الكوليسترول الضار"), topic("HDL", "HDL", "الكوليسترول النافع"));
    private static final Pattern PERSONAL = Pattern.compile(
            "\\b(?:my|mine|my result|that value)\\b|(?:نتيجتي|حقي|عندي)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "(?:what about (?:mine|that)|is (?:mine|my result) (?:high|low)|what does that mean"
                    + "|is that (?:dangerous|serious)|was that value (?:high|low)"
                    + "|طيب و?نتيجتي|وش عن نتيجتي|و?نتيجتي|طيب وش يعني|وش يعني هذا)[؟?]?");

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
        if (followUp.contains("نتيجتي")) return "What is my " + topic + " value?";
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
        List<String> found = new java.util.ArrayList<>(TOPICS.stream()
                .filter(topic -> topic.matches(text)).map(Topic::canonical).toList());
        if (found.contains("serum creatinine") || found.contains("urine creatinine")
                || found.contains("creatinine clearance")) found.remove("creatinine");
        return List.copyOf(found);
    }

    private static Topic topic(String canonical, String... aliases) {
        return new Topic(canonical, List.of(aliases));
    }

    private record Topic(String canonical, List<String> aliases) {
        boolean matches(String text) {
            String normalized = text.replaceAll("[\\u2010\\u2011\\u2012\\u2013\\u2014\\u2212]", "-");
            return aliases.stream().anyMatch(alias -> Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(alias) + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(normalized).find());
        }
    }

    public record Resolution(String retrievalQuestion, String resolvedTopic, boolean requiresClarification) {
    }
}
