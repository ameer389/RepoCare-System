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

    public static String footer(AnswerLanguage language) {
        return choose(language, "_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._",
                "_Informational only, not a diagnosis. Discuss your results with your doctor._");
    }

    public static String mealUnavailable(AnswerLanguage language) {
        return choose(language, "تحليل الوجبات غير متاح في المحادثة حالياً؛ افتح صفحة الوجبات.",
                "Meal analysis isn't available in chat yet; open the Meals page.");
    }

    /** No provider call: an empty source is answered with fixed text only. */
    public String empty(SourceProjection p) {
        AnswerLanguage l = p.language().answerLanguage();
        return p.kind() == SourceProjection.Kind.BAND_READINGS
                ? choose(l, "لا توجد قراءات حديثة صالحة من السوار حتى الآن.", "No recent valid readings from your band yet.")
                : choose(l, "لا توجد لديك تنبيهات صحية نشطة حاليًا.", "You have no active health alerts right now.");
    }

    /** List, then the explanation when present, then the footer. */
    public String answer(SourceProjection p, String explanation) {
        AnswerLanguage l = p.language().answerLanguage();
        var sections = new ArrayList<String>();
        sections.add(p.kind() == SourceProjection.Kind.BAND_READINGS ? readings(p, l) : alerts(p, l));
        if (explanation != null && !explanation.isBlank()) sections.add(explanation.strip());
        sections.add(footer(l));
        return String.join("\n\n", sections);
    }

    String readings(SourceProjection p, AnswerLanguage l) {
        var lines = new ArrayList<String>();
        lines.add(choose(l, "**آخر قراءات السوار**", "**Your latest band readings**"));
        lines.add("");
        Instant now = clock.instant();
        for (var r : p.readings()) lines.add("- " + readingName(r.type(), l) + ": " + isolate(l, value(r)) + " ("
                + relative(r.recordedAt(), now, l) + ")");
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
            case "MEDIUM" -> choose(l, "يحتاج انتباه", "needs attention");
            case "LOW" -> choose(l, "للاطلاع", "for your information");
            default -> null;
        };
    }

    private String alertTitle(SourceProjection.AlertItem a, AnswerLanguage l) {
        String code = a.reasonCode() == null ? "" : a.reasonCode();
        return switch (code) {
            case "ABNORMAL_BIOMARKER" -> choose(l, "تقرير طبي يحتاج انتباه", "Medical report needs attention");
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

    /** Value-free category names a provider may see. */
    public static List<String> readingCategories(SourceProjection p) {
        return p.readings().stream().map(r -> switch (r.type()) {
            case "heartRate" -> "HEART_RATE";
            case "spo2" -> "BLOOD_OXYGEN_SPO2";
            default -> "WRIST_TEMPERATURE";
        }).toList();
    }
}
