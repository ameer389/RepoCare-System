package com.repocare.backend.meal.notes;

import static com.repocare.backend.ai.meal.FoodCategory.BREAD;
import static com.repocare.backend.ai.meal.FoodCategory.DATES;
import static com.repocare.backend.ai.meal.FoodCategory.FAST_FOOD;
import static com.repocare.backend.ai.meal.FoodCategory.FISH_SEAFOOD;
import static com.repocare.backend.ai.meal.FoodCategory.FRIED_FOOD;
import static com.repocare.backend.ai.meal.FoodCategory.LEGUMES;
import static com.repocare.backend.ai.meal.FoodCategory.NUTS_SEEDS;
import static com.repocare.backend.ai.meal.FoodCategory.POULTRY;
import static com.repocare.backend.ai.meal.FoodCategory.PROCESSED_MEAT;
import static com.repocare.backend.ai.meal.FoodCategory.RED_MEAT;
import static com.repocare.backend.ai.meal.FoodCategory.SUGARY_DRINK;
import static com.repocare.backend.ai.meal.FoodCategory.SWEETS_DESSERT;
import static com.repocare.backend.ai.meal.FoodCategory.VEGETABLES;
import static com.repocare.backend.ai.meal.FoodCategory.WHITE_RICE_REFINED_GRAINS;
import static com.repocare.backend.ai.meal.FoodCategory.WHOLE_GRAINS;

import com.repocare.backend.ai.meal.FoodCategory;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The backend copy of the approved meal-notes table, {@code shared/domain/meal-notes.md} (status: pending review).
 * {@code MealNotesTableParityTest} fails when the two differ. Change the shared table first, then this class, and
 * bump {@link #VERSION} when a key's meaning changes.
 */
public final class MealNotesTable {

    public static final String VERSION = "v1";

    public static final String HIGH = "HIGH";
    public static final String LOW = "LOW";

    public enum Source {
        WHO_HEALTHY_DIET("WHO Healthy diet fact sheet", "صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية"),
        MOH_HEALTHY_FOOD_PALM("Saudi Ministry of Health, Healthy Food Palm", "النخلة الغذائية الصحية، وزارة الصحة السعودية");

        private final String en;
        private final String ar;

        Source(String en, String ar) {
            this.en = en;
            this.ar = ar;
        }

        public String en() {
            return en;
        }

        public String ar() {
            return ar;
        }
    }

    public record BiomarkerName(String code, String en, String ar) {
    }

    public record Sentence(String id, String en, String ar) {
    }

    public record Condition(String biomarker, String flag) {
    }

    public record Row(String key, List<FoodCategory> categories, List<Condition> conditions, String en, String ar,
            Source source) {
        public Row {
            categories = List.copyOf(categories);
            conditions = List.copyOf(conditions);
        }
    }

    public static final Map<String, BiomarkerName> BIOMARKERS = biomarkers(
            new BiomarkerName("HBA1C", "HbA1c", "السكر التراكمي (HbA1c)"),
            new BiomarkerName("GLUCOSE_FASTING", "fasting blood glucose", "سكر الدم الصائم"),
            new BiomarkerName("LDL_C", "LDL cholesterol", "الكوليسترول LDL"),
            new BiomarkerName("TOTAL_CHOLESTEROL", "total cholesterol", "الكوليسترول الكلي"),
            new BiomarkerName("TRIGLYCERIDES", "triglycerides", "الدهون الثلاثية"),
            new BiomarkerName("HDL_C", "HDL cholesterol", "الكوليسترول HDL"),
            new BiomarkerName("HGB", "hemoglobin", "الهيموغلوبين"));

    public static final Sentence FINDING_HIGH = new Sentence("FINDING_HIGH",
            "Your report from {date} shows {biomarker} above the reference range.",
            "يُظهر تقريرك بتاريخ {date} أن {biomarker} أعلى من النطاق المرجعي.");
    public static final Sentence FINDING_LOW = new Sentence("FINDING_LOW",
            "Your report from {date} shows {biomarker} below the reference range.",
            "يُظهر تقريرك بتاريخ {date} أن {biomarker} أقل من النطاق المرجعي.");
    public static final Sentence FINDING_HIGH_STANDARD = new Sentence("FINDING_HIGH_STANDARD",
            "Your report from {date} shows {biomarker} above the standard reference range.",
            "يُظهر تقريرك بتاريخ {date} أن {biomarker} أعلى من النطاق المرجعي القياسي.");
    public static final Sentence FINDING_LOW_STANDARD = new Sentence("FINDING_LOW_STANDARD",
            "Your report from {date} shows {biomarker} below the standard reference range.",
            "يُظهر تقريرك بتاريخ {date} أن {biomarker} أقل من النطاق المرجعي القياسي.");
    public static final Sentence CLOSING = new Sentence("CLOSING",
            "You may want to discuss your diet with your doctor.",
            "قد ترغب في مناقشة نظامك الغذائي مع طبيبك.");

    public static final List<Sentence> SENTENCES = List.of(
            FINDING_HIGH, FINDING_LOW, FINDING_HIGH_STANDARD, FINDING_LOW_STANDARD, CLOSING);

    private static final List<Condition> GLUCOSE = List.of(
            new Condition("HBA1C", HIGH), new Condition("GLUCOSE_FASTING", HIGH));

    public static final List<Row> ROWS = List.of(
            new Row("SUGARY_DRINK_SUGARS", List.of(SUGARY_DRINK),
                    List.of(new Condition("HBA1C", HIGH), new Condition("GLUCOSE_FASTING", HIGH),
                            new Condition("TRIGLYCERIDES", HIGH)),
                    "WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source.",
                    "توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والمشروبات المحلّاة من أبرز مصادرها.",
                    Source.WHO_HEALTHY_DIET),
            new Row("SWEETS_SUGARS", List.of(SWEETS_DESSERT),
                    List.of(new Condition("HBA1C", HIGH), new Condition("GLUCOSE_FASTING", HIGH),
                            new Condition("TRIGLYCERIDES", HIGH)),
                    "WHO advises limiting free sugars to less than 10% of daily energy; sweets and desserts are a common source.",
                    "توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والحلويات من مصادرها الشائعة.",
                    Source.WHO_HEALTHY_DIET),
            new Row("DATES_GLUCOSE", List.of(DATES), GLUCOSE,
                    "Dates are naturally rich in sugar, so the number eaten matters. The Healthy Food Palm advises moderate portions and a varied diet.",
                    "التمر غني بالسكر الطبيعي، لذا فإن عدد التمرات المتناولة مهم. وتوصي النخلة الغذائية الصحية بالاعتدال في الكميات وتنويع الطعام.",
                    Source.MOH_HEALTHY_FOOD_PALM),
            new Row("REFINED_GRAINS_GLUCOSE", List.of(WHITE_RICE_REFINED_GRAINS, BREAD), GLUCOSE,
                    "WHO lists whole grains, such as oats, whole wheat and brown rice, as part of a healthy diet; white rice and white bread are refined grains.",
                    "تُدرج منظمة الصحة العالمية الحبوب الكاملة، مثل الشوفان والقمح الكامل والأرز البني، ضمن النظام الغذائي الصحي، أما الأرز الأبيض والخبز الأبيض فهما من الحبوب المكررة.",
                    Source.WHO_HEALTHY_DIET),
            new Row("WHOLE_GRAINS_GLUCOSE", List.of(WHOLE_GRAINS), GLUCOSE,
                    "This meal includes whole grains, which WHO lists as part of a healthy diet.",
                    "تحتوي هذه الوجبة على حبوب كاملة، وتُدرجها منظمة الصحة العالمية ضمن النظام الغذائي الصحي.",
                    Source.WHO_HEALTHY_DIET),
            new Row("VEGETABLES_LEGUMES", List.of(VEGETABLES, LEGUMES),
                    List.of(new Condition("HBA1C", HIGH), new Condition("GLUCOSE_FASTING", HIGH),
                            new Condition("LDL_C", HIGH), new Condition("TOTAL_CHOLESTEROL", HIGH)),
                    "This meal includes vegetables or legumes. WHO advises eating at least 400 g of fruit and vegetables a day and lists legumes, such as lentils and beans, as part of a healthy diet.",
                    "تحتوي هذه الوجبة على خضروات أو بقوليات. توصي منظمة الصحة العالمية بتناول 400 غرام على الأقل من الفواكه والخضروات يوميًا، وتُدرج البقوليات، مثل العدس والفاصوليا، ضمن النظام الغذائي الصحي.",
                    Source.WHO_HEALTHY_DIET),
            new Row("FRIED_FAST_FOOD_FATS", List.of(FRIED_FOOD, FAST_FOOD),
                    List.of(new Condition("LDL_C", HIGH), new Condition("TOTAL_CHOLESTEROL", HIGH),
                            new Condition("TRIGLYCERIDES", HIGH), new Condition("HDL_C", LOW)),
                    "WHO advises keeping saturated fat below 10% and trans fat below 1% of daily energy; fried foods and fast food can contain both.",
                    "توصي منظمة الصحة العالمية بأن تكون الدهون المشبعة أقل من 10% والدهون المتحولة أقل من 1% من الطاقة اليومية، وقد تحتوي الأطعمة المقلية والوجبات السريعة على كليهما.",
                    Source.WHO_HEALTHY_DIET),
            new Row("MEAT_SATURATED_FAT", List.of(RED_MEAT, PROCESSED_MEAT),
                    List.of(new Condition("LDL_C", HIGH), new Condition("TOTAL_CHOLESTEROL", HIGH)),
                    "WHO advises keeping saturated fat below 10% of daily energy; fatty meat and many processed meats are common sources.",
                    "توصي منظمة الصحة العالمية بأن تكون الدهون المشبعة أقل من 10% من الطاقة اليومية، واللحوم الدهنية وكثير من اللحوم المصنّعة من مصادرها الشائعة.",
                    Source.WHO_HEALTHY_DIET),
            new Row("FISH_NUTS_UNSATURATED_FAT", List.of(FISH_SEAFOOD, NUTS_SEEDS),
                    List.of(new Condition("LDL_C", HIGH), new Condition("TOTAL_CHOLESTEROL", HIGH),
                            new Condition("HDL_C", LOW)),
                    "This meal includes fish, nuts or seeds. WHO advises replacing saturated fats with unsaturated fats, such as those found in fish and nuts.",
                    "تحتوي هذه الوجبة على أسماك أو مكسرات أو بذور. توصي منظمة الصحة العالمية باستبدال الدهون المشبعة بالدهون غير المشبعة، مثل الموجودة في الأسماك والمكسرات.",
                    Source.WHO_HEALTHY_DIET),
            new Row("IRON_FOODS_HEMOGLOBIN", List.of(RED_MEAT, POULTRY, FISH_SEAFOOD, LEGUMES),
                    List.of(new Condition("HGB", LOW)),
                    "This meal includes foods that the Healthy Food Palm lists as sources of iron, such as meat, poultry, fish and legumes.",
                    "تحتوي هذه الوجبة على أطعمة تذكرها النخلة الغذائية الصحية مصادرَ للحديد، مثل اللحوم والدواجن والأسماك والبقوليات.",
                    Source.MOH_HEALTHY_FOOD_PALM));

    /** Every biomarker any row needs, in table order. */
    public static final Set<String> BIOMARKER_CODES = codes();

    /** Every category any row uses: a meal with none of them needs no report read. */
    public static final Set<FoodCategory> CATEGORIES = categories();

    private MealNotesTable() {
    }

    public static Optional<Row> row(String key) {
        return ROWS.stream().filter(row -> row.key().equals(key)).findFirst();
    }

    private static Map<String, BiomarkerName> biomarkers(BiomarkerName... names) {
        Map<String, BiomarkerName> map = new LinkedHashMap<>();
        for (BiomarkerName name : names) {
            map.put(name.code(), name);
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    private static Set<String> codes() {
        Set<String> codes = new LinkedHashSet<>();
        ROWS.forEach(row -> row.conditions().forEach(condition -> codes.add(condition.biomarker())));
        return java.util.Collections.unmodifiableSet(codes);
    }

    private static Set<FoodCategory> categories() {
        Set<FoodCategory> categories = new LinkedHashSet<>();
        ROWS.forEach(row -> categories.addAll(row.categories()));
        return java.util.Collections.unmodifiableSet(categories);
    }
}
