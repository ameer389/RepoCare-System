package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.context.MealContext;
import com.repocare.backend.ai.context.MealHistoryContext;
import com.repocare.backend.ai.context.MealNoteContext;
import com.repocare.backend.ai.context.RecentMealReader;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.notes.MealNoteRenderer;
import com.repocare.backend.meal.notes.MealNotesTable;
import com.repocare.backend.meal.notes.StoredMealNote;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deterministic chat answers about the user's analyzed meals ("is my lunch ok for my sugar?", "هل غدائي مناسب
 * للسكر؟"). The answer is built only from the stored meal note keys, rendered with the approved table wording
 * (shared/domain/meal-notes.md), and the user's own meal names and dates. No provider call; no images, food names,
 * nutrition summaries or other AI text; never a judgement that a meal is good or bad for the user.
 */
public final class MealChatAnswers {

    private static final String LRI = "⁦";
    private static final String FSI = "⁨";
    private static final String PDI = "⁩";
    private static final int MAX_NAME_LENGTH = 60;

    // Runs on EmergencySignalDetector.normalize() output (lower case, punctuation removed, Arabic folded).
    private static final Pattern MEAL_EN = Pattern.compile(
            "\\b(?:my|today s|todays|this|last|latest|recent|recorded|logged) (?:meals?|lunch(?:es)?|dinners?"
                    + "|breakfasts?|suppers?)\\b|\\bmeal (?:notes?|analys[ie]s)\\b|\\bwhat i (?:ate|had|eat)\\b");
    private static final Pattern MEAL_AR = Pattern.compile("(?<!\\p{L})[وفبل]?(?:وجبتي|وجباتي|غدايي|غداي|عشايي|عشاي"
            + "|فطوري|سحوري|اكلي|اكلتي|وجبه اليوم|وجبات اليوم|ملاحظات الوجبه|ملاحظات الوجبات)(?!\\p{L})");

    private static final Pattern GLUCOSE = Pattern.compile(
            "\\b(?:sugar|sugars|glucose|diabet\\w*|a1c|hba1c)\\b|سكر|السكري|التراكمي");
    private static final Pattern LIPIDS = Pattern.compile(
            "\\b(?:cholesterol|ldl|hdl|triglycerides?|lipids?|fats?)\\b|كوليسترول|كولسترول|كلسترول|دهون");
    private static final Pattern HEMOGLOBIN = Pattern.compile(
            "\\b(?:hemoglobin|haemoglobin|iron|anemi\\w*|anaemi\\w*)\\b|هيموجلوبين|هيموغلوبين|حديد|فقر الدم|انيميا");

    /** The answer text, the meals it shows (as MEAL_ANALYSIS references) and counts for logging. */
    public record Rendered(String text, List<ContextReferenceDocument> references, int meals, int notes, Topic topic) {
    }

    public enum Topic {
        ALL(Set.of(), "", ""),
        BLOOD_SUGAR(Set.of("HBA1C", "GLUCOSE_FASTING"), " about blood sugar", " عن سكر الدم"),
        LIPIDS(Set.of("LDL_C", "TOTAL_CHOLESTEROL", "TRIGLYCERIDES", "HDL_C"), " about cholesterol and blood fats",
                " عن الكوليسترول ودهون الدم"),
        HEMOGLOBIN(Set.of("HGB"), " about hemoglobin", " عن الهيموغلوبين");

        private final Set<String> codes;
        private final String en;
        private final String ar;

        Topic(Set<String> codes, String en, String ar) {
            this.codes = codes;
            this.en = en;
            this.ar = ar;
        }

        boolean includes(String biomarker) {
            return codes.isEmpty() || codes.contains(biomarker);
        }
    }

    private MealChatAnswers() {
    }

    /** A question about the user's own meals: possessive or dated meal wording in English, MSA or Saudi dialect. */
    public static boolean isMealQuestion(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        String text = EmergencySignalDetector.normalize(question);
        return MEAL_EN.matcher(text).find() || MEAL_AR.matcher(text).find();
    }

    /** One biomarker group named in the question narrows the notes shown; none or several show every note. */
    static Topic topic(String question) {
        String text = EmergencySignalDetector.normalize(question == null ? "" : question);
        boolean sugar = GLUCOSE.matcher(text).find();
        boolean lipids = LIPIDS.matcher(text).find();
        boolean hemoglobin = HEMOGLOBIN.matcher(text).find();
        int named = (sugar ? 1 : 0) + (lipids ? 1 : 0) + (hemoglobin ? 1 : 0);
        if (named != 1) return Topic.ALL;
        return sugar ? Topic.BLOOD_SUGAR : lipids ? Topic.LIPIDS : Topic.HEMOGLOBIN;
    }

    public static Rendered answer(MealHistoryContext history, String question, AnswerLanguage language) {
        boolean arabic = language == AnswerLanguage.AR;
        InsightLanguage noteLanguage = arabic ? InsightLanguage.ARABIC : InsightLanguage.ENGLISH;
        Topic topic = topic(question);
        String about = arabic ? topic.ar : topic.en;
        List<MealContext> meals = history == null ? List.of() : history.meals();
        boolean single = history != null && history.singleMeal();
        String footer = PersonalSourceFormatter.footer(language);
        if (meals.isEmpty()) {
            return new Rendered((arabic
                    ? "لا توجد لديك وجبات محللة خلال آخر " + RecentMealReader.RECENT_DAYS
                            + " أيام. يمكنك تحليل وجبة من صفحة الوجبات."
                    : "You have no analyzed meals from the last " + RecentMealReader.RECENT_DAYS
                            + " days. You can analyze a meal on the Meals page.") + "\n\n" + footer,
                    List.of(), 0, 0, topic);
        }
        List<String> blocks = new ArrayList<>();
        List<ContextReferenceDocument> references = new ArrayList<>();
        int notesShown = 0;
        int withoutNotes = 0;
        for (MealContext meal : meals) {
            List<String> texts = new ArrayList<>();
            for (MealNoteContext note : meal.notes()) {
                if (!topic.includes(note.biomarker())) continue;
                Optional<String> text = MealNoteRenderer.render(new StoredMealNote(note.key(), note.biomarker(),
                                note.flag(), null, note.reportDate(), note.standardRange()), noteLanguage, false)
                        .map(rendered -> rendered.text());
                text.ifPresent(texts::add);
            }
            if (texts.isEmpty()) {
                withoutNotes++;
                continue;
            }
            notesShown += texts.size();
            StringBuilder block = new StringBuilder("• ").append(heading(meal, arabic));
            texts.forEach(text -> block.append("\n  ").append(text));
            blocks.add(block.toString());
            if (meal.mealId() != null) {
                references.add(new ContextReferenceDocument("MEAL_ANALYSIS", meal.mealId(),
                        arabic ? "تحليل الوجبة" : "Meal analysis"));
            }
        }
        StringBuilder answer = new StringBuilder();
        if (blocks.isEmpty()) {
            answer.append(single
                    ? (arabic ? "هذه الوجبة ليس لها ملاحظات مرتبطة بنتائج تقاريرك" + about + "."
                            : "This meal has no notes linked to your report results" + about + ".")
                    : (arabic ? "وجباتك المحللة خلال آخر " + RecentMealReader.RECENT_DAYS + " أيام (" + meals.size()
                                    + ") ليس لها ملاحظات مرتبطة بنتائج تقاريرك" + about + "."
                            : (meals.size() == 1 ? "Your analyzed meal from the last " + RecentMealReader.RECENT_DAYS
                                    + " days has" : "Your " + meals.size() + " analyzed meals from the last "
                                    + RecentMealReader.RECENT_DAYS + " days have")
                                    + " no notes linked to your report results" + about + "."));
            answer.append(arabic
                    ? " تظهر الملاحظات فقط عندما يرتبط طعام في الوجبة بنتيجة خارج النطاق المرجعي في أحدث تقاريرك."
                    : " Notes appear only when a food in a meal relates to a result outside the reference range in"
                            + " your newest reports.");
            answer.append("\n\n").append(footer);
            return new Rendered(answer.toString(), List.of(), meals.size(), 0, topic);
        }
        answer.append(arabic
                ? "لا يحكم RepoCare على مدى ملاءمة الوجبة لك؛ الملاحظات تربط الأطعمة بنتائج تقاريرك فقط. "
                : "RepoCare doesn't judge whether a meal is right for you; the notes only link foods to your report"
                        + " results. ");
        answer.append(single
                ? (arabic ? "ملاحظات هذه الوجبة" + about + ":" : "Notes for this meal" + about + ":")
                : (arabic ? "ملاحظات وجباتك خلال آخر " + RecentMealReader.RECENT_DAYS + " أيام" + about + ":"
                        : "Notes for your meals from the last " + RecentMealReader.RECENT_DAYS + " days" + about + ":"));
        answer.append("\n\n").append(String.join("\n\n", blocks));
        if (withoutNotes > 0) {
            answer.append("\n\n").append(arabic
                    ? "وجباتك الأخرى خلال آخر " + RecentMealReader.RECENT_DAYS + " أيام (" + withoutNotes
                            + ") ليس لها ملاحظات" + about + "."
                    : "Your other " + (withoutNotes == 1 ? "meal" : withoutNotes + " meals") + " from the last "
                            + RecentMealReader.RECENT_DAYS + " days " + (withoutNotes == 1 ? "has" : "have")
                            + " no notes" + about + ".");
        }
        answer.append("\n\n").append(arabic ? MealNotesTable.CLOSING.ar() : MealNotesTable.CLOSING.en());
        answer.append("\n\n").append(footer);
        return new Rendered(answer.toString(), List.copyOf(references), meals.size(), notesShown, topic);
    }

    /** "2026-11-25 – Lunch": the date and the user's own meal name (cleaned, at most 60 characters), or "Meal". */
    private static String heading(MealContext meal, boolean arabic) {
        String date = meal.date() == null ? "" : arabic ? LRI + meal.date() + PDI : meal.date().toString();
        String name = cleanName(meal.mealName());
        if (name.isEmpty()) {
            name = arabic ? "وجبة" : "Meal";
        } else if (arabic) {
            name = FSI + name + PDI;
        }
        return date.isEmpty() ? name : date + " – " + name;
    }

    static String cleanName(String name) {
        if (name == null) return "";
        String text = name.replaceAll("[\\p{Cc}\\p{Cf}]", " ").replaceAll("[*_`#>\\[\\]]", " ")
                .replaceAll("\\s+", " ").strip();
        return text.length() <= MAX_NAME_LENGTH ? text : text.substring(0, MAX_NAME_LENGTH).strip() + "…";
    }
}
