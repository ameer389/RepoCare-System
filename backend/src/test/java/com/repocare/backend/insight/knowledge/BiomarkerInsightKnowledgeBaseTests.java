package com.repocare.backend.insight.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class BiomarkerInsightKnowledgeBaseTests {

    private static final List<String> FORBIDDEN_TERMS = List.of(
            "diagnos", "cure", "dose", "prescri", "تشخيص", "علاج", "جرعة", "وصفة");

    private final BiomarkerInsightKnowledgeBase knowledgeBase = new BiomarkerInsightKnowledgeBase();
    private final Set<String> catalogCodes = new BiomarkerCatalog().all().stream()
            .map(BiomarkerDefinition::code)
            .collect(Collectors.toSet());

    @Test
    void loadsVersionAndSource() {
        assertThat(knowledgeBase.version()).isEqualTo("RC_INSIGHTS_V1");
        assertThat(knowledgeBase.source()).isEqualTo("MedlinePlus, National Library of Medicine");
    }

    @Test
    void everyCatalogCodeHasAnEntryWithAboutInBothLanguages() {
        assertThat(catalogCodes).hasSize(61);
        for (String code : catalogCodes) {
            assertThat(knowledgeBase.find(code)).as(code).isPresent();
            LocalizedText about = knowledgeBase.find(code).orElseThrow().about();
            assertThat(about.en()).as(code + " about.en").isNotBlank();
            assertThat(about.ar()).as(code + " about.ar").isNotBlank();
        }
    }

    @Test
    void noEntryExistsForAnUnknownCode() {
        assertThat(knowledgeBase.entries())
                .extracting(BiomarkerInsightEntry::code)
                .containsExactlyInAnyOrderElementsOf(catalogCodes);
        assertThat(knowledgeBase.find("NOT_A_CODE")).isEmpty();
        assertThat(knowledgeBase.find(null)).isEmpty();
    }

    @Test
    void everyNonNullTextHasNonBlankEnglishAndArabic() {
        allTexts().forEach((name, text) -> {
            assertThat(text.en()).as(name + ".en").isNotBlank();
            assertThat(text.ar()).as(name + ".ar").isNotBlank();
        });
    }

    @Test
    void noTextContainsForbiddenTerms() {
        allTexts().forEach((name, text) -> {
            for (String language : List.of("en", "ar")) {
                String value = (language.equals("en") ? text.en() : text.ar()).toLowerCase(Locale.ROOT);
                for (String term : FORBIDDEN_TERMS) {
                    assertThat(value).as(name + "." + language + " must not contain " + term).doesNotContain(term);
                }
            }
        });
    }

    @Test
    void sharedTextsExistInBothLanguages() {
        SharedInsightTexts shared = knowledgeBase.shared();
        for (LocalizedText text : List.of(shared.normal(), shared.noFlag(), shared.noDirectionText(),
                shared.fallbackNote(), shared.fallbackNormal(), shared.fallbackOutside(), shared.followUp(),
                shared.sourceAttribution())) {
            assertThat(text).isNotNull();
            assertThat(text.en()).isNotBlank();
            assertThat(text.ar()).isNotBlank();
        }
        assertThat(shared.sourceAttribution().en()).isEqualTo("Source: MedlinePlus, National Library of Medicine.");
    }

    @Test
    void everyEntryIsReviewed() {
        assertThat(knowledgeBase.entries())
                .allSatisfy(entry -> assertThat(entry.review()).as(entry.code()).isEqualTo(InsightReviewStatus.REVIEWED));
    }

    // Expected texts are copied word for word from docs/REPORT_INSIGHTS_CONTENT.md. The Docker build cannot read
    // docs/, so the full comparison is backend/tools/report-insights/verify_biomarker_insights.py.
    @Test
    void spotCheckedEntriesMatchTheContentDocumentWordForWord() {
        assertThat(knowledgeBase.find("HGB").orElseThrow().high()).isEqualTo(new LocalizedText(
                "A high hemoglobin can be related to dehydration, smoking, or living at high altitude. It can also be related to some lung, heart, or bone marrow conditions. Your doctor can tell you what it means for you.",
                "ارتفاع الهيموجلوبين قد يرتبط بالجفاف أو التدخين أو العيش في المرتفعات، وقد يرتبط أيضاً ببعض حالات الرئة أو القلب أو نخاع العظم. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة."));
        assertThat(knowledgeBase.find("EGFR").orElseThrow().low()).isEqualTo(new LocalizedText(
                "A low eGFR can mean your kidneys are filtering less than expected. One result does not confirm a kidney problem, because muscle mass, diet, creatine supplements, and some medicines can affect the estimate. Your doctor may repeat the test or order others. Your doctor can tell you what it means for you.",
                "انخفاض eGFR قد يعني أن الكلى تصفّي الدم بأقل من المتوقع. والنتيجة الواحدة لا تؤكد وجود مشكلة في الكلى، لأن الكتلة العضلية والغذاء ومكملات الكرياتين وبعض الأدوية قد تؤثر على التقدير، وقد يعيد طبيبك الفحص أو يطلب فحوصات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة."));
        assertThat(knowledgeBase.find("HBA1C").orElseThrow().high()).isEqualTo(new LocalizedText(
                "A high HbA1c means your average blood sugar has been higher than expected over recent months. It is used to check for prediabetes and diabetes, and doctors usually confirm with another test. Anemia, inherited hemoglobin conditions (such as sickle cell or thalassemia trait), kidney or liver conditions, and pregnancy can affect the result. Your doctor can tell you what it means for you.",
                "ارتفاع HbA1c يعني أن متوسط السكر في الدم كان أعلى من المتوقع خلال الأشهر الماضية. ويُستخدم للكشف عن مرحلة ما قبل السكري والسكري، وعادةً يتأكد الأطباء بفحص آخر. وقد تؤثر على النتيجة الأنيميا، وحالات الهيموجلوبين الوراثية (مثل حمل صفة الخلايا المنجلية أو الثلاسيميا)، وحالات الكلى أو الكبد، والحمل. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة."));
    }

    @Test
    void entriesAreImmutable() {
        List<BiomarkerInsightEntry> entries = knowledgeBase.entries();
        BiomarkerInsightEntry first = entries.get(0);
        assertThatThrownBy(() -> entries.add(first))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> first.sourcePages().add("x"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private Map<String, LocalizedText> allTexts() {
        Map<String, LocalizedText> texts = new LinkedHashMap<>();
        SharedInsightTexts shared = knowledgeBase.shared();
        texts.put("shared.normal", shared.normal());
        texts.put("shared.noFlag", shared.noFlag());
        texts.put("shared.noDirectionText", shared.noDirectionText());
        texts.put("shared.fallbackNote", shared.fallbackNote());
        texts.put("shared.fallbackNormal", shared.fallbackNormal());
        texts.put("shared.fallbackOutside", shared.fallbackOutside());
        texts.put("shared.followUp", shared.followUp());
        texts.put("shared.sourceAttribution", shared.sourceAttribution());
        for (BiomarkerInsightEntry entry : knowledgeBase.entries()) {
            texts.put(entry.code() + ".about", entry.about());
            if (entry.low() != null) {
                texts.put(entry.code() + ".low", entry.low());
            }
            if (entry.high() != null) {
                texts.put(entry.code() + ".high", entry.high());
            }
        }
        assertThat(texts).hasSizeGreaterThan(8 + 61);
        return texts;
    }
}
