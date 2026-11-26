package com.repocare.backend.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;

import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.ai.meal.MealAiAnalyzer;
import com.repocare.backend.ai.meal.MealAiResult;
import com.repocare.backend.ai.meal.ReviewedMealAiAnalyzer;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.meal.dto.MealRiskLevel;
import com.repocare.backend.meal.notes.MealNotesService;
import com.repocare.backend.meal.notes.StoredMealNote;
import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class MealAnalysisServiceTests {

    static final String COMPLETED = """
            {"status":"COMPLETED","detectedFoods":[{"name":"Rice","category":"WHITE_RICE_REFINED_GRAINS","confidence":null}],
            "estimatedCalories":210,"nutritionSummary":"Visible rice."}
            """;
    static final String SODA_AND_RICE = """
            {"status":"COMPLETED","detectedFoods":[{"name":"Soft drink","category":"SUGARY_DRINK","confidence":null},
            {"name":"Rice","category":"WHITE_RICE_REFINED_GRAINS","confidence":null}],
            "estimatedCalories":500,"nutritionSummary":"Soft drink and rice."}
            """;
    static final String WATER = """
            {"status":"COMPLETED","detectedFoods":[{"name":"Water","category":"UNSWEETENED_DRINK","confidence":null}],
            "estimatedCalories":0,"nutritionSummary":"A glass of water."}
            """;
    static final String FAILED = """
            {"status":"FAILED","detectedFoods":[],"estimatedCalories":null,
            "nutritionSummary":"Please upload a clearer image."}
            """;
    private static final MockMultipartFile IMAGE = new MockMultipartFile(
            "image", "meal.bin", "application/octet-stream", MealTestImages.WEBP_LOSSLESS);

    private final MealStore store = mock(MealStore.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);

    @Test
    void defaultAnalysisCallsVisionOnceAndSavesOwnedMeal() throws Exception {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            assertThat(user).contains("Lunch", "Homemade");
            // The provider gets the decoded, re-encoded JPEG copy; the store keeps the original WebP.
            assertThat(type).isEqualTo("image/jpeg");
            assertThat(bytes).startsWith((byte) 0xFF, (byte) 0xD8, (byte) 0xFF);
            return COMPLETED;
        };
        MealAnalysisResponse result = service(vision, false)
                .analyze("uid", List.of(IMAGE), "Lunch", "Homemade", InsightLanguage.ARABIC);

        assertThat(prompts).singleElement().asString().contains("written in Arabic");
        assertThat(result.status()).isEqualTo(MealAnalysisStatus.COMPLETED);
        String path = "users/uid/meal-images/" + result.mealId() + "/original";
        var ordered = inOrder(store);
        ordered.verify(store).storeImage(path, IMAGE.getBytes(), "image/webp");
        ordered.verify(store).save(eq("uid"), eq(path), argThat(meal -> meal.mealId().equals(result.mealId())));
    }

    @Test
    void reviewUsesTheRequestedLanguageForBothCalls() {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            return COMPLETED;
        };
        service(vision, true)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ARABIC);
        assertThat(prompts).hasSize(2).allSatisfy(prompt -> assertThat(prompt).contains("written in Arabic"));
    }

    @Test
    void failedResultIsPersistedAndSkipsReview() {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            return FAILED;
        };
        MealAnalysisResponse result = service(vision, true)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);
        assertThat(prompts).singleElement().asString().contains("written in English");
        assertThat(result.status()).isEqualTo(MealAnalysisStatus.FAILED);
        verify(store).save(eq("uid"), eq("users/uid/meal-images/" + result.mealId() + "/original"),
                argThat(meal -> meal.mealId().equals(result.mealId())));
        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.UNKNOWN);
        assertThat(result.mealNotes()).isEmpty();
        // A failed analysis never reads the user's reports.
        verifyNoInteractions(reports);
    }

    @Test
    void providerExceptionsPropagateWithoutPersisting() {
        VisionProvider vision = (system, user, bytes, type) -> {
            throw new AiProviderException(AiProviderException.Reason.INVALID_RESPONSE, "Provider failed.");
        };
        MealAnalysisService service = service(vision, false);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isInstanceOf(AiProviderException.class);
        verifyNoInteractions(store);
    }

    @Test
    void deleteRemovesImageBeforeDocument() {
        String path = "users/uid/meal-images/meal/original";
        when(store.find("uid", "meal")).thenReturn(Optional.of(new MealStore.OwnedMeal(storedMeal(List.of()), path)));
        service((system, user, bytes, type) -> COMPLETED, false).delete("uid", "meal");
        var ordered = inOrder(store);
        ordered.verify(store).deleteImage(path);
        ordered.verify(store).delete("meal");
    }

    @Test
    void unsuccessfulDocumentWriteCleansUpImage() {
        var failure = new IllegalStateException("Write failed.");
        doThrow(failure).when(store).save(any(), any(), any());
        MealAnalysisService service = service((system, user, bytes, type) -> COMPLETED, false);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isSameAs(failure);
        var ordered = inOrder(store);
        ordered.verify(store).save(any(), any(), any());
        ordered.verify(store).deleteImage(any());
    }

    @Test
    void corruptImageWithAValidSignatureIsRejectedBeforeAnyAiCallOrLimitUse() {
        AtomicInteger calls = new AtomicInteger();
        MealAnalysisRateLimiter limiter = new MealAnalysisRateLimiter(1, 1, FIXED_CLOCK);
        MealAnalysisService service = service((system, user, bytes, type) -> {
            calls.incrementAndGet();
            return COMPLETED;
        }, limiter, false);
        byte[] corrupt = java.util.Arrays.copyOf(MealTestImages.png(64, 64), 60);

        assertThatThrownBy(() -> service.analyze("uid", List.of(new MockMultipartFile("image", corrupt)),
                null, null, InsightLanguage.ENGLISH))
                .isInstanceOfSatisfying(MealRequestException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(400);
                    assertThat(exception.getMessage()).isEqualTo("Meal image could not be read.");
                });

        assertThat(calls).hasValue(0);
        verifyNoInteractions(store);
        // The rejected upload did not use the single allowed analysis.
        service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);
        assertThat(calls).hasValue(1);
    }

    @Test
    void rateLimitIsCheckedBeforeTheAiCall() {
        AtomicInteger calls = new AtomicInteger();
        MealAnalysisService service = service((system, user, bytes, type) -> {
            calls.incrementAndGet();
            return COMPLETED;
        }, new MealAnalysisRateLimiter(1, 50, FIXED_CLOCK), false);

        service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isInstanceOf(MealRateLimitException.class);

        assertThat(calls).hasValue(1);
    }

    @Test
    void largeUploadIsSentDownscaledButStoredAsUploaded() {
        byte[] upload = MealTestImages.noisePng(1250, 1250, 7);
        List<byte[]> sent = new ArrayList<>();
        service((system, user, bytes, type) -> {
            sent.add(bytes);
            return COMPLETED;
        }, false).analyze("uid", List.of(new MockMultipartFile("image", upload)), null, null, InsightLanguage.ENGLISH);

        assertThat(sent).singleElement().satisfies(bytes -> {
            assertThat(bytes.length).isLessThanOrEqualTo(MealImagePreparer.MAX_PROVIDER_BYTES);
            assertThat(java.util.Base64.getEncoder().encodeToString(bytes).length()).isLessThanOrEqualTo(5_000_000);
        });
        verify(store).storeImage(any(), org.mockito.ArgumentMatchers.eq(upload),
                org.mockito.ArgumentMatchers.eq("image/png"));
    }

    @Test
    void storageFailureLogsTheMealIdOnly(org.springframework.boot.test.system.CapturedOutput output) {
        doThrow(new MealStorageException(new RuntimeException("SENTINEL storage detail")))
                .when(store).storeImage(any(), any(), any());
        MealAnalysisService service = service((system, user, bytes, type) -> COMPLETED, false);

        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), "SENTINEL-NAME", null,
                InsightLanguage.ENGLISH)).isInstanceOf(MealStorageException.class);

        assertThat(output.getOut()).containsPattern(
                "WARN .*Meal image upload failed mealId=[0-9a-f-]{36}: com.repocare.backend.meal.MealStorageException");
        assertThat(output.getAll()).doesNotContain("SENTINEL");
    }

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-26T08:00:00Z"), ZoneOffset.UTC);

    // ---- Meal notes ----

    @Test
    void completedMealGetsNotesFromTheNewestFlaggedReportInTheRequestLanguage() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("rep-old", LocalDate.parse("2026-01-10"), biomarker("HBA1C", "NORMAL", ReferenceSource.REPORT)),
                report("rep-new", LocalDate.parse("2026-06-20"), biomarker("HBA1C", "HIGH", ReferenceSource.REPORT))));

        MealAnalysisResponse english = service((system, user, bytes, type) -> SODA_AND_RICE, false)
                .analyze("uid", List.of(IMAGE), "Lunch", null, InsightLanguage.ENGLISH);

        assertThat(english.riskLevel()).isEqualTo(MealRiskLevel.ATTENTION);
        assertThat(english.detectedFoods()).extracting(food -> food.category())
                .containsExactly("SUGARY_DRINK", "WHITE_RICE_REFINED_GRAINS");
        assertThat(english.mealNotes()).extracting(note -> note.key())
                .containsExactly("SUGARY_DRINK_SUGARS", "REFINED_GRAINS_GLUCOSE");
        assertThat(english.mealNotes()).extracting(note -> note.kind()).containsExactly("LIMIT", "LIMIT");
        assertThat(english.mealNotes().get(0)).satisfies(note -> {
            assertThat(note.text()).isEqualTo("Your report from 2026-06-20 shows HbA1c above the reference range. "
                    + "WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main "
                    + "source. You may want to discuss your diet with your doctor.");
            assertThat(note.biomarker()).isEqualTo("HBA1C");
            assertThat(note.reportDate()).isEqualTo(LocalDate.parse("2026-06-20"));
            assertThat(note.source()).isEqualTo("WHO Healthy diet fact sheet");
        });
        var saved = org.mockito.ArgumentCaptor.forClass(MealRecord.class);
        verify(store).save(eq("uid"), any(), saved.capture());
        assertThat(saved.getValue().notes()).extracting(StoredMealNote::reportId).containsOnly("rep-new");
        assertThat(saved.getValue().notesVersion()).isEqualTo("v2");

        MealAnalysisResponse arabic = service((system, user, bytes, type) -> SODA_AND_RICE, false)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ARABIC);
        assertThat(arabic.mealNotes().get(0).text()).isEqualTo("يُظهر تقريرك بتاريخ \u20662026-06-20\u2069 أن "
                + "السكر التراكمي (HbA1c) أعلى من النطاق المرجعي. توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل "
                + "من 10% من الطاقة اليومية، والمشروبات المحلّاة من أبرز مصادرها. قد ترغب في مناقشة نظامك الغذائي مع طبيبك.");
        assertThat(arabic.mealNotes().get(0).source()).isEqualTo("صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية");
    }

    @Test
    void positiveNotesAloneAreShownButDoNotMakeTheMealAttention() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("rep-1", LocalDate.parse("2026-06-20"), biomarker("HBA1C", "HIGH", ReferenceSource.REPORT))));
        String lentilsAndSalad = """
                {"status":"COMPLETED","detectedFoods":[{"name":"Lentil soup","category":"LEGUMES","confidence":null},
                {"name":"Salad","category":"VEGETABLES","confidence":null}],
                "estimatedCalories":300,"nutritionSummary":"Lentil soup and salad."}
                """;

        MealAnalysisResponse result = service((system, user, bytes, type) -> lentilsAndSalad, false)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);

        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.NO_ATTENTION);
        assertThat(result.mealNotes()).singleElement().satisfies(note -> {
            assertThat(note.key()).isEqualTo("VEGETABLES_LEGUMES");
            assertThat(note.kind()).isEqualTo("POSITIVE");
        });
    }

    @Test
    void reportOutsideTheEvidenceWindowGivesNoNotes() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("rep-old", LocalDate.parse("2024-06-20"), biomarker("HBA1C", "HIGH", ReferenceSource.REPORT))));

        MealAnalysisResponse result = service((system, user, bytes, type) -> SODA_AND_RICE, false)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);

        assertThat(result.mealNotes()).isEmpty();
        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.NO_ATTENTION);
    }

    @Test
    void userWithoutReportsGetsNoNotes() {
        MealAnalysisResponse result = service((system, user, bytes, type) -> SODA_AND_RICE, false)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);

        assertThat(result.mealNotes()).isEmpty();
        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.NO_ATTENTION);
    }

    @Test
    void reportWithoutFlagsGivesNoNotes() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(report("rep-1",
                LocalDate.parse("2026-06-20"), biomarker("HBA1C", "NORMAL", ReferenceSource.REPORT),
                biomarker("GLUCOSE_FASTING", null, ReferenceSource.REPORT))));

        MealAnalysisResponse result = service((system, user, bytes, type) -> SODA_AND_RICE, false)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);

        assertThat(result.mealNotes()).isEmpty();
        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.NO_ATTENTION);
    }

    @Test
    void mealWithoutTableCategoriesNeedsNoReportRead() {
        MealAnalysisResponse result = service((system, user, bytes, type) -> WATER, false)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);

        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.NO_ATTENTION);
        verifyNoInteractions(reports);
    }

    @Test
    void reportReadFailureKeepsThePaidAnalysisWithUnknownNotes(org.springframework.boot.test.system.CapturedOutput output) {
        when(reports.findByUidOrderByUploadedAtDesc("uid"))
                .thenThrow(new IllegalStateException("SENTINEL report detail"));

        MealAnalysisResponse result = service((system, user, bytes, type) -> SODA_AND_RICE, false)
                .analyze("uid", List.of(IMAGE), "SENTINEL-NAME", null, InsightLanguage.ENGLISH);

        assertThat(result.status()).isEqualTo(MealAnalysisStatus.COMPLETED);
        assertThat(result.riskLevel()).isEqualTo(MealRiskLevel.UNKNOWN);
        assertThat(result.mealNotes()).isEmpty();
        verify(store).save(eq("uid"), any(), argThat(meal -> meal.notesStatus() == MealRecord.NotesStatus.UNAVAILABLE));
        assertThat(output.getOut()).containsPattern(
                "WARN .*Meal notes unavailable mealId=[0-9a-f-]{36}: java.lang.IllegalStateException");
        assertThat(output.getAll()).doesNotContain("SENTINEL", "Soft drink", "HbA1c");
    }

    @Test
    void getReturnsTheStoredNotesWithoutReadingReportsAgain() {
        String path = "users/uid/meal-images/meal/original";
        when(store.find("uid", "meal")).thenReturn(Optional.of(new MealStore.OwnedMeal(storedMeal(List.of(
                new StoredMealNote("FRIED_FAST_FOOD_FATS", "HDL_C", "LOW", "rep-1", LocalDate.parse("2026-05-01"), true),
                new StoredMealNote("RETIRED_KEY", "HBA1C", "HIGH", "rep-1", LocalDate.parse("2026-05-01"), false))),
                path)));
        MealAnalysisService service = service((system, user, bytes, type) -> COMPLETED, false);

        MealAnalysisResponse english = service.get("uid", "meal", InsightLanguage.ENGLISH);
        MealAnalysisResponse arabic = service.get("uid", "meal", InsightLanguage.ARABIC);

        // A key no longer in the table is left out; the standard-range wording follows the stored range source.
        assertThat(english.mealNotes()).singleElement().satisfies(note -> assertThat(note.text()).startsWith(
                "Your report from 2026-05-01 shows HDL cholesterol below the standard reference range. WHO advises"));
        assertThat(arabic.mealNotes()).singleElement().satisfies(note -> assertThat(note.text()).startsWith(
                "يُظهر تقريرك بتاريخ \u20662026-05-01\u2069 أن الكوليسترول HDL أقل من النطاق المرجعي القياسي."));
        assertThat(english.riskLevel()).isEqualTo(MealRiskLevel.ATTENTION);
        verifyNoInteractions(reports);
    }

    @Test
    void analyzersAreInjectedSoTheyCanBeReplaced() {
        MealAiAnalyzer analyzer = mock(MealAiAnalyzer.class);
        when(analyzer.analyze(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(new MealAiResult(MealAiResult.Status.COMPLETED, List.of(new MealAiResult.DetectedFood(
                        "Dates", FoodCategory.DATES, null)), null, "Dates."));
        MealAnalysisService service = new MealAnalysisService(store, analyzer, mock(ReviewedMealAiAnalyzer.class),
                new MealImagePreparer(), new MealAnalysisRateLimiter(1000, 1000, FIXED_CLOCK),
                new MealNotesService(reports, FIXED_CLOCK), false);

        MealAnalysisResponse result = service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);

        assertThat(result.detectedFoods()).singleElement().satisfies(food -> assertThat(food.category()).isEqualTo("DATES"));
    }

    private static MealRecord storedMeal(List<StoredMealNote> notes) {
        Instant created = Instant.parse("2026-11-20T09:00:00Z");
        return new MealRecord("meal", "Lunch", MealAnalysisStatus.COMPLETED,
                List.of(new MealRecord.StoredFood("Fries", FoodCategory.FRIED_FOOD)), 400, "Fries.", notes, "v1",
                MealRecord.NotesStatus.EVALUATED, created, created);
    }

    static MedicalReportDocument report(String id, LocalDate date, BiomarkerDocument... biomarkers) {
        return reportFor("uid", id, date, biomarkers);
    }

    static MedicalReportDocument reportFor(String uid, String id, LocalDate date, BiomarkerDocument... biomarkers) {
        Instant uploaded = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        return new MedicalReportDocument(id, uid, id, "Report", null, List.of(), "COMPLETED", date, uploaded, uploaded,
                null, null, null, null, null, null, null, null, null, List.of(biomarkers), uploaded, uploaded);
    }

    static BiomarkerDocument biomarker(String code, String flag, ReferenceSource source) {
        return new BiomarkerDocument(code, code, null, 7.1, null, "unit", null, null, null, source, null, flag, 1);
    }

    private MealAnalysisService service(VisionProvider vision, boolean review) {
        return service(vision, new MealAnalysisRateLimiter(1000, 1000, FIXED_CLOCK), review);
    }

    private MealAnalysisService service(VisionProvider vision, MealAnalysisRateLimiter limiter, boolean review) {
        MealAiAnalyzer analyzer = new MealAiAnalyzer(vision);
        return new MealAnalysisService(store, analyzer, new ReviewedMealAiAnalyzer(vision, analyzer),
                new MealImagePreparer(), limiter, new MealNotesService(reports, FIXED_CLOCK), review);
    }
}
