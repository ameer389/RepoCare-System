package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ConversationQuestionResolver {

    // Preserve specimen-qualified Mayo topics; stored biomarker identities use the shared catalog lexicon.
    private static final List<Topic> TOPICS = List.of(
            topic("serum creatinine", "serum creatinine", "creatinine serum", "كرياتينين المصل", "كرياتينين السيرم"),
            topic("urine creatinine", "urine creatinine", "creatinine urine", "كرياتينين البول"),
            topic("creatinine clearance", "creatinine clearance", "تصفية الكرياتينين"));
    private static final Pattern PERSONAL = Pattern.compile(
            "\\b(?:my|mine|my result|that value)\\b|(?:نتيجتي|حقي|حقتي|حقتنا|عندي)|(?<!\\p{L})و?حقنا(?!\\p{L})", Pattern.CASE_INSENSITIVE);
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "(?:what about (?:mine|that)|is (?:mine|my result) (?:high|low)|what does that mean"
                    + "|is that (?:dangerous|serious)|was that value (?:high|low)"
                    + "|طيب و?نتيجتي|وش عن نتيجتي|و?نتيجتي|طيب وش يعني|وش يعني هذا)[؟?]?");

    private static final Pattern ADDITIONAL_FOLLOW_UP = Pattern.compile(
            "(?:طيب حقي كم|هل هو مرتفع|هل هو منخفض|هل نتيجتي مرتفعة|هل نتيجتي خارج المدي الطبيعي|طيب وش عن الثاني"
                    + "|is it below normal|is my result high|is my result low"
                    + "|(?:and )?what if it is (?:below|above) (?:the )?range)");

    public Resolution resolve(String currentQuestion, List<ConversationHistoryMessage> history) {
        var currentIdentity = ChatBiomarkerLexicon.match(currentQuestion);
        if (currentIdentity.ambiguous() || currentIdentity.codes().size() > 4) return new Resolution(currentQuestion, null, true);
        List<String> currentTopics = topics(currentQuestion);
        if (!currentTopics.isEmpty()) {
            return new Resolution(currentQuestion, currentTopics.size() == 1 ? currentTopics.get(0) : null, false);
        }
        String followUp = ChatBiomarkerLexicon.normalize(currentQuestion);
        if (!FOLLOW_UP.matcher(followUp).matches() && !ADDITIONAL_FOLLOW_UP.matcher(followUp).matches()) {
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
            if (subjects.size() != 1 || ChatBiomarkerLexicon.match(previous.content()).ambiguous() || followUp.contains("الثاني")) {
                return new Resolution(currentQuestion, null, true);
            }
            String topic = subjects.get(0);
            boolean personal = PERSONAL.matcher(followUp).find() || ChatBiomarkerLexicon.personalWording(followUp)
                    || ChatBiomarkerLexicon.personalWording(previous.content());
            return new Resolution(template(followUp, topic, personal), topic, false);
        }
        return new Resolution(currentQuestion, null, true);
    }

    private String template(String followUp, String topic, boolean personal) {
        // Only an allowlisted history-derived topic and a fixed template can reach embedding.
        if (followUp.startsWith("what about mine")) {
            return "What is my " + topic + " value?";
        }
        if (followUp.equals("طيب حقي كم") || (followUp.contains("نتيجتي") && !followUp.contains("مرتفع")
                && !followUp.contains("منخفض") && !followUp.contains("المدي"))) return "What is my " + topic + " value?";
        String subject = personal ? "my " + topic + " result" : topic;
        if (followUp.endsWith("high?") || followUp.endsWith("high") || followUp.contains("مرتفع") || followUp.contains("above the range") || followUp.endsWith("above range")) {
            return "Explain whether " + subject + " is high.";
        }
        if (followUp.endsWith("low?") || followUp.endsWith("low") || followUp.contains("منخفض") || followUp.contains("below normal") || followUp.contains("below the range") || followUp.endsWith("below range")) {
            return "Explain whether " + subject + " is low.";
        }
        if (followUp.contains("dangerous") || followUp.contains("serious")) {
            return "Explain the health significance of " + subject + ".";
        }
        return "Explain " + subject + ".";
    }

    private List<String> topics(String text) {
        List<String> found = new java.util.ArrayList<>(ChatBiomarkerLexicon.match(text).codes().stream()
                .map(ChatBiomarkerLexicon::topic).toList());
        var qualified = TOPICS.stream().filter(topic -> topic.matches(ChatBiomarkerLexicon.normalize(text)))
                .map(Topic::canonical).toList();
        if (!qualified.isEmpty()) { found.remove("creatinine"); found.addAll(qualified); }
        return List.copyOf(found);
    }

    private static Topic topic(String canonical, String... aliases) {
        return new Topic(canonical, List.of(aliases));
    }

    private record Topic(String canonical, List<String> aliases) {
        boolean matches(String text) {
            String normalized = ChatBiomarkerLexicon.normalize(text);
            return aliases.stream().anyMatch(alias -> Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(ChatBiomarkerLexicon.normalize(alias)) + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(normalized).find());
        }
    }

    public record Resolution(String retrievalQuestion, String resolvedTopic, boolean requiresClarification) {
    }
}
