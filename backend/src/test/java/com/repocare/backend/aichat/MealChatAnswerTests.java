package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.PersonalSourceFormatter;
import com.repocare.backend.ai.context.MealContext;
import com.repocare.backend.ai.context.MealHistoryContext;
import com.repocare.backend.ai.context.MealNoteContext;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.aichat.dto.ContextReferenceResponse;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Chat reads meals: answers come from the stored note keys and the approved table wording, with no provider call. */
@ExtendWith(OutputCaptureExtension.class)
class MealChatAnswerTests {

    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-owner", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatPromptBuilder builder = spy(new AiChatPromptBuilder(new ObjectMapper()));
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
            history, new ConversationQuestionResolver(), retrieval, builder, new AiChatSafetyPolicy(), provider,
            new ResponseContextPreparationService(personal, new ObjectMapper()));

    private static final MealContext LUNCH = new MealContext("meal-1", LocalDate.parse("2026-11-25"),
            "LUNCH-SENTINEL", List.of("SUGARY_DRINK", "WHITE_RICE_REFINED_GRAINS"), List.of(
                    new MealNoteContext("SUGARY_DRINK_SUGARS", "HBA1C", "HIGH", LocalDate.parse("2026-06-20"), false),
                    new MealNoteContext("REFINED_GRAINS_GLUCOSE", "HBA1C", "HIGH", LocalDate.parse("2026-06-20"), false)));
    private static final MealContext SNACK = new MealContext("meal-2", LocalDate.parse("2026-11-24"), "Snack",
            List.of("NUTS_SEEDS"), List.of());

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH,
                List.of(), List.of());
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, assistant.createdAt(),
                    List.of(user, assistant), assistant.contextReferences());
        });
        when(personal.retrieveMealAnalysis(owner, null)).thenReturn(RetrievedPersonalContext.available(
                "MEAL_ANALYSIS", "recentMeals", "Recent meals", new MealHistoryContext(List.of(LUNCH, SNACK), false)));
    }

    @Test
    void englishSugarQuestionIsAnsweredFromTheStoredNotesWithoutAProviderCall(CapturedOutput output) {
        var response = send("Is my lunch ok for my sugar?", null, null);

        assertThat(response.assistantMessage().content())
                .startsWith("RepoCare doesn't judge whether a meal is right for you;")
                .contains("• 2026-11-25 – LUNCH-SENTINEL",
                        "Your report from 2026-06-20 shows HbA1c above the reference range. WHO advises limiting free "
                                + "sugars to less than 10% of daily energy; sugary drinks are a main source.",
                        "white rice and white bread are refined grains.",
                        "Your other meal from the last 7 days has no notes about blood sugar.",
                        "You may want to discuss your diet with your doctor.")
                .endsWith(PersonalSourceFormatter.FOOTER_EN)
                .doesNotContain("caused", "risk", "safe for you", "not ok");
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse("MEAL_ANALYSIS", "meal-1", "Meal analysis"));
        verifyNoInteractions(provider, retrieval);
        assertThat(output.getOut()).contains("AI chat meal answer: meals=2 notes=2 topic=BLOOD_SUGAR answerLanguage=EN");
        // Logs carry counts and enum names only: no meal names, note keys or note text.
        assertThat(output.getAll()).doesNotContain("LUNCH-SENTINEL", "SUGARY_DRINK_SUGARS", "HbA1c above");
    }

    @Test
    void arabicQuestionIsAnsweredInArabicWithTheArabicTableWording() {
        String answer = send("هل غدائي مناسب للسكر؟", null, null).assistantMessage().content();

        assertThat(answer).startsWith("لا يحكم RepoCare على مدى ملاءمة الوجبة لك؛")
                .contains("يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن السكر التراكمي (HbA1c) أعلى من النطاق المرجعي.",
                        "والمشروبات المحلّاة من أبرز مصادرها.", "قد ترغب في مناقشة نظامك الغذائي مع طبيبك.")
                .endsWith(PersonalSourceFormatter.FOOTER_AR);
        verifyNoInteractions(provider);
    }

    @Test
    void attachedMealIsAnsweredFromThatMealOnly() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(RetrievedPersonalContext.available("MEAL_ANALYSIS", "meal-1", "Meal analysis",
                        new MealHistoryContext(List.of(LUNCH), true))), List.of()));

        String answer = send("Is this meal high in calories?", "MEAL_ANALYSIS", "meal-1").assistantMessage().content();

        assertThat(answer).contains("Notes for this meal:", "HbA1c above the reference range")
                .doesNotContain("Your other meal");
        verifyNoInteractions(provider);
    }

    @Test
    void userWithoutRecentMealsGetsAFixedAnswer() {
        when(personal.retrieveMealAnalysis(owner, null)).thenReturn(RetrievedPersonalContext.available(
                "MEAL_ANALYSIS", "recentMeals", "Recent meals", new MealHistoryContext(List.of(), false)));

        String answer = send("Show my meals", null, null).assistantMessage().content();

        assertThat(answer).startsWith("You have no analyzed meals from the last 7 days.");
        verifyNoInteractions(provider);
    }

    @Test
    void mealsUnavailableKeepTheFixedMessage() {
        when(personal.retrieveMealAnalysis(owner, null)).thenReturn(RetrievedPersonalContext.unsupported(
                "MEAL_ANALYSIS", null, "Meal analysis", "internal reason"));

        assertThat(send("Show my meals", null, null).assistantMessage().content())
                .isEqualTo(PersonalSourceFormatter.mealUnavailable(AnswerLanguage.EN));
        verifyNoInteractions(provider);
    }

    @Test
    void urgentWordingStillWinsOverMealWording() {
        String answer = send("I have chest pain after my lunch", null, null).assistantMessage().content();

        assertThat(answer).doesNotContain("Notes for your meals");
        verify(personal, org.mockito.Mockito.never()).retrieveMealAnalysis(any(), any());
    }

    @Test
    void ordinaryReportQuestionsDoNotReadMeals() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        when(provider.generateText(any(), any())).thenReturn("General answer.");

        send("What should I eat for my cholesterol?", null, null);

        verify(personal, org.mockito.Mockito.never()).retrieveMealAnalysis(any(), any());
    }

    private SendChatMessageResponse send(String question, String type, String id) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }
}
