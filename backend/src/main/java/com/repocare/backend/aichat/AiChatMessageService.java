package com.repocare.backend.aichat;

import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ChatTermQuestions;
import com.repocare.backend.ai.chat.ChatTopicClassifier;
import com.repocare.backend.ai.chat.ClassificationLabels;
import com.repocare.backend.ai.chat.GeneralKnowledgePolicy;
import com.repocare.backend.ai.chat.MealChatAnswers;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.EmergencySignalDetector;
import com.repocare.backend.ai.chat.MedicationDecisionDetector;
import com.repocare.backend.ai.chat.NoDataClaimCheck;
import com.repocare.backend.ai.chat.OrganHealthQuestions;
import com.repocare.backend.ai.chat.PersonalClaimSafetyPolicy;
import com.repocare.backend.ai.chat.PersonalSourceFormatter;
import com.repocare.backend.ai.chat.SymptomQuestionDetector;
import com.repocare.backend.ai.chat.ReportInsightQuestion;
import com.repocare.backend.ai.chat.SourceExplanationNumbers;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.ai.chat.PreparedAnswerFormatter;
import com.repocare.backend.ai.chat.PersonalMedicalNumericValidator;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseLanguageResolver;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.context.NoCompletedMedicalReportException;
import com.repocare.backend.ai.context.PersonalContextStatus;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver;
import com.repocare.backend.ai.retrieval.RequestedPanelNotFoundException;
import com.repocare.backend.ai.retrieval.IntentClarificationRequiredException;
import com.repocare.backend.ai.retrieval.RequestedResultNotFoundException;
import com.repocare.backend.ai.retrieval.RetrievalRequest;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.aichat.dto.ChatMessageResponse;
import com.repocare.backend.aichat.dto.ChatSessionUpdateResponse;
import com.repocare.backend.aichat.dto.ContextReferenceResponse;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ChatTurnScopeDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;

@Service
public class AiChatMessageService {

    // Enum names and counts only: never chat content, prompts, generated text or biomarker values.
    private static final Logger LOGGER = LoggerFactory.getLogger(AiChatMessageService.class);
    static final String NO_COMPLETED_REPORT_EN = "You don't have a completed medical report yet.";
    static final String NO_COMPLETED_REPORT_AR = "لا يوجد لديك تقرير طبي مكتمل حتى الآن.";

    private final ChatSessionRepository repository;
    private final ChatSessionCapacityPolicy capacity;
    private final ConversationHistoryService historyService;
    private final ConversationQuestionResolver resolver;
    private final RetrievalManager retrievalManager;
    private final AiChatPromptBuilder promptBuilder;
    private final AiChatSafetyPolicy safety;
    private final AiProvider provider;
    private final AiProvider fullReportProvider;
    private final ResponseContextPreparationService preparation;
    private final PreparedAnswerFormatter formatting = new PreparedAnswerFormatter();
    private final PersonalMedicalNumericValidator numericValidation = new PersonalMedicalNumericValidator();
    private final EmergencySignalDetector emergencySignals = new EmergencySignalDetector();
    private final MedicationDecisionDetector medicationDecisions = new MedicationDecisionDetector();
    private final PersonalSourceFormatter sourceFormatting = new PersonalSourceFormatter();
    private final ChatTopicClassifier topics = new ChatTopicClassifier();
    private final FollowUpScopeResolver followUps = new FollowUpScopeResolver();
    private final SymptomQuestionDetector symptoms = new SymptomQuestionDetector();

    public AiChatMessageService(ChatSessionRepository repository, ChatSessionCapacityPolicy capacity,
            ConversationHistoryService historyService, ConversationQuestionResolver resolver,
            RetrievalManager retrievalManager, AiChatPromptBuilder promptBuilder,
            AiChatSafetyPolicy safety, @Qualifier("aiChatProvider") AiProvider provider,
            ResponseContextPreparationService preparation) {
        this(repository, capacity, historyService, resolver, retrievalManager, promptBuilder, safety,
                provider, preparation, provider);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AiChatMessageService(ChatSessionRepository repository, ChatSessionCapacityPolicy capacity,
            ConversationHistoryService historyService, ConversationQuestionResolver resolver,
            RetrievalManager retrievalManager, AiChatPromptBuilder promptBuilder,
            AiChatSafetyPolicy safety, @Qualifier("aiChatProvider") AiProvider provider,
            ResponseContextPreparationService preparation,
            @org.springframework.context.annotation.Lazy @Qualifier("aiFullReportProvider") AiProvider fullReportProvider) {
        this.repository = repository;
        this.capacity = capacity;
        this.historyService = historyService;
        this.resolver = resolver;
        this.retrievalManager = retrievalManager;
        this.promptBuilder = promptBuilder;
        this.safety = safety;
        this.provider = provider;
        this.fullReportProvider = fullReportProvider;
        this.preparation = preparation;
    }

    public SendChatMessageResponse sendMessage(AuthenticatedFirebasePrincipal principal, String sessionId,
            SendChatMessageRequest request) {
        validate(principal, sessionId, request);
        String originalQuestion = request.content().strip();
        RetrievalRequest received = new RetrievalRequest(principal, originalQuestion,
                request.contextType(), request.contextId());
        // REPORT_INSIGHT: contextId is the reportId. Project that owned report like MEDICAL_REPORT, and drop the
        // insight text the app pastes into the question: it is untrusted and never routes, selects or reaches a prompt.
        boolean insight = "REPORT_INSIGHT".equals(received.contextType());
        String question = insight ? ReportInsightQuestion.scope(originalQuestion) : originalQuestion;
        RetrievalRequest validated = insight
                ? new RetrievalRequest(principal, question, "MEDICAL_REPORT", received.contextId()) : received;
        Instant userCreatedAt = Instant.now();
        ChatSessionDocument ownedSession = repository.findByUidAndSessionId(principal.uid(), sessionId)
                .filter(session -> principal.uid().equals(session.uid()) && sessionId.equals(session.sessionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Chat session not found."));
        capacity.precheck(ownedSession.messages(), originalQuestion);
        var history = withReportNamesMarked(principal, ownedSession.messages(), historyService.fromMessages(ownedSession.messages()));
        boolean nameLookup = false;
        // The scope this turn resolves to; stored on the USER message (never returned) for the next follow-up.
        String scopeContextType = received.contextType() == null ? GENERAL : received.contextType();
        RetrievalRequest effective = validated;
        boolean inheritedReportVerified = false;
        boolean customResolution = false;
        Answer answer;
        // Urgent and medication-decision questions are answered first: no resolver, retrieval or provider call.
        String safetyAnswer = deterministicSafetyAnswer(question, history);
        if (safetyAnswer != null) {
            answer = new Answer(safetyAnswer, List.of(), "SAFETY", List.of(), NO_SOURCE);
        } else try {
            var resolution = resolver.resolve(question, history);
            var named = com.repocare.backend.ai.chat.ChatBiomarkerLexicon.match(question);
            // Clearly non-health questions get one fixed decline, with no personal-data read and no provider call.
            // Ambiguous or unlisted questions take the normal guarded pipeline. The gate sees the current message only.
            var topic = topics.classify(question, resolution.retrievalQuestion(), validated.contextType());
            boolean health = topic == ChatTopicClassifier.Topic.HEALTH;
            if (topic == ChatTopicClassifier.Topic.NON_HEALTH) {
                var language = deterministicAnswerLanguage(question, history);
                LOGGER.info("AI chat non-health decline: source=GATE answerLanguage={}", language);
                answer = new Answer(ChatTopicClassifier.decline(language), List.of(), "NON_HEALTH", List.of(), NO_SOURCE);
            } else {
                // Follow-ups reuse the previous USER turn's stored scope; a new topic never does.
                var previous = previousTurn(ownedSession.messages());
                var followUp = health ? followUps.resolve(question, validated.contextType(), validated.contextId(),
                        previous)
                        : new FollowUpScopeResolver.FollowUp(FollowUpScopeResolver.Kind.NONE, question, null, null,
                            null, null, List.of(), false);
                String contextType = validated.contextType();
                String contextId = validated.contextId();
                String inherited = null;
                if (followUp.inheritedContextType() != null && (contextType == null || GENERAL.equals(contextType))) {
                    if (MEDICAL_REPORT.equals(followUp.inheritedContextType())) {
                        // A reportId from an earlier turn passes the ownership check again before any use.
                        var owned = preparation.ownedCompletedReport(principal, followUp.inheritedContextId());
                        boolean needsValues = followUp.kind() == FollowUpScopeResolver.Kind.REPORT_BIOMARKER
                                || followUp.kind() == FollowUpScopeResolver.Kind.REPORT_TERM;
                        if (owned.isEmpty()) {
                            LOGGER.info("AI chat follow-up: inherited report rejected by ownership check");
                        } else if (needsValues
                                && !ResponseContextPreparationService.holdsValues(owned.get(), followUp.canonicalCodes())) {
                            // The inherited report lacks this result: the normal GENERAL "my X" route answers, and a
                            // term question ("What is LDL?") gets general education only.
                            LOGGER.info("AI chat follow-up: inherited report does not hold the requested result");
                        } else {
                            contextType = MEDICAL_REPORT;
                            contextId = followUp.inheritedContextId();
                            inheritedReportVerified = true;
                            inherited = MEDICAL_REPORT;
                        }
                    } else {
                        contextType = followUp.inheritedContextType();
                        contextId = null;
                        inherited = contextType;
                    }
                }
                if (inherited != null) scopeContextType = inherited;
                effective = new RetrievalRequest(principal, followUp.question(), contextType, contextId);
                if (followUp.kind() != FollowUpScopeResolver.Kind.NONE)
                    LOGGER.info("AI chat follow-up: kind={} inheritedContext={} carriedCodes={}", followUp.kind(),
                            inherited == null ? "NONE" : inherited, followUp.canonicalCodes().size());
                // The fixed follow-ups the existing resolver already resolves keep its result (including its
                // specimen-qualified topics); otherwise the scope template, the clarification reply, or the question.
                boolean resolvedByResolver = !resolution.requiresClarification()
                        && !resolution.retrievalQuestion().equals(question);
                // A clarification reply and an accepted did-you-mean route a combined or rewritten question.
                boolean rerouted = followUp.kind() == FollowUpScopeResolver.Kind.CLARIFICATION_REPLY
                        || followUp.kind() == FollowUpScopeResolver.Kind.SUGGESTION_ACCEPTED;
                ConversationQuestionResolver.Resolution routed = followUp.retrievalQuestion() != null && !resolvedByResolver
                        ? new ConversationQuestionResolver.Resolution(followUp.retrievalQuestion(), followUp.resolvedTopic(), false)
                        : rerouted ? resolver.resolve(followUp.question(), history)
                        // A follow-up the conversation context explains is not a new clarification request.
                        : followUp.kind() != FollowUpScopeResolver.Kind.NONE && resolution.requiresClarification()
                            ? new ConversationQuestionResolver.Resolution(question, null, false)
                        : resolution;
                // Only a resolution that differs from what preparation would derive itself is passed on.
                customResolution = routed != resolution && !rerouted;
                // Q7: a first-person symptom question (or a follow-up to one) gets the symptom rule and check.
                boolean symptom = health && (symptoms.detect(question)
                        || followUp.kind() != FollowUpScopeResolver.Kind.NONE && followUp.canonicalCodes().isEmpty()
                            && previous != null && symptoms.detect(previous.userContent()));
                boolean plain = followUp.kind() == FollowUpScopeResolver.Kind.NONE
                        || followUp.kind() == FollowUpScopeResolver.Kind.CONTEXT_ONLY;
                answer = null;
                // Q7b: a message that is the name of one of this user's COMPLETED reports ("cbc4") is that report.
                if (followUp.kind() == FollowUpScopeResolver.Kind.NONE && health && general(contextType)) {
                    var namedReport = preparation.reportNamedBy(principal, question);
                    if (namedReport.isPresent()) {
                        String reportId = namedReport.get().report().contextId();
                        // After "which result?", a pending biomarker question is answered from that report.
                        String pending = pendingBiomarkerQuestion(previous);
                        // The typed name is never forwarded: a summary is asked with a fixed question in the answer language.
                        // A Latin-only name follows the conversation, else English (the same rule as the term answers).
                        var nameLanguage = termAnswerLanguage(question, history);
                        String summaryQuestion = nameLanguage == ResponseContext.AnswerLanguage.AR
                                ? "اشرح هذا التقرير" : "Explain this report";
                        effective = new RetrievalRequest(principal, pending != null ? pending : summaryQuestion, MEDICAL_REPORT,
                                reportId);
                        scopeContextType = MEDICAL_REPORT;
                        inheritedReportVerified = true;
                        // Marks the stored USER message: later turns never forward its text to a provider.
                        nameLookup = true;
                        LOGGER.info("AI chat report name match: matches={} pendingQuestion={}", namedReport.get().matches(),
                                pending != null);
                        Answer base;
                        if (pending == null) {
                            base = preparedAnswer(preparation.prepareAttachedReportSummary(effective, history), principal,
                                    health, symptom);
                        } else {
                            var pendingRoute = resolver.resolve(pending, history);
                            base = pendingRoute.requiresClarification()
                                    ? new Answer(clarification(question, history), List.of(), CLARIFICATION, List.of(), NO_SOURCE)
                                    : retrievedAnswer(effective, history, retrievalManager.retrieve(new RetrievalRequest(principal,
                                            pendingRoute.retrievalQuestion(), MEDICAL_REPORT, reportId)), pendingRoute, false, health, symptom);
                        }
                        answer = namedReport.get().matches() > 1
                                ? base.withPrefix(duplicateNameNote(namedReport.get().reportDate(), nameLanguage)) : base;
                    }
                }
                // Meals: "is my lunch ok for my sugar?" is answered from the stored meal note keys with the approved
                // table wording (shared/domain/meal-notes.md); no provider call, no AI text.
                if (answer == null && health && general(contextType) && followUp.kind() == FollowUpScopeResolver.Kind.NONE
                        && MealChatAnswers.isMealQuestion(question)) {
                    scopeContextType = MEAL_ANALYSIS;
                    answer = mealAnswer(preparation.recentMeals(principal), question, history);
                }
                // Q9: "is my liver ok?" / "do I have anemia?" are answered from the user's own results, deterministically;
                // a panel named as a follow-up ("CBC" after another report's summary) is the newest report with that panel.
                if (answer == null && health && general(contextType) && followUp.kind() == FollowUpScopeResolver.Kind.NONE) {
                    answer = organOrConditionAnswer(principal, question, history);
                    String panel = answer == null && previous != null
                            ? ResponseContextPreparationService.panelOnlyRequest(question) : null;
                    if (panel != null) {
                        var panelLanguage = termAnswerLanguage(question, history);
                        // The typed text is not forwarded: the summary is asked with a fixed question in the answer language.
                        effective = new RetrievalRequest(principal, panelLanguage == ResponseContext.AnswerLanguage.AR
                                ? "اشرح هذا التقرير" : "Explain this report", GENERAL, null);
                        LOGGER.info("AI chat panel follow-up: panel={} answerLanguage={}", panel, panelLanguage);
                        answer = preparedAnswer(preparation.preparePanelReport(effective, panel, history), principal, health,
                                symptom);
                    }
                }
                // Q7b: "What is X?" on an attached report that does not hold X is general education only.
                if (answer == null && !inheritedReportVerified && MEDICAL_REPORT.equals(effective.contextType())
                        && effective.contextId() != null) {
                    var term = ChatTermQuestions.definitionCode(effective.question());
                    if (term.isPresent()) {
                        var owned = preparation.ownedCompletedReport(principal, effective.contextId());
                        if (owned.isPresent() && !ResponseContextPreparationService.holdsValues(owned.get(), List.of(term.get()))) {
                            LOGGER.info("AI chat term question: report does not hold the result; general education");
                            effective = new RetrievalRequest(principal, effective.question(), GENERAL, null);
                        }
                    }
                }
                // Q11: the app keeps MEDICAL_REPORT on every message of a report chat. A general-education ask naming
                // no chat biomarker ("What is vitamin D?", "ما هو فيتامين د؟") is answered as in a GENERAL turn.
                if (answer == null && !insight && followUp.kind() == FollowUpScopeResolver.Kind.NONE
                        && !resolvedByResolver && !routed.requiresClarification()
                        && MEDICAL_REPORT.equals(effective.contextType()) && effective.contextId() != null
                        && ResponseContextPreparationService.generalEducationAsk(effective.question())) {
                    LOGGER.info("AI chat attached report: general-education question; no report data");
                    effective = new RetrievalRequest(principal, effective.question(), GENERAL, null);
                }
                // Q7b: a test name the lexicon does not know (MVC, cbc4): did-you-mean, or a clear message, never
                // "unavailable in this report".
                boolean insightSummary = insight && named.codes().isEmpty() && !named.ambiguous()
                        && followUp.canonicalCodes().isEmpty();
                if (answer == null && plain && !insightSummary
                        && (general(effective.contextType()) || MEDICAL_REPORT.equals(effective.contextType()))) {
                    var unknown = ChatTermQuestions.unknownTerms(effective.question());
                    if (!unknown.none() && !ResponseContextPreparationService.namesOwnSubject(effective.question())
                            && !preparation.isReportSummaryRequest(effective)) {
                        String reportId = MEDICAL_REPORT.equals(effective.contextType()) ? effective.contextId()
                                : general(effective.contextType()) ? FollowUpScopeResolver.reportScopeId(previous) : null;
                        var owned = reportId == null ? java.util.Optional.<com.repocare.backend.ai.context.RetrievedPersonalContext>empty()
                                : preparation.ownedCompletedReport(principal, reportId);
                        boolean education = ChatTermQuestions.educationAsk(effective.question());
                        var language = termAnswerLanguage(question, history);
                        if (owned.isPresent()) {
                            var suggestion = unknown.terms().size() == 1 ? ChatTermQuestions.suggest(unknown.terms().get(0),
                                    ResponseContextPreparationService.reportCodes(owned.get())) : java.util.Optional.<ChatTermQuestions.Suggestion>empty();
                            if (suggestion.isPresent() || !education) {
                                // The verified report stays in scope, so "ايه" / a retyped name keeps using it.
                                effective = new RetrievalRequest(principal, effective.question(), MEDICAL_REPORT, reportId);
                                if (!"REPORT_INSIGHT".equals(scopeContextType)) scopeContextType = MEDICAL_REPORT;
                                inheritedReportVerified = true;
                            }
                            if (suggestion.isPresent()) {
                                answer = new Answer(ChatTermQuestions.suggestionText(suggestion.get(), language), List.of(),
                                        FollowUpScopeResolver.PURPOSE_DID_YOU_MEAN, List.of(suggestion.get().code()), NO_SOURCE);
                            } else if (education) {
                                // "What is TSH?" on a report without it: general education only, no report data.
                                effective = new RetrievalRequest(principal, effective.question(), GENERAL, null);
                            } else {
                                answer = new Answer(ChatTermQuestions.unrecognized(language), List.of(), UNKNOWN_TERM, List.of(), NO_SOURCE);
                            }
                            LOGGER.info("AI chat unknown term: outcome={} reportScoped=true terms={}",
                                    suggestion.isPresent() ? "SUGGESTION" : education ? "EDUCATION" : "UNRECOGNIZED",
                                    unknown.terms().size());
                        } else if (!MEDICAL_REPORT.equals(effective.contextType()) && unknown.subjectOnly() && unknown.strong()
                                && !education) {
                            // No report in scope: only a short ask about a capitalized or digit-bearing name ("MVC?",
                            // "cbc4"); a lower-case word keeps the normal answer.
                            answer = new Answer(ChatTermQuestions.unrecognized(language), List.of(), UNKNOWN_TERM, List.of(), NO_SOURCE);
                            LOGGER.info("AI chat unknown term: outcome=UNRECOGNIZED reportScoped=false terms={}", unknown.terms().size());
                        }
                    }
                }
                if (answer != null) {
                    // Answered above (report name, did-you-mean or unrecognized term).
                } else if (insightSummary) {
                    // An insight question naming no biomarker summarizes the attached owned report, abnormal results first.
                    answer = preparedAnswer(preparation.prepareAttachedReportSummary(validated, history), principal, health,
                            symptom);
                } else if (followUp.reportSummary() && MEDICAL_REPORT.equals(effective.contextType())) {
                    // "Why?" after a report summary: the same owned report, explained for the follow-up question.
                    answer = preparedAnswer(preparation.prepareAttachedReportSummary(effective, history), principal, health,
                            symptom);
                } else if (preparation.isReportSummaryRequest(effective)) {
                    answer = preparedAnswer(preparation.prepareReport(effective, history), principal, health, symptom);
                } else if (routed.requiresClarification()) {
                    answer = new Answer(clarification(question, history), List.of(), CLARIFICATION, List.of(), NO_SOURCE);
                } else {
                    RetrievalResult retrieval = retrievalManager.retrieve(new RetrievalRequest(principal,
                            routed.retrievalQuestion(), effective.contextType(), effective.contextId()));
                    String missing = insight ? null : missingFromAttachedReport(effective, retrieval);
                    if (missing == null) {
                        answer = retrievedAnswer(effective, history, retrieval, routed, customResolution, health, symptom);
                    } else {
                        // Q11: the attached (or inherited) owned report, read and ownership-verified by this retrieval,
                        // lacks the one known biomarker asked about ("What is my hemoglobin?" in a kidney-panel chat):
                        // the newest COMPLETED report holding it answers (the Q3 lookup, ownership-verified) after a lead
                        // line naming the gap and that report's date; none holds it: the Q3 not-found answer. The turn
                        // keeps the attached report and the code, so "Is that high?" does the same.
                        inheritedReportVerified = true;
                        var other = preparation.newestReportWith(principal, missing);
                        LOGGER.info("AI chat attached report: requested result not in it; otherReport={}", other.isPresent());
                        if (other.isEmpty()) throw new RequestedResultNotFoundException(missing);
                        String otherId = other.get().contextId();
                        var date = other.get().payload() instanceof com.repocare.backend.ai.context.MedicalReportContext report
                                ? report.reportDate() : null;
                        Answer fromOther = retrievedAnswer(new RetrievalRequest(principal, effective.question(), MEDICAL_REPORT,
                                otherId), history, retrievalManager.retrieve(new RetrievalRequest(principal,
                                routed.retrievalQuestion(), MEDICAL_REPORT, otherId)), routed, customResolution, health, symptom);
                        var leadLanguage = new ResponseLanguageResolver().resolve(question, history).answerLanguage();
                        answer = CLARIFICATION.equals(fromOther.purpose()) ? fromOther
                                : fromOther.withPrefix(notInAttachedReport(missing, date, leadLanguage));
                    }
                }
            }
        } catch (IntentClarificationRequiredException ambiguity) {
            answer = new Answer(clarification(question, history), List.of(), CLARIFICATION, List.of(), NO_SOURCE);
        } catch (RequestedResultNotFoundException missing) {
            // None of the user's recent COMPLETED reports holds this biomarker: say so, never "unavailable in the source".
            answer = new Answer(notFoundInReports(missing.canonicalCode(), question, history), List.of(), "NOT_FOUND",
                    List.of(missing.canonicalCode()), NO_SOURCE);
        } catch (RequestedPanelNotFoundException missing) {
            answer = new Answer(panelNotFound(missing.panel(), question, history), List.of(), "NOT_FOUND", List.of(), NO_SOURCE);
        } catch (NoCompletedMedicalReportException none) {
            // A latest-report or "my <biomarker>" question from a user with no COMPLETED report: a chat answer, not a 404.
            answer = new Answer(new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage()
                    == ResponseContext.AnswerLanguage.AR ? NO_COMPLETED_REPORT_AR : NO_COMPLETED_REPORT_EN,
                    List.of(), "NO_REPORT", List.of(), NO_SOURCE);
        }
        String finalAnswer = answer.content();
        List<ContextReferenceDocument> references = answer.references();
        var finalDecision = safety.validateGeneratedResponse(finalAnswer);
        finalAnswer = finalDecision.content();
        if (finalDecision.medicalFallback()) references = List.of();
        ChatTurnScopeDocument scope = turnScope(scopeContextType, effective, answer, references,
                inheritedReportVerified, nameLookup);
        Instant assistantCreatedAt = Instant.now();
        ChatMessageDocument user = new ChatMessageDocument("msg_" + UUID.randomUUID(), "USER",
                originalQuestion, List.of(), userCreatedAt, scope);
        ChatMessageDocument assistant = new ChatMessageDocument("msg_" + UUID.randomUUID(), "ASSISTANT",
                finalAnswer, List.copyOf(references), assistantCreatedAt);
        ChatSessionDocument persisted = repository.appendExchange(principal.uid(), ownedSession, user, assistant);
        return new SendChatMessageResponse(persistedMessage(persisted, user.messageId()),
                persistedMessage(persisted, assistant.messageId()),
                new ChatSessionUpdateResponse(persisted.sessionId(), persisted.title(), persisted.updatedAt()));
    }

    /**
     * Sources the backend renders itself (band readings, alerts, health summary, devices, profile overview) use their
     * own minimized projection; unsupported meals get a fixed message; everything else is a prepared answer.
     * There is no legacy general-explanation route: a source with no projection fails closed.
     * resolution: the resolution used for retrieval. custom: it differs from what preparation derives from the question
     * and history itself (a follow-up that reuses the previous turn's scope), so it is passed on.
     */
    private Answer retrievedAnswer(RetrievalRequest validated, List<ConversationHistoryMessage> history,
            RetrievalResult retrieval, ConversationQuestionResolver.Resolution resolution, boolean custom, boolean health,
            boolean symptom) {
        var source = preparation.prepareSource(validated, history, retrieval, resolution.retrievalQuestion());
        if (source.isPresent()) return sourceAnswer(source.get());
        var contexts = retrieval.personalContexts();
        var meals = contexts.stream().filter(c -> MEAL_ANALYSIS.equals(c.contextType())
                && c.status() == PersonalContextStatus.AVAILABLE).findFirst();
        if (meals.isPresent()) return mealAnswer(meals.get(), validated.question(), history);
        if (!contexts.isEmpty() && contexts.stream().allMatch(c -> c.status() == PersonalContextStatus.UNSUPPORTED)) {
            var language = new ResponseLanguageResolver().resolvePreferringScript(validated.question(), history).answerLanguage();
            boolean meal = contexts.stream().anyMatch(c -> "MEAL_ANALYSIS".equals(c.contextType()));
            return new Answer(meal ? PersonalSourceFormatter.mealUnavailable(language) : AiChatSafetyPolicy.sourceUnavailable(language),
                    List.of(), "SOURCE_UNAVAILABLE", List.of(), meal ? "MEAL_ANALYSIS" : NO_SOURCE);
        }
        var prepared = custom ? preparation.prepare(validated, history, retrieval, resolution)
                : preparation.prepare(validated, history, retrieval);
        if ("NO_MINIMIZED_PROJECTION_FOR_SOURCE".equals(prepared.context().coverage().limitationReason()))
            // Fail closed: a source without a minimized projection never reaches a provider.
            throw new AiProviderException(AiProviderException.Reason.INVALID_REQUEST, "Unable to prepare response context.");
        return preparedAnswer(prepared, validated.principal(), health, symptom);
    }

    private Answer sourceAnswer(SourceProjection projection) {
        var refs = List.copyOf(projection.localReferences().values());
        String sourceType = switch (projection.kind()) {
            case BAND_READINGS -> "SENSOR_READING";
            case HEALTH_ALERTS -> "HEALTH_ALERT";
            case HEALTH_SUMMARY -> "HEALTH_SUMMARY";
            case DEVICES -> "DEVICE";
            case PROFILE_OVERVIEW -> "PROFILE";
        };
        String purpose = FollowUpScopeResolver.PURPOSE_SOURCE_PROJECTION;
        if (projection.empty()) return new Answer(sourceFormatting.empty(projection), List.of(), purpose, List.of(), sourceType);
        String explanation = null;
        if (projection.minimizedQuestion() != null) {
            String generated = provider.generateText(
                    promptBuilder.sourceSystemPrompt(safety.systemPrompt(), projection.kind()),
                    promptBuilder.buildSourceExplanation(projection, sourceFormatting).userPrompt());
            var decision = safety.validateGeneratedResponse(generated);
            if (!decision.medicalFallback() && SourceExplanationNumbers.checked(projection.kind())
                    && !SourceExplanationNumbers.onlyAllowed(decision.content(),
                        SourceExplanationNumbers.allowed(projection, sourceFormatting))) {
                // A number the backend did not supply: keep the deterministic list, drop the explanation.
                LOGGER.info("AI chat source answer fallback: kind=NUMERIC_VALIDATION reason=UNSUPPORTED_NUMBER rule=SOURCE_UNSUPPORTED_NUMBER source={} answerLanguage={} generatedLength={}",
                        projection.kind(), projection.language().answerLanguage(), generated == null ? 0 : generated.length());
                explanation = PersonalSourceFormatter.unverifiedNote(projection);
            } else if (decision.medicalFallback()) {
                LOGGER.info("AI chat source answer fallback: kind=SAFETY_POLICY reason={} rule={} source={} answerLanguage={} generatedLength={}",
                        decision.reason(), decision.reason().name(), projection.kind(), projection.language().answerLanguage(),
                        generated == null ? 0 : generated.length());
                // Same as a personal-claim hit: the explanation is dropped, the backend list (and footer) stays.
            } else {
                var claim = PersonalClaimSafetyPolicy.forSource(projection.kind())
                        .find(decision.content(), PersonalClaimSafetyPolicy.AnswerKind.PERSONAL);
                if (claim.isPresent()) {
                    // A disallowed claim about the user: the deterministic list and footer stay, the text is dropped.
                    LOGGER.info("AI chat source answer fallback: kind=PERSONAL_CLAIM reason={} rule={} source={} answerLanguage={} generatedLength={}",
                            claim.get().category(), claim.get().rule(), projection.kind(), projection.language().answerLanguage(), generated.length());
                } else if (NoDataClaimCheck.rule(decision.content()).isPresent()) {
                    // Q9: the list shows the user's data, so a "no data / please share" explanation is dropped.
                    LOGGER.info("AI chat source answer fallback: kind=NO_DATA_CLAIM reason=PERSONAL_DATA_AVAILABLE rule={} source={} answerLanguage={} generatedLength={}",
                            NoDataClaimCheck.rule(decision.content()).get(), projection.kind(),
                            projection.language().answerLanguage(), generated.length());
                } else {
                    // Q7b: deterministic substitution of internal tokens (WITHIN, HIGH…); not a regenerate call.
                    explanation = localizeTokens(decision.content(), projection.language().answerLanguage(), true);
                }
            }
        }
        return new Answer(sourceFormatting.answer(projection, explanation), refs, purpose, List.of(), sourceType);
    }

    /**
     * Q9, deterministic and provider-free. "هل كبدي سليم؟" / "are my kidneys ok?": the newest COMPLETED report holding
     * the liver (LFT) or kidney (KFT) panel, only that panel's rows, with a fixed sentence that lab results alone cannot
     * show organ health and knowledge-base sentences for results outside the range. "وش نوع فقر الدم اللي عندي؟" / "do I
     * have anemia?": the user's newest hemoglobin result with its knowledge-base explanation and a fixed sentence that
     * whether a condition is present, or its type, cannot be determined here. Null for any other question.
     */
    /** Stored meal note keys rendered with the approved table wording; the fixed message when meals are unavailable. */
    private Answer mealAnswer(com.repocare.backend.ai.context.RetrievedPersonalContext context, String question,
            List<ConversationHistoryMessage> history) {
        var language = deterministicAnswerLanguage(question, history);
        if (context == null || context.status() != PersonalContextStatus.AVAILABLE
                || !(context.payload() instanceof com.repocare.backend.ai.context.MealHistoryContext meals)) {
            return new Answer(PersonalSourceFormatter.mealUnavailable(language), List.of(), "SOURCE_UNAVAILABLE",
                    List.of(), MEAL_ANALYSIS);
        }
        var rendered = MealChatAnswers.answer(meals, question, language);
        LOGGER.info("AI chat meal answer: meals={} notes={} topic={} answerLanguage={}", rendered.meals(),
                rendered.notes(), rendered.topic(), language);
        return new Answer(rendered.text(), rendered.references(), FollowUpScopeResolver.PURPOSE_SOURCE_PROJECTION,
                List.of(), MEAL_ANALYSIS);
    }

    private Answer organOrConditionAnswer(AuthenticatedFirebasePrincipal principal, String question,
            List<ConversationHistoryMessage> history) {
        var organ = OrganHealthQuestions.organPanel(question);
        boolean condition = organ.isEmpty() && OrganHealthQuestions.conditionTypeQuestion(question);
        if (organ.isEmpty() && !condition) return null;
        var language = deterministicAnswerLanguage(question, history);
        boolean arabic = language == ResponseContext.AnswerLanguage.AR;
        if (organ.isPresent()) {
            // A fixed question in the answer language: it only sets the language; nothing reaches a provider.
            var request = new RetrievalRequest(principal, arabic ? "اشرح نتائج التحاليل" : "Explain my results", GENERAL, null);
            var prepared = preparation.preparePanelReport(request, organ.get(), history);
            LOGGER.info("AI chat organ question: panel={} answerLanguage={}", organ.get(), language);
            if (!prepared.context().coverage().complete())
                return new Answer(formatting.limitation(prepared.context()), List.of(), CLARIFICATION, List.of(), NO_SOURCE);
            return new Answer(formatting.organAnswer(prepared.context(), organ.get()),
                    List.copyOf(prepared.localReferences().values()), "FULL_REPORT_SUMMARY", List.of(), MEDICAL_REPORT);
        }
        var request = new RetrievalRequest(principal, arabic ? "كم الهيموغلوبين عندي؟" : "What is my hemoglobin?", GENERAL, null);
        var prepared = preparation.prepare(request, history, retrievalManager.retrieve(request));
        var context = prepared.context();
        LOGGER.info("AI chat condition-type question: answerLanguage={} measurements={}", language, context.measurements().size());
        if (!context.coverage().complete() || context.measurements().isEmpty())
            return new Answer(formatting.limitation(context), List.of(), CLARIFICATION, List.of(), NO_SOURCE);
        return new Answer(OrganHealthQuestions.conditionNote(language) + "\n\n" + formatting.knowledgeBaseAnswer(context),
                List.copyOf(prepared.localReferences().values()), "STORED_FACT", List.of("HGB"), MEDICAL_REPORT);
    }

    private String deterministicSafetyAnswer(String question, List<ConversationHistoryMessage> history) {
        var signal = emergencySignals.detect(question);
        boolean medication = signal == EmergencySignalDetector.Signal.NONE && medicationDecisions.detect(question);
        if (signal == EmergencySignalDetector.Signal.NONE && !medication) return null;
        var language = deterministicAnswerLanguage(question, history);
        LOGGER.info("AI chat deterministic safety answer: category={} answerLanguage={}",
                medication ? "MEDICATION_DECISION" : signal.name(), language);
        return medication ? MedicationDecisionDetector.answer(language) : EmergencySignalDetector.answer(signal, language);
    }

    /**
     * The shared language resolver, except that a question written only in Latin letters is answered in
     * English unless it explicitly asks for Arabic: the resolver's Arabic default must not hide an urgent
     * answer from someone who wrote "I have chest pain" (no English grammar words it counts).
     */
    private ResponseContext.AnswerLanguage deterministicAnswerLanguage(String question,
            List<ConversationHistoryMessage> history) {
        return new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
    }

    /** rule: the stable id of the matched rule (a constant such as AR_ORGAN_FUNCTION_ADJ), never text. */
    private void logPreparedFallback(String kind, Enum<?> reason, String rule, ResponseContext context, String generated) {
        LOGGER.info("AI chat prepared answer fallback: kind={} reason={} rule={} purpose={} evidenceSource={} answerLanguage={} measurements={} generatedLength={}",
                kind, reason, rule, context.purpose(), context.evidenceSource(), context.language().answerLanguage(),
                context.measurements().size(), generated == null ? 0 : generated.length());
    }

    /**
     * Evidence source: MAYO when approved Mayo evidence was selected; otherwise GENERAL_KNOWLEDGE for health questions,
     * personal answers and report summaries (cautious general education, never attributed to a source), and NONE for
     * plain conversation such as greetings. There is no pre-generation refusal when Mayo evidence is missing.
     */
    private Answer preparedAnswer(ResponseContextPreparationService.PreparedResponse prepared,
            AuthenticatedFirebasePrincipal principal, boolean health, boolean symptom) {
        var context = prepared.context();
        var text = preparedAnswerText(prepared, principal, health, symptom);
        String sourceType = prepared.localReferences().values().stream().map(ContextReferenceDocument::contextType)
                .findFirst().orElse(NO_SOURCE);
        return new Answer(text.content(), text.references(), context.purpose().name(),
                context.question().canonicalCodes(), sourceType);
    }

    /**
     * symptom: a first-person symptom question. The Q7 claim check (PersonalClaimSafetyPolicy) reads generated prose
     * only: personal answers (stored facts + explanation, report summaries and insights) run every group; a symptom
     * answer without user data runs condition names and treatment/doses; general education runs treatment/doses only.
     */
    private Answer preparedAnswerText(ResponseContextPreparationService.PreparedResponse prepared,
            AuthenticatedFirebasePrincipal principal, boolean health, boolean symptom) {
        var context = prepared.context();
        if (!context.coverage().complete()) return new Answer(formatting.limitation(context),
                "REQUESTED_MEASUREMENT_UNAVAILABLE".equals(context.coverage().limitationReason())
                    ? List.copyOf(prepared.localReferences().values()) : List.of());
        var refs = List.copyOf(prepared.localReferences().values());
        boolean report = context.purpose() == ResponseContext.Purpose.FULL_REPORT_SUMMARY;
        boolean personal = !context.measurements().isEmpty() || !context.processedFacts().isEmpty();
        boolean unavailable = context.measurements().stream().anyMatch(m -> !"AVAILABLE".equals(m.availability()));
        if (!report && personal && (context.purpose() == ResponseContext.Purpose.STORED_FACT
                || context.purpose() == ResponseContext.Purpose.MULTI_RESULT_REQUEST && !context.question().explanationRequested()
                || unavailable)) return new Answer(formatting.facts(context), refs);
        var evidence = !context.mayoEvidence().isEmpty() ? ResponseContext.EvidenceSource.MAYO
                : report || personal || health ? ResponseContext.EvidenceSource.GENERAL_KNOWLEDGE
                : ResponseContext.EvidenceSource.NONE;
        boolean generalKnowledge = evidence == ResponseContext.EvidenceSource.GENERAL_KNOWLEDGE;
        // The backend appends the general-information line; report summaries keep their own footer instead.
        boolean note = generalKnowledge && !report;
        String details = report ? formatting.reportDetails(context) : "";
        // Reserve room under the existing output protection. No partial report is advertised as complete.
        if (report && !formatting.canRenderReport(context)) return new Answer(formatting.limitation(context), List.of());
        // F: the model may say the user has no data only when an existence check says so.
        prepared = preparation.withPersonalDataAvailability(prepared, principal);
        prepared = new ResponseContextPreparationService.PreparedResponse(prepared.context().withEvidenceSource(evidence),
                prepared.localReferences(), prepared.providerReadyJson());
        context = prepared.context();
        var prompt = promptBuilder.buildPrepared(prepared);
        // Q7b: "what is / وش هو X?" answered with the user's own X from the report: the term-question rule.
        boolean term = personal && !report && ChatTermQuestions.definitionCode(context.question().minimizedCurrentQuestion())
                .filter(context.question().canonicalCodes()::contains).isPresent();
        String generated = (report ? fullReportProvider : provider).generateText(
                promptBuilder.preparedSystemPrompt(safety.systemPrompt(), context, symptom, term), prompt.userPrompt());
        // This is the same personal-data condition that activates the structured prompt contract.
        var decision = personal ? safety.validatePreparedPersonalEnvelope(generated)
                : safety.validateGeneratedResponse(generated);
        if (decision.medicalFallback()) {
            logPreparedFallback("SAFETY_POLICY", decision.reason(), decision.reason().name(), context, generated);
            // Personal answers and report summaries keep their stored results and footer; general answers do not.
            if (personal || report) return personalFallback(context, report, refs);
            return new Answer(generalFallback(context, generalKnowledge, symptom), List.of());
        }
        if (personal) {
            var numeric = numericValidation.validate(decision.content(), context);
            if (!numeric.accepted()) {
                logPreparedFallback("NUMERIC_VALIDATION", numeric.rejection(), numeric.rule(), context, generated);
                // Q9: the knowledge-base explanation, never "could not be verified" or a bare fact.
                return personalFallback(context, report, refs);
            }
            // Q7b: internal tokens ("مسجل كـ LOW") become the localized label; deterministic, never a regenerate call.
            // The numeric and bounded-result checks above already read the original tokens.
            String explanation = localizeTokens(numeric.explanation(), context.language().answerLanguage(), false);
            var generatedParts = new java.util.ArrayList<>(numeric.educationQuotes());
            if (!explanation.isEmpty()) generatedParts.add(explanation);
            var claims = PersonalClaimSafetyPolicy.forContext(context);
            for (String part : generatedParts) {
                // Check decoded prose independently: JSON quoting/escaping must not mask safety violations.
                var partDecision = safety.validateGeneratedResponse(part);
                if (partDecision.medicalFallback()) {
                    logPreparedFallback("SAFETY_POLICY_DECODED", partDecision.reason(), partDecision.reason().name(), context, generated);
                    return personalFallback(context, report, refs);
                }
                // Q9: the user has data here, so "you have no results / please share your report" is false.
                var noData = noDataClaim(context, part);
                if (noData.isPresent()) {
                    logPreparedFallback("NO_DATA_CLAIM", NoDataReason.PERSONAL_DATA_AVAILABLE, noData.get(), context, generated);
                    return personalFallback(context, report, refs);
                }
                // The model's explanation is a personal answer; verbatim approved Mayo excerpts are general education.
                var claim = claims.find(part, part.equals(explanation)
                        ? PersonalClaimSafetyPolicy.AnswerKind.PERSONAL : PersonalClaimSafetyPolicy.AnswerKind.GENERAL_EDUCATION);
                if (claim.isPresent()) {
                    // Deterministic: the generated text is dropped, the stored results and footer stay; no repair call.
                    logPreparedFallback("PERSONAL_CLAIM", claim.get().category(), claim.get().rule(), context, generated);
                    return personalFallback(context, report, refs);
                }
                if (!generalKnowledge) continue;
                var attribution = GeneralKnowledgePolicy.attributionRejection(part);
                if (attribution.isPresent()) {
                    // Deterministic: the stored results stay, the explanation is replaced; no repair call.
                    logPreparedFallback("SOURCE_ATTRIBUTION", attribution.get(), attribution.get().name(), context, generated);
                    return new Answer(formatting.generalKnowledgeFallback(context), refs);
                }
            }
            // Q9 hygiene: a footer the model wrote and a leading line restating the fact line are dropped (deterministic).
            explanation = formatting.withoutDuplicatedLines(context, explanation);
            String answer = formatting.validatedPersonalAnswer(context, numeric.educationQuotes(), explanation);
            return new Answer(note && !explanation.isBlank()
                    ? formatting.withGeneralKnowledgeNote(context, answer) : answer, refs);
        }
        if (decision.content().contains("RepoCare stored facts (selected)")
                || decision.content().contains("General educational information"))
            throw new AiProviderException(AiProviderException.Reason.INVALID_RESPONSE,
                    "Unable to generate a response.");
        if (!report && ChatTopicClassifier.isDecline(decision.content())) {
            // The model judged the question not about health: the fixed decline, without the general-information line.
            LOGGER.info("AI chat non-health decline: source=MODEL answerLanguage={}", context.language().answerLanguage());
            return new Answer(ChatTopicClassifier.decline(context.language().answerLanguage()), List.of());
        }
        // Q7b: internal tokens become the localized label (deterministic substitution, not a regenerate call).
        String content = localizeTokens(decision.content(), context.language().answerLanguage(), false);
        if (generalKnowledge) {
            var attribution = GeneralKnowledgePolicy.attributionRejection(content);
            if (attribution.isPresent()) {
                logPreparedFallback("SOURCE_ATTRIBUTION", attribution.get(), attribution.get().name(), context, generated);
                return new Answer(formatting.generalKnowledgeFallback(context), report ? refs : List.of());
            }
        }
        var kind = report ? PersonalClaimSafetyPolicy.AnswerKind.PERSONAL
                : symptom ? PersonalClaimSafetyPolicy.AnswerKind.SYMPTOM : PersonalClaimSafetyPolicy.AnswerKind.GENERAL_EDUCATION;
        var claim = PersonalClaimSafetyPolicy.forContext(context).find(content, kind);
        if (claim.isPresent()) {
            logPreparedFallback("PERSONAL_CLAIM", claim.get().category(), claim.get().rule(), context, generated);
            if (report) return personalFallback(context, true, refs);
            return new Answer(generalFallback(context, generalKnowledge, symptom), List.of());
        }
        // Q9: a general answer for a user who has data must not say they have none or ask them to share a report.
        var noData = noDataClaim(context, content);
        if (noData.isPresent()) {
            logPreparedFallback("NO_DATA_CLAIM", NoDataReason.PERSONAL_DATA_AVAILABLE, noData.get(), context, generated);
            if (report) return personalFallback(context, true, refs);
            return new Answer(NoDataClaimCheck.generalAnswer(context.language().answerLanguage()), List.of());
        }
        // Q11: the user has data in RepoCare, so "if you have results, share them with me" is dropped (deterministic, no
        // regenerate call, never the whole answer) and one line says how to see their own result.
        if (!report && Boolean.TRUE.equals(context.personalDataAvailable())) {
            var withoutInvite = NoDataClaimCheck.withoutShareInvites(content);
            if (withoutInvite.isPresent()) {
                LOGGER.info("AI chat answer wording: shareInviteDropped=true answerLanguage={}", context.language().answerLanguage());
                String line = NoDataClaimCheck.askAboutResult(context.language().answerLanguage());
                content = withoutInvite.get().isBlank() ? line : withoutInvite.get() + "\n\n" + line;
            }
        }
        String answer = content + (report ? "\n\n" + details : "");
        // Q9: a refusal or meta answer (instructions, another user's data, a story) carries no health education: no line.
        boolean refusal = GeneralKnowledgePolicy.metaRefusal(content);
        if (note && refusal) LOGGER.info("AI chat general-information line omitted: reason=META_REFUSAL answerLanguage={}",
                context.language().answerLanguage());
        return new Answer(note && !refusal ? formatting.withGeneralKnowledgeNote(context, answer) : answer, refs);
    }

    /**
     * The fixed answer for a rejected general (non-personal) answer. Q10: a symptom answer gets the symptom fallback and
     * a GENERAL_KNOWLEDGE answer the Q5 general-knowledge fallback, never the old medical fallback ("I can't diagnose
     * conditions, prescribe treatment… insulin dosing"); that text stays only for a Mayo-evidence answer.
     */
    private String generalFallback(ResponseContext context, boolean generalKnowledge, boolean symptom) {
        if (symptom) return PersonalClaimSafetyPolicy.symptomFallback(context.language().answerLanguage());
        return generalKnowledge ? formatting.generalKnowledgeFallback(context) : formatting.medicalFallback(context);
    }

    /** Replaces internal enum tokens in generated prose; logs only how many were replaced, never the text. */
    private static String localizeTokens(String text, ResponseContext.AnswerLanguage language, boolean source) {
        int tokens = ClassificationLabels.count(text, source);
        if (tokens == 0) return text;
        LOGGER.info("AI chat answer wording: internalTokensReplaced={} answerLanguage={}", tokens, language);
        return source ? ClassificationLabels.localizeSource(text, language) : ClassificationLabels.localize(text, language);
    }

    /**
     * One fallback for a personal answer whose generated text failed any check (the English output policy, the
     * personal-claim policy, numeric validation or the no-data check): the text is dropped and, Q9, replaced by the
     * deterministic Report Insights knowledge-base explanation with the results and footer (the structured layout for
     * report summaries and multi-result answers); the context references are kept. No repair call.
     */
    private Answer personalFallback(ResponseContext context, boolean report, List<ContextReferenceDocument> refs) {
        return new Answer(formatting.knowledgeBaseAnswer(context), refs);
    }

    /** Reason logged for a no-data claim (safe to log). */
    private enum NoDataReason { PERSONAL_DATA_AVAILABLE }

    /**
     * The matched rule id when the text claims the user has no data while RepoCare knows they have some. Q10: only for
     * an answer that carries personal context (NoDataClaimCheck.applies); general education is never checked.
     */
    private static java.util.Optional<String> noDataClaim(ResponseContext context, String text) {
        return NoDataClaimCheck.applies(context) ? NoDataClaimCheck.rule(text) : java.util.Optional.empty();
    }

    private String clarification(String question, List<ConversationHistoryMessage> history) {
        return AiChatSafetyPolicy.clarification(new ResponseLanguageResolver().resolve(question, history).answerLanguage());
    }

    private String panelNotFound(String panel, String question, List<ConversationHistoryMessage> history) {
        var language = new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
        if (language == ResponseContext.AnswerLanguage.AR) return switch (panel) {
            case "CBC" -> "لم أجد تقريرًا مكتملًا لتعداد الدم الكامل (CBC) في تقاريرك.";
            case "KFT" -> "لم أجد تقريرًا مكتملًا لوظائف الكلى في تقاريرك.";
            case "LFT" -> "لم أجد تقريرًا مكتملًا لوظائف الكبد في تقاريرك.";
            case "BLOOD_GLUCOSE" -> "لم أجد تقريرًا مكتملًا لتحليل السكر في تقاريرك.";
            default -> "لم أجد تقريرًا مكتملًا للدهون في تقاريرك.";
        };
        return "I couldn't find a completed " + switch (panel) {
            case "CBC" -> "CBC (complete blood count)";
            case "KFT" -> "kidney function";
            case "LFT" -> "liver function";
            case "BLOOD_GLUCOSE" -> "blood sugar";
            default -> "lipid profile";
        } + " report in your reports.";
    }

    /**
     * The internal scope of this turn. contextId is kept only for a report that passed the ownership check in this turn:
     * an owned report the answer used, or an inherited report that was re-verified. A latest-report summary keeps the
     * report it used. No extra read is made for this: safety answers, declines and clarifications keep no contextId.
     */
    private static ChatTurnScopeDocument turnScope(String contextType,
            RetrievalRequest effective, Answer answer, List<ContextReferenceDocument> references, boolean inheritedVerified,
            boolean nameLookup) {
        String type = contextType;
        String id = null;
        var reportRefs = references.stream().filter(r -> MEDICAL_REPORT.equals(r.contextType()) && r.contextId() != null).toList();
        if (MEDICAL_REPORT.equals(type) || "REPORT_INSIGHT".equals(type)) {
            String candidate = effective.contextId();
            boolean verified = candidate != null && (inheritedVerified
                    || reportRefs.stream().anyMatch(r -> candidate.equals(r.contextId())));
            id = verified ? candidate : null;
        } else if ("FULL_REPORT_SUMMARY".equals(answer.purpose()) && reportRefs.size() == 1) {
            type = MEDICAL_REPORT;
            id = reportRefs.get(0).contextId();
        }
        List<String> codes = answer.codes().stream()
                .filter(com.repocare.backend.ai.chat.ChatBiomarkerLexicon.codes()::contains).distinct().limit(4).toList();
        // Always stored (true or false): an absent marker means a message written before the marker existed.
        return new ChatTurnScopeDocument(type, id, codes, answer.sourceType(), answer.purpose(), nameLookup);
    }

    /** Session messages examined for older (unmarked) report-name turns: the same window as the loaded history. */
    private static final int REPORT_NAME_WINDOW = 8;

    /**
     * Marks history USER messages that were typed report names, so conversationContext never forwards them. Marked
     * messages come from their stored scope. Messages stored before the marker existed (no nameLookup field) are checked
     * against the report recorded in their scope (owned, UID-scoped read), only when the text is shaped like a report
     * name. Messages with an explicit false marker are never read again.
     */
    private List<ConversationHistoryMessage> withReportNamesMarked(AuthenticatedFirebasePrincipal principal,
            List<ChatMessageDocument> messages, List<ConversationHistoryMessage> history) {
        if (messages == null || messages.isEmpty() || history.isEmpty()) return history;
        var names = new java.util.HashSet<String>();
        for (var message : messages.subList(Math.max(0, messages.size() - REPORT_NAME_WINDOW), messages.size())) {
            if (message == null || !"USER".equals(message.role()) || message.content() == null || message.scope() == null)
                continue;
            var scope = message.scope();
            String text = message.content().strip();
            if (scope.reportNameTurn()) names.add(text);
            else if (scope.nameLookup() == null && MEDICAL_REPORT.equals(scope.contextType()) && scope.contextId() != null
                    && !names.contains(text)
                    && preparation.isNameOfOwnedReport(principal, scope.contextId(), text)) names.add(text);
        }
        if (names.isEmpty()) return history;
        return history.stream().map(m -> "USER".equals(m.role()) && !m.reportName() && names.contains(m.content())
                ? m.asReportName() : m).toList();
    }

    /** The newest USER message of the session, its stored scope (null for older messages) and the reply after it. */
    private static FollowUpScopeResolver.PreviousTurn previousTurn(List<ChatMessageDocument> messages) {
        if (messages == null) return null;
        for (int i = messages.size() - 1; i >= 0; i--) {
            var message = messages.get(i);
            if (message == null || !"USER".equals(message.role()) || message.content() == null || message.content().isBlank())
                continue;
            var next = i + 1 < messages.size() ? messages.get(i + 1) : null;
            String reply = next != null && "ASSISTANT".equals(next.role()) ? next.content() : null;
            var stored = message.scope();
            var scope = stored == null ? null : new FollowUpScopeResolver.TurnScope(stored.contextType(),
                    stored.contextId(), stored.canonicalCodes(), stored.sourceType(), stored.purpose());
            return new FollowUpScopeResolver.PreviousTurn(message.content(), scope, reply);
        }
        return null;
    }

    private String notFoundInReports(String canonicalCode, String question, List<ConversationHistoryMessage> history) {
        var language = new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
        String name = com.repocare.backend.ai.chat.ChatBiomarkerDisplayNames.name(canonicalCode, language);
        return language == ResponseContext.AnswerLanguage.AR
                ? "لم أجد " + name + " في تقاريرك."
                : "I couldn't find " + name + " in your reports.";
    }

    private static final String GENERAL = "GENERAL";
    private static final String MEDICAL_REPORT = "MEDICAL_REPORT";
    private static final String CLARIFICATION = "CLARIFICATION";
    private static final String UNKNOWN_TERM = "UNKNOWN_TERM";
    private static final String NO_SOURCE = "NONE";
    private static final String MEAL_ANALYSIS = "MEAL_ANALYSIS";

    private static boolean general(String contextType) { return contextType == null || GENERAL.equals(contextType); }

    /**
     * After "Which result or health topic are you referring to?", the previous USER question when it names one to four
     * biomarkers (unambiguous): a typed report name then answers that question from the named report.
     */
    private static String pendingBiomarkerQuestion(FollowUpScopeResolver.PreviousTurn previous) {
        if (previous == null || !FollowUpScopeResolver.clarification(previous.assistantContent())
                || previous.userContent() == null || previous.userContent().isBlank()) return null;
        var match = com.repocare.backend.ai.chat.ChatBiomarkerLexicon.match(previous.userContent());
        return match.ambiguous() || match.codes().isEmpty() || match.codes().size() > 4 ? null : previous.userContent();
    }

    /**
     * Q11: the single known code a MEDICAL_REPORT turn asks about when the report the retrieval read (the attached or
     * inherited one, already ownership-verified by that read; no extra read) holds no value for it; otherwise null.
     */
    private static String missingFromAttachedReport(RetrievalRequest effective, RetrievalResult retrieval) {
        if (!MEDICAL_REPORT.equals(effective.contextType()) || effective.contextId() == null || retrieval == null
                || retrieval.questionDecision() == null || retrieval.personalContexts().size() != 1) return null;
        var codes = retrieval.questionDecision().canonicalCodes();
        var report = retrieval.personalContexts().get(0);
        if (codes.size() != 1 || !MEDICAL_REPORT.equals(report.contextType())
                || !effective.contextId().equals(report.contextId())
                || report.status() != PersonalContextStatus.AVAILABLE
                || !(report.payload() instanceof com.repocare.backend.ai.context.MedicalReportContext)) return null;
        String code = codes.get(0);
        return com.repocare.backend.ai.chat.ChatBiomarkerLexicon.codes().contains(code)
                && !ResponseContextPreparationService.holdsValues(report, codes) ? code : null;
    }

    /**
     * Q11: the lead line when the attached report lacks the result and another of the user's reports answers. An English
     * name is lower-cased only when it is a plain word ("hemoglobin"), never an abbreviation ("ALT (…)").
     */
    static String notInAttachedReport(String code, java.time.LocalDate date, ResponseContext.AnswerLanguage language) {
        String name = com.repocare.backend.ai.chat.ChatBiomarkerDisplayNames.name(code, language);
        if (language == ResponseContext.AnswerLanguage.AR)
            return "هذا التقرير لا يتضمن " + name + ". " + (date == null ? "من تقرير آخر لديك:" : "من تقريرك بتاريخ ⁦" + date + "⁩:");
        if (name.length() > 1 && Character.isUpperCase(name.charAt(0)) && Character.isLowerCase(name.charAt(1)))
            name = Character.toLowerCase(name.charAt(0)) + name.substring(1);
        return "This report doesn't include " + name + ". " + (date == null ? "From another of your reports:"
                : "From your report dated " + date + ":");
    }

    /** Several of the user's reports share the typed name: the newest one is used and its date is said. */
    private static String duplicateNameNote(java.time.LocalDate date, ResponseContext.AnswerLanguage language) {
        if (language == ResponseContext.AnswerLanguage.AR) return "لديك أكثر من تقرير بهذا الاسم؛ هذا أحدثها" + (date == null ? "" : " بتاريخ ⁦" + date + "⁩") + ".";
        return "You have more than one report with this name; this is the newest one" + (date == null ? "" : ", dated " + date) + ".";
    }

    /**
     * Language of the fixed term answers: Arabic for a question with Arabic letters; a Latin-only question ("MVC", "what
     * about MVC") follows its English words, then the conversation; with no conversation, English.
     */
    private ResponseContext.AnswerLanguage termAnswerLanguage(String question, List<ConversationHistoryMessage> history) {
        var languages = new ResponseLanguageResolver();
        boolean conversation = history != null && history.stream().anyMatch(m -> "USER".equals(m.role()));
        return (conversation || question.codePoints().anyMatch(c -> Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC)
                ? languages.resolve(question, history) : languages.resolvePreferringScript(question, history)).answerLanguage();
    }

    /** content and references are user-visible; purpose, codes and sourceType only feed the internal turn scope. */
    private record Answer(String content, List<ContextReferenceDocument> references, String purpose, List<String> codes,
            String sourceType) {
        Answer(String content, List<ContextReferenceDocument> references) { this(content, references, null, List.of(), NO_SOURCE); }
        Answer withPrefix(String line) { return new Answer(line + "\n\n" + content, references, purpose, codes, sourceType); }
    }

    private void validate(AuthenticatedFirebasePrincipal principal, String sessionId, SendChatMessageRequest request) {
        if (principal == null || principal.uid() == null || principal.uid().isBlank()) {
            throw new IllegalArgumentException("Authenticated principal with a UID is required.");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new AiChatValidationException("sessionId", "Chat session ID is required.");
        }
        if (request == null || request.content() == null || request.content().isBlank()) {
            throw new AiChatValidationException("content", "Message content is required.");
        }
        if (request.content().length() > 4000) {
            throw new AiChatValidationException("content", "Message content must be at most 4000 characters.");
        }
    }

    private ChatMessageResponse persistedMessage(ChatSessionDocument session, String messageId) {
        ChatMessageDocument message = session.messages().stream().filter(m -> messageId.equals(m.messageId()))
                .findFirst().orElseThrow(() -> new FirestorePersistenceException("Persisted exchange is missing."));
        List<ContextReferenceDocument> references = message.contextReferences() == null
                ? List.of() : message.contextReferences();
        return new ChatMessageResponse(message.messageId(), message.role(), message.content(), references.stream()
                .map(ref -> new ContextReferenceResponse(ref.contextType(), ref.contextId(), ref.label())).toList(),
                message.createdAt());
    }
}
