package com.repocare.backend.ai.response;

import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import static com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.*;

/** Language metadata only; assistant messages never establish a language preference. */
public final class ResponseLanguageResolver {
    private static final Set<String> ENGLISH_GRAMMAR = Set.of("what", "is", "are", "my", "the", "why",
            "explain", "please", "does", "mean", "show", "me", "how", "was", "were", "not", "summarize",
            "interpret", "and", "but", "it", "that", "this", "about", "should", "can", "you", "in");

    public ResponseContext.Language resolve(String question, List<ConversationHistoryMessage> history) {
        String text = ChatBiomarkerLexicon.normalize(question);
        var counts = counts(text);
        boolean mixed = counts[0] > 0 && counts[1] > 0;
        var explicit = explicit(text);
        if (explicit != null) return new ResponseContext.Language(explicit, mixed);
        if (counts[0] != counts[1]) return new ResponseContext.Language(counts[0] > counts[1] ? AR : EN, mixed);
        for (int i = history.size() - 1; i >= 0; i--) {
            var message = history.get(i);
            if (!"USER".equals(message.role())) continue;
            String prior = ChatBiomarkerLexicon.normalize(message.content());
            var preference = explicit(prior);
            if (preference != null) return new ResponseContext.Language(preference, mixed);
            var previous = counts(prior);
            if (previous[0] != previous[1])
                return new ResponseContext.Language(previous[0] > previous[1] ? AR : EN, mixed);
        }
        return new ResponseContext.Language(AR, mixed);
    }

    /**
     * {@link #resolve}, except that a question written only in Latin letters is answered in English unless it
     * explicitly asks for Arabic: "I have chest pain" or "latest band readings" contain none of the counted English
     * grammar words, and the Arabic default must not answer them in Arabic. Used by fixed and source answers.
     */
    public ResponseContext.Language resolvePreferringScript(String question, List<ConversationHistoryMessage> history) {
        return preferScript(resolve(question, history), question);
    }

    /**
     * An already resolved language with the script rule of {@link #resolvePreferringScript} applied: a question written
     * only in Latin letters is English unless it explicitly asks for Arabic. For fixed texts chosen after preparation
     * (E4c: the "requested result is unavailable" fallback), from the question text the context carries.
     */
    public ResponseContext.Language preferScript(ResponseContext.Language resolved, String question) {
        String text = question == null ? "" : question;
        if (resolved.answerLanguage() == AR && !ARABIC_LETTER.matcher(text).find() && LATIN_LETTER.matcher(text).find()
                && explicit(ChatBiomarkerLexicon.normalize(text)) != AR)
            return new ResponseContext.Language(EN, resolved.mixedInput());
        return resolved;
    }

    private static final Pattern ARABIC_LETTER = Pattern.compile("\\p{IsArabic}");
    private static final Pattern LATIN_LETTER = Pattern.compile("[A-Za-z]");

    private ResponseContext.AnswerLanguage explicit(String text) {
        boolean ar = Pattern.compile("\\b(?:answer|respond|reply|explain) (?:to me )?in arabic\\b|بالعربي(?:ة)?")
                .matcher(text).find();
        boolean en = Pattern.compile("\\b(?:answer|respond|reply|explain) (?:to me )?in english\\b|بالانجليزي(?:ة)?")
                .matcher(text).find();
        return ar == en ? null : ar ? AR : EN;
    }

    private int[] counts(String text) {
        int ar = 0, en = 0;
        for (String token : text.split("\\s+")) {
            if (token.matches(".*[\\p{IsArabic}].*")) ar++;
            if (ENGLISH_GRAMMAR.contains(token)) en++;
        }
        return new int[] {ar, en};
    }
}
