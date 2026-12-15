package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.ai.response.SourceProjection;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Backend-authoritative rendering of band readings and health alerts. Every value, time, severity and alert text is
 * rendered here; a generated explanation is only placed between the list and the footer.
 */
public final class PersonalSourceFormatter {
    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    private static final DateTimeFormatter EN_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final Pattern RESULT_COUNT = Pattern.compile("^(\\d{1,3}) results? in this report");
    private final Clock clock;

    public PersonalSourceFormatter() { this(Clock.systemUTC()); }
    public PersonalSourceFormatter(Clock clock) { this.clock = clock; }

    /** The one footer of personal answers and source answers, EN and AR. */
    public static final String FOOTER_EN = "_Informational only, not a diagnosis. Discuss your results with your doctor._";
    public static final String FOOTER_AR = "_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._";

    public static String footer(AnswerLanguage language) {
        return choose(language, FOOTER_AR, FOOTER_EN);
    }

    public static String mealUnavailable(AnswerLanguage language) {
        return choose(language, "تحليل الوجبات غير متاح في المحادثة حاليًا؛ افتح صفحة الوجبات.",
                "Meal analysis isn't available in chat yet; open the Meals page.");
    }

    /** No provider call: an empty source is answered with fixed text only. */
    public String empty(SourceProjection p) {
        AnswerLanguage l = p.language().answerLanguage();
        return switch (p.kind()) {
            case BAND_READINGS -> choose(l, "لا توجد قراءات حديثة صالحة من السوار حتى الآن.", "No recent valid readings from your band yet.");
            case HEALTH_ALERTS -> choose(l, "لا توجد لديك تنبيهات صحية نشطة حاليًا.", "You have no active health alerts right now.");
            case DEVICES -> choose(l, "لا توجد لديك أجهزة متصلة حتى الآن.", "You have no connected devices yet.");
            // A projected summary or profile is never empty; kept for completeness.
            case HEALTH_SUMMARY -> choose(l, "لا يتوفر ملخصك الصحي حاليًا.", "Your health summary is not available right now.");
            case PROFILE_OVERVIEW -> choose(l, "لا يتوفر ملفك الصحي حاليًا.", "Your health profile is not available right now.");
            // The backend text already says what is missing, for which dates.
            case GOOGLE_HEALTH, CGM_GLUCOSE -> p.healthData() == null
                    ? choose(l, "لا تتوفر هذه البيانات حاليًا.", "This data is not available right now.") : p.healthData().text();
        };
    }

    /** Deterministic list, then the explanation when present, then the footer for health data. */
    public String answer(SourceProjection p, String explanation) {
        AnswerLanguage l = p.language().answerLanguage();
        var sections = new ArrayList<String>();
        sections.add(switch (p.kind()) {
            case BAND_READINGS -> readings(p, l);
            case HEALTH_ALERTS -> alerts(p, l);
            case HEALTH_SUMMARY -> summary(p, l);
            case DEVICES -> devices(p, l);
            case PROFILE_OVERVIEW -> profile(p, l);
            case GOOGLE_HEALTH, CGM_GLUCOSE -> p.healthData().text();
        });
        if (explanation != null && !explanation.isBlank()) sections.add(explanation.strip());
        if (p.kind() != SourceProjection.Kind.DEVICES && p.kind() != SourceProjection.Kind.PROFILE_OVERVIEW)
            sections.add(footer(l));
        return String.join("\n\n", sections);
    }

    /** Replaces an explanation whose numbers could not be verified against the supplied values. */
    public static String unverifiedNote(SourceProjection p) {
        AnswerLanguage l = p.language().answerLanguage();
        return switch (p.kind()) {
            case BAND_READINGS -> choose(l, "تعذر التحقق من الشرح. قراءاتك الأخيرة معروضة أعلاه.",
                    "The explanation could not be verified. Your latest readings are shown above.");
            case GOOGLE_HEALTH, CGM_GLUCOSE -> choose(l, "تعذر التحقق من الشرح. أرقامك معروضة أعلاه.",
                    "The explanation could not be verified. Your numbers are shown above.");
            default -> choose(l, "تعذر التحقق من الشرح. ملخصك الصحي معروض أعلاه.",
                    "The explanation could not be verified. Your health summary is shown above.");
        };
    }

    /** Relative time as shown to the user, for the provider's minimized reading list. */
    public String relativeTime(Instant at, AnswerLanguage l) { return relative(at, clock.instant(), l); }

    String readings(SourceProjection p, AnswerLanguage l) {
        var lines = new ArrayList<String>();
        lines.add(choose(l, "**آخر قراءات السوار**", "**Your latest band readings**"));
        lines.add("");
        Instant now = clock.instant();
        for (var r : p.readings()) lines.add("- " + readingName(r.type(), l) + ": " + isolate(l, value(r)) + " ("
                + relative(r.recordedAt(), now, l) + ") — " + rangeText(r, l));
        if (!p.unreliableTypes().isEmpty()) {
            lines.add("");
            for (String type : p.unreliableTypes()) lines.add(unreliable(type, l));
        }
        return String.join("\n", lines);
    }

    String alerts(SourceProjection p, AnswerLanguage l) {
        var lines = new ArrayList<String>();
        lines.add(choose(l, "**تنبيهاتك الصحية النشطة**", "**Your active health alerts**"));
        lines.add("");
        for (var a : p.alerts()) {
            String severity = severity(a.severity(), l);
            String message = alertMessage(a, l);
            var dates = new ArrayList<String>();
            if (a.createdAt() != null) dates.add(date(LocalDate.ofInstant(a.createdAt(), RIYADH), l));
            if (a.reportDate() != null) dates.add(choose(l, "تاريخ التقرير ", "report dated ") + date(a.reportDate(), l));
            lines.add("- **" + alertTitle(a, l) + "**" + (severity == null ? "" : " — " + severity)
                    + (message.isEmpty() ? "" : choose(l, ". ", ". ") + message)
                    + (dates.isEmpty() ? "" : " (" + String.join(choose(l, "، ", "; "), dates) + ")"));
        }
        return String.join("\n", lines);
    }

    /** The backend flag in user words; the bounds are general adult education, never a diagnosis. */
    static String rangeText(SourceProjection.BandReading r, AnswerLanguage l) {
        String hr = isolate(l, "60–100 bpm"), spo2 = isolate(l, "95–100%");
        return switch (r.type() + ":" + r.typicalRange()) {
            case "heartRate:WITHIN" -> choose(l, "ضمن المعدل المعتاد للبالغين أثناء الراحة (" + hr + ")",
                    "within the usual adult resting range (60–100 bpm)");
            case "heartRate:BELOW" -> choose(l, "أقل من المعدل المعتاد للبالغين أثناء الراحة (" + hr + ")",
                    "below the usual adult resting range (60–100 bpm)");
            case "heartRate:ABOVE" -> choose(l, "أعلى من المعدل المعتاد للبالغين أثناء الراحة (" + hr + ")",
                    "above the usual adult resting range (60–100 bpm)");
            case "spo2:WITHIN" -> choose(l, "ضمن المعدل المعتاد (" + spo2 + ")", "within the usual range (95–100%)");
            case "spo2:BELOW" -> choose(l, "أقل من المعدل المعتاد (" + spo2 + ")", "below the usual range (95–100%)");
            default -> choose(l, "غير مصنفة؛ تتأثر حرارة الرسغ بالبيئة المحيطة",
                    "not classified; wrist temperature varies with the environment");
        };
    }

    String summary(SourceProjection p, AnswerLanguage l) {
        var s = p.summary();
        var lines = new ArrayList<String>();
        lines.add(choose(l, "**ملخصك الصحي**", "**Your health summary**"));
        lines.add("");
        lines.add(s.healthScore() != null
                ? choose(l, "- درجة صحة القلب: " + isolate(l, s.healthScore() + " من 100"),
                        "- Heart Health Score: " + s.healthScore() + " out of 100")
                : choose(l, "- درجة صحة القلب: لم تُحسب بعد (السبب أدناه)", "- Heart Health Score: not calculated yet (see why below)"));
        String status = overallStatus(s.overallStatus(), l);
        if (status != null) lines.add(choose(l, "- الحالة العامة: ", "- Overall status: ") + status);
        if (s.lastUpdated() != null) lines.add(choose(l, "- آخر تحديث: ", "- Last updated: ") + relative(s.lastUpdated(), clock.instant(), l));
        if (!s.scoreBasis().isEmpty()) {
            lines.add("");
            lines.add(choose(l, "**أساس درجة صحة القلب**", "**Heart Health Score basis**"));
            lines.add("");
            boolean allMissingProfile = s.scoreBasis().stream().allMatch(b -> "MISSING_PROFILE_DATA".equals(b.reason()));
            for (var b : s.scoreBasis()) {
                String name = component(b.component(), l);
                if ("USED".equals(b.status())) {
                    lines.add("- " + name + ": " + (b.points() == null ? choose(l, "مستخدم", "used")
                            : choose(l, "مستخدم (" + isolate(l, b.points() + "") + " نقطة)", "used (" + b.points() + " points)")));
                } else {
                    lines.add("- " + name + ": " + choose(l, "غير مستخدم. ", "not used. ")
                            + scoreReason(b, allMissingProfile, l));
                }
            }
        }
        if (!s.attentionItems().isEmpty()) {
            lines.add("");
            lines.add(choose(l, "**قد يحتاج انتباهًا**", "**May need attention**"));
            lines.add("");
            for (var a : s.attentionItems()) lines.add("- " + attention(a, l));
        }
        return String.join("\n", lines);
    }

    private static String overallStatus(String status, AnswerLanguage l) {
        if (status == null) return null;
        return switch (status) {
            case "GOOD" -> choose(l, "جيدة", "Good");
            case "ATTENTION" -> choose(l, "تحتاج إلى انتباه", "Needs attention");
            case "INCOMPLETE" -> choose(l, "غير مكتملة — لا تتوفر بيانات حديثة كافية", "Incomplete — not enough recent data");
            default -> null;
        };
    }

    private static String component(String component, AnswerLanguage l) {
        return switch (component == null ? "" : component) {
            case "BMI" -> choose(l, "مؤشر كتلة الجسم", "BMI");
            case "LIPIDS" -> choose(l, "دهون الدم", "Blood lipids");
            case "GLUCOSE" -> choose(l, "سكر الدم", "Blood glucose");
            default -> choose(l, "مكوّن آخر", "Other component");
        };
    }

    /** Localized reason a component is not used; never just "unavailable". */
    static String scoreReason(SourceProjection.ScoreBasisRow b, boolean allMissingProfile, AnswerLanguage l) {
        String component = b.component() == null ? "" : b.component();
        return switch (b.reason() == null ? "" : b.reason()) {
            case "MISSING_PROFILE_DATA" -> allMissingProfile
                    ? choose(l, "أضف عمرك وطولك ووزنك إلى ملفك الصحي لحساب درجة صحة القلب.",
                        "Add your age, height and weight to your profile to calculate your Heart Health Score.")
                    : component.equals("BMI") ? choose(l, "أضف طولك ووزنك إلى ملفك الصحي.", "Add your height and weight to your profile.")
                    : choose(l, "أضف عمرك إلى ملفك الصحي.", "Add your age to your profile.");
            case "AGE_NOT_ELIGIBLE" -> choose(l, "تتوفر درجة صحة القلب للبالغين من عمر 20 عامًا فأكثر.",
                    "The Heart Health Score is available for adults aged 20 and over.");
            case "BMI_NOT_SCORED" -> choose(l, "لا تستخدم درجة صحة القلب نطاق مؤشر كتلة الجسم الحالي لديك.",
                    "The Heart Health Score does not use your current BMI range.");
            case "NO_RECENT_RESULT" -> component.equals("LIPIDS")
                    ? choose(l, "لا تتوفر نتيجة حديثة لتحليل الدهون.", "No recent lipid profile result is available.")
                    : choose(l, "لا تتوفر نتيجة حديثة لتحليل HbA1c أو سكر الصائم.", "No recent HbA1c or fasting glucose result is available.");
            case "RESULT_NOT_SCORABLE" -> component.equals("LIPIDS")
                    ? choose(l, "لا يمكن استخدام أحدث نتيجة للدهون في درجة صحة القلب لأنها لا تحتوي على قيم دقيقة.",
                        "Your latest lipid result can't be used for the Heart Health Score because it doesn't have exact values.")
                    : choose(l, "لا يمكن استخدام أحدث نتيجة للسكر في درجة صحة القلب.",
                        "Your latest glucose result can't be used for the Heart Health Score.");
            default -> choose(l, "لا يمكن حساب هذا الجزء من الدرجة بعد.", "This part of the score can't be calculated yet.");
        };
    }

    private String attention(SourceProjection.AttentionRow a, AnswerLanguage l) {
        if ("PROFILE_BMI".equals(a.type())) return choose(l, "مؤشر كتلة الجسم لديك قد يحتاج انتباهًا.", "Your BMI may need attention.");
        int n = a.count() == null || a.count() < 1 ? 1 : a.count();
        String panel = switch (a.panel() == null ? "" : a.panel()) {
            case "CBC" -> choose(l, "تعداد الدم الكامل (CBC)", "your blood count (CBC)");
            case "LFT" -> choose(l, "وظائف الكبد (LFT)", "your liver function tests (LFT)");
            case "KFT" -> choose(l, "وظائف الكلى (KFT)", "your kidney function tests (KFT)");
            case "LIPID_PROFILE" -> choose(l, "تحليل الدهون", "your lipid profile");
            case "BLOOD_GLUCOSE" -> choose(l, "تحاليل سكر الدم", "your blood glucose tests");
            default -> choose(l, "تقرير حديث", "a recent report");
        };
        String date = a.reportDate() == null ? "" : choose(l, " (تاريخ التقرير " + date(a.reportDate(), l) + ")",
                " (report dated " + date(a.reportDate(), l) + ")");
        return choose(l,
                (n == 1 ? "نتيجة واحدة" : n == 2 ? "نتيجتان" : isolate(l, "" + n) + " نتائج") + " في " + panel + " قد تحتاج انتباهًا" + date + ".",
                n + (n == 1 ? " result" : " results") + " in " + panel + " may need attention" + date + ".");
    }

    String devices(SourceProjection p, AnswerLanguage l) {
        var lines = new ArrayList<String>();
        lines.add(choose(l, "**أجهزتك المتصلة**", "**Your connected devices**"));
        lines.add("");
        Instant now = clock.instant();
        for (var d : p.devices()) lines.add("- " + deviceName(d.deviceType(), l) + " — " + deviceStatus(d.status(), l) + choose(l, "؛ ", "; ")
                + (d.lastSyncAt() == null ? choose(l, "لم تتم المزامنة بعد", "not synced yet")
                    : choose(l, "آخر مزامنة ", "last synced ") + relative(d.lastSyncAt(), now, l)));
        return String.join("\n", lines);
    }

    /** Fixed names in user words by type; never the stored device name. */
    static String deviceName(String type, AnswerLanguage l) {
        return switch (type == null ? "" : type) {
            case "REPOCARE_BAND" -> choose(l, "سوار RepoCare", "RepoCare Band");
            case "HEART_RATE_SENSOR" -> choose(l, "حساس النبض", "Heart-rate sensor");
            case "OXIMETER" -> choose(l, "مقياس الأكسجين", "Pulse oximeter");
            case "GSR_STRESS_SENSOR" -> choose(l, "حساس التوتر", "Stress sensor");
            case "GLUCOSE_API_SOURCE" -> choose(l, "مصدر بيانات السكر", "Glucose data source");
            case "GOOGLE_HEALTH" -> "Google Health";
            default -> choose(l, "جهاز", "Device");
        };
    }

    private static String deviceStatus(String status, AnswerLanguage l) {
        return switch (status == null ? "" : status) {
            case "CONNECTED" -> choose(l, "متصل", "connected");
            case "SYNCED" -> choose(l, "تمت مزامنته مؤخرًا", "synced recently");
            case "DISCONNECTED" -> choose(l, "غير متصل", "not connected");
            case "LOW_BATTERY" -> choose(l, "البطارية منخفضة", "low battery");
            case "NEEDS_REAUTH" -> choose(l, "يحتاج إعادة ربط", "needs reconnecting");
            default -> choose(l, "الحالة غير معروفة", "status unknown");
        };
    }

    String profile(SourceProjection p, AnswerLanguage l) {
        var o = p.profile();
        String yes = choose(l, "مسجل", "recorded"), no = choose(l, "غير مسجل", "not recorded");
        return String.join("\n", List.of(
                choose(l, "**ملفك الصحي**", "**Your health profile**"), "",
                choose(l, "- العمر: ", "- Age: ") + (o.age() ? yes : no),
                choose(l, "- الطول: ", "- Height: ") + (o.height() ? yes : no),
                choose(l, "- الوزن: ", "- Weight: ") + (o.weight() ? yes : no),
                choose(l, "- الأهداف الصحية: ", "- Health goals: ") + (o.healthGoals() == 0
                        ? choose(l, "لا توجد أهداف مسجلة", "none recorded")
                        : choose(l, isolate(l, "" + o.healthGoals()) + " مسجلة", o.healthGoals() + " recorded"))));
    }

    static String readingName(String type, AnswerLanguage l) {
        return switch (type) {
            case "heartRate" -> choose(l, "معدل النبض", "Heart rate");
            case "spo2" -> choose(l, "نسبة الأكسجين في الدم", "Blood oxygen (SpO2)");
            // Measured at the wrist by the band: never body or core temperature.
            case "bodyTemperature" -> choose(l, "حرارة الرسغ", "Wrist temperature");
            default -> throw new IllegalArgumentException("Unsupported band reading type.");
        };
    }

    private String unreliable(String type, AnswerLanguage l) {
        return switch (type) {
            case "heartRate" -> choose(l, "بدت أحدث قراءة لمعدل النبض غير موثوقة ولم تُستخدم.",
                    "Your newest heart-rate reading looked unreliable and was not used.");
            case "spo2" -> choose(l, "بدت أحدث قراءة لنسبة الأكسجين في الدم غير موثوقة ولم تُستخدم.",
                    "Your newest blood-oxygen reading looked unreliable and was not used.");
            case "bodyTemperature" -> choose(l, "بدت أحدث قراءة لحرارة الرسغ غير موثوقة ولم تُستخدم.",
                    "Your newest wrist-temperature reading looked unreliable and was not used.");
            default -> throw new IllegalArgumentException("Unsupported band reading type.");
        };
    }

    private String value(SourceProjection.BandReading r) {
        String number = BigDecimal.valueOf(r.value()).stripTrailingZeros().toPlainString();
        return switch (r.type()) {
            case "heartRate" -> number + " bpm";
            case "spo2" -> number + "%";
            case "bodyTemperature" -> number + " °C";
            default -> throw new IllegalArgumentException("Unsupported band reading type.");
        };
    }

    /** Relative time up to a day; older readings show their Asia/Riyadh date. */
    String relative(Instant recordedAt, Instant now, AnswerLanguage l) {
        Duration elapsed = Duration.between(recordedAt, now);
        if (elapsed.isNegative() || elapsed.toMinutes() < 1) return choose(l, "الآن", "just now");
        long minutes = elapsed.toMinutes();
        if (minutes < 60) return choose(l, "قبل " + arabicCount(minutes, "دقيقة", "دقيقتين", "دقائق"),
                minutes + (minutes == 1 ? " minute ago" : " minutes ago"));
        long hours = elapsed.toHours();
        if (hours < 24) return choose(l, "قبل " + arabicCount(hours, "ساعة", "ساعتين", "ساعات"),
                hours + (hours == 1 ? " hour ago" : " hours ago"));
        return choose(l, "بتاريخ ", "on ") + date(LocalDate.ofInstant(recordedAt, RIYADH), l);
    }

    private static String arabicCount(long n, String one, String two, String few) {
        if (n == 1) return one;
        if (n == 2) return two;
        return n + " " + (n <= 10 ? few : one);
    }

    private String date(LocalDate date, AnswerLanguage l) {
        return l == AnswerLanguage.AR ? isolate(l, date.toString()) : date.format(EN_DATE);
    }

    static String severity(String severity, AnswerLanguage l) {
        if (severity == null) return null;
        return switch (severity) {
            case "HIGH" -> choose(l, "مهم", "important");
            case "MEDIUM" -> choose(l, "يحتاج انتباهًا", "needs attention");
            case "LOW" -> choose(l, "للاطلاع", "for your information");
            default -> null;
        };
    }

    private String alertTitle(SourceProjection.AlertItem a, AnswerLanguage l) {
        String code = a.reasonCode() == null ? "" : a.reasonCode();
        return switch (code) {
            case "ABNORMAL_BIOMARKER" -> choose(l, "تقرير طبي يحتاج انتباهًا", "Medical report needs attention");
            case "REPORT_PROCESSING_FAILED" -> choose(l, "تعذرت معالجة التقرير", "Report processing failed");
            case "REPORT_UNSUPPORTED" -> choose(l, "نوع التقرير غير مدعوم", "Report type not supported");
            default -> l == AnswerLanguage.AR || plain(a.title()).isEmpty() ? choose(l, "تنبيه صحي", "Health alert")
                    : plain(a.title());
        };
    }

    private String alertMessage(SourceProjection.AlertItem a, AnswerLanguage l) {
        String code = a.reasonCode() == null ? "" : a.reasonCode();
        String stored = plain(a.message());
        return switch (code) {
            case "ABNORMAL_BIOMARKER" -> {
                var count = RESULT_COUNT.matcher(stored);
                long n = count.find() ? Long.parseLong(count.group(1)) : -1;
                yield n < 1 ? choose(l, "بعض النتائج في هذا التقرير خارج المرجع.", "Some results in this report are outside their reference ranges.")
                        : n == 1 ? choose(l, "نتيجة واحدة في هذا التقرير خارج المرجع.", "1 result in this report is outside its reference range.")
                        : n == 2 ? choose(l, "نتيجتان في هذا التقرير خارج المرجع.", "2 results in this report are outside their reference ranges.")
                        : choose(l, isolate(l, "" + n) + " نتائج في هذا التقرير خارج المرجع.",
                            n + " results in this report are outside their reference ranges.");
            }
            case "REPORT_PROCESSING_FAILED" -> choose(l, "تعذرت معالجة هذا التقرير الطبي. يمكنك المحاولة مرة أخرى.",
                    "We couldn't process this medical report. You can try again.");
            case "REPORT_UNSUPPORTED" -> choose(l, "لا يحتوي هذا التقرير الطبي على نوع تقرير مدعوم.",
                    "This medical report does not contain a supported report type.");
            // Unknown future alert texts are stored in English only; Arabic answers omit them.
            default -> l == AnswerLanguage.AR ? "" : stored;
        };
    }

    /** One line of plain text: no Markdown control characters, bounded length. */
    private static String plain(String text) {
        if (text == null) return "";
        String flat = text.replaceAll("[*_`#\\[\\]<>|]", "").replaceAll("\\s+", " ").strip();
        return flat.length() <= 200 ? flat : flat.substring(0, 200).strip() + "…";
    }

    private static String isolate(AnswerLanguage l, String text) {
        return l == AnswerLanguage.AR ? "⁦" + text + "⁩" : text;
    }

    private static String choose(AnswerLanguage l, String ar, String en) { return l == AnswerLanguage.AR ? ar : en; }

    /** Provider-facing reading category; wrist temperature is never called body temperature. */
    public static String category(String type) {
        return switch (type) {
            case "heartRate" -> "HEART_RATE";
            case "spo2" -> "BLOOD_OXYGEN_SPO2";
            case "bodyTemperature" -> "WRIST_TEMPERATURE";
            default -> throw new IllegalArgumentException("Unsupported band reading type.");
        };
    }

    public static String unit(String type) {
        return switch (type) {
            case "heartRate" -> "bpm";
            case "spo2" -> "%";
            case "bodyTemperature" -> "°C";
            default -> throw new IllegalArgumentException("Unsupported band reading type.");
        };
    }
}
