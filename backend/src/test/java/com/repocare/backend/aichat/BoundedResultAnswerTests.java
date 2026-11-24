package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/** Q4 end to end: the live LIPID_PROFILE report with Non-HDL stored as < 160 mg/dL, reference < 130, flag null. */
class BoundedResultAnswerTests {
    // "160" anywhere except right after a comparator ("<", "less than", "أقل من"), optionally inside an isolate.
    private static final Pattern BARE_160 = Pattern.compile("(?<![<≤>≥]|[<≤>≥]\\s|than\\s|من\\s)160");
    private final ObjectMapper mapper = new ObjectMapper();
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("owner-private", null, null, true);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider generation = mock(AiProvider.class);
    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final AiChatMessageService chat = new AiChatMessageService(sessions, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(),
            new HybridRetrievalManager(personal, mock(EmbeddingProvider.class), mock(MayoVectorKnowledgeRepository.class)),
            new AiChatPromptBuilder(mapper), new AiChatSafetyPolicy(), generation,
            new ResponseContextPreparationService(personal, mapper));

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("doc-private", owner.uid(), "session", "Chat", Instant.EPOCH,
                Instant.EPOCH, List.of(), List.of());
        when(sessions.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.load(owner, "session")).thenReturn(List.of());
        when(sessions.appendExchange(anyString(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc-private", owner.uid(), "session", "Chat", Instant.EPOCH,
                    assistant.createdAt(), List.of(user, assistant), assistant.contextReferences());
        });
        when(personal.retrieveMedicalReport(owner, "report-private")).thenReturn(lipid("report-private"));
        when(personal.retrieveLatestMedicalReport(owner)).thenReturn(lipid("latest-lipid"));
        when(personal.hasPersonalData(any())).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Explain my full report.|The Non-HDL result (160 mg/dL) exceeds the guideline threshold.|could not be verified|cannot be classified from this result",
            "اشرح تقريري كامل|نتيجة الكوليسترول غير HDL ‏160 أعلى من المرجع.|تعذر التحقق|لا يمكن تصنيفها من هذه النتيجة"})
    void liveFailureExplanationIsRejectedAndNoBare160EverReachesTheUser(String question, String generated,
            String fallback, String phrase) throws Exception {
        when(generation.generateText(anyString(), anyString())).thenReturn(mapper.writeValueAsString(Map.of(
                "claims", List.of(), "explanation", "## Non-HDL Cholesterol (160 mg/dL)\n" + generated)));
        String answer = send(question, "MEDICAL_REPORT", "report-private");
        // Q9: the rejected explanation gets the knowledge-base fallback (one sentence per result outside the range; none
        // here), never the old "could not be verified" notice.
        assertThat(answer).contains("< 160 mg/dL", "190 mg/dL", "50 mg/dL")
                .doesNotContain(fallback, generated, "Non-HDL Cholesterol (160", "exceeds");
        assertThat(BARE_160.matcher(answer).find()).as(answer).isFalse();
        assertThat(answer.split(phrase, -1)).hasSize(2);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(generation).generateText(anyString(), prompt.capture());
        var nonHdl = mapper.readTree(prompt.getValue()).path("measurements").get(5);
        assertThat(nonHdl.path("canonicalCode").asText()).isEqualTo("NON_HDL_C");
        assertThat(nonHdl.has("value")).isFalse();
        assertThat(nonHdl.path("classification").asText()).isEqualTo("INDETERMINATE");
        assertThat(nonHdl.path("display").asText()).endsWith("160 mg/dL").doesNotStartWith("160");
        assertThat(prompt.getAllValues()).allMatch(p -> !p.contains("\"value\":160"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Explain my full report.|Your Non-HDL cholesterol was reported as less than 160 mg/dL, so it cannot be classified from this result.|cannot be classified from this result",
            "اشرح تقريري كامل|الكوليسترول غير HDL لديك أقل من 160 mg/dL، ولا يمكن تصنيفها من هذه النتيجة.|لا يمكن تصنيفها من هذه النتيجة"})
    void aComparatorKeepingExplanationIsShownWithTheResults(String question, String generated, String phrase) throws Exception {
        when(generation.generateText(anyString(), anyString())).thenReturn(mapper.writeValueAsString(Map.of(
                "claims", List.of(), "explanation", generated)));
        String answer = send(question, "MEDICAL_REPORT", "report-private");
        assertThat(answer).contains(generated, "< 160 mg/dL").doesNotContain("could not be verified", "تعذر التحقق");
        assertThat(BARE_160.matcher(answer).find()).as(answer).isFalse();
        // The model's own sentence plus the deterministic row: the backend adds it exactly once.
        assertThat(answer.split(phrase, -1)).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is my non-HDL cholesterol?", "كم الكوليسترول غير النافع عندي؟"})
    void singleFactAnswerKeepsTheComparator(String question) {
        String answer = send(question, null, null);
        boolean arabic = question.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
        assertThat(answer).contains(arabic ? "⁦< 160 mg/dL⁩" : "< 160 mg/dL",
                arabic ? "لا يمكن تصنيفها من هذه النتيجة" : "cannot be classified from this result");
        assertThat(BARE_160.matcher(answer).find()).as(answer).isFalse();
        verifyNoInteractions(generation);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is my non-HDL cholesterol?", "كم الكوليسترول غير النافع عندي؟"})
    void olderReportAnswerKeepsTheComparatorAndItsDate(String question) {
        var cbc = RetrievedPersonalContext.available("MEDICAL_REPORT", "latest-cbc", "PRIVATE_NAME",
                new MedicalReportContext("latest-cbc", "PRIVATE_NAME", "CBC", "COMPLETED", LocalDate.of(2026, 11, 1),
                        List.of(new MedicalReportBiomarkerContext("HGB", "Hemoglobin", "CBC", 14.5, "EQ", "g/dL", 13.0, 17.0, "RANGE", "NORMAL"))));
        when(personal.retrieveLatestMedicalReport(owner)).thenReturn(cbc);
        when(personal.retrieveNewestMedicalReportWith(owner, "NON_HDL_C")).thenReturn(Optional.of(lipid("older-lipid")));
        String answer = send(question, null, null);
        boolean arabic = question.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
        assertThat(answer).contains(arabic ? "⁦< 160 mg/dL⁩" : "< 160 mg/dL",
                arabic ? "من تقريرك بتاريخ ⁦2026-10-01⁩" : "From your report dated 2026-10-01");
        assertThat(BARE_160.matcher(answer).find()).as(answer).isFalse();
    }

    private String send(String question, String type, String id) {
        return chat.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id)).assistantMessage().content();
    }

    private RetrievedPersonalContext lipid(String reportId) {
        var rows = new BiomarkerCatalog().all().stream().filter(d -> d.panelType().name().equals("LIPID_PROFILE"))
                .map(d -> switch (d.code()) {
                    case "TOTAL_CHOLESTEROL" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            190.0, "EQ", d.canonicalUnit(), null, 200.0, "LT", "NORMAL");
                    case "HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            50.0, "EQ", d.canonicalUnit(), 40.0, 60.0, "RANGE", "NORMAL");
                    case "NON_HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            160.0, "LT", d.canonicalUnit(), null, 130.0, "LT", null);
                    default -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            null, null, d.canonicalUnit(), null, null, "NONE", null);
                }).toList();
        return RetrievedPersonalContext.available("MEDICAL_REPORT", reportId, "PRIVATE_NAME",
                new MedicalReportContext(reportId, "PRIVATE_NAME", "LIPID_PROFILE", "COMPLETED", LocalDate.of(2026, 10, 1), rows));
    }
}
