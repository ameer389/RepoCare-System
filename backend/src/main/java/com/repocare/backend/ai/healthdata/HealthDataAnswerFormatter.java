package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.ActivitySummary;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.DailySeries;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.DayValue;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.HeartRateSummary;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.SleepNight;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.SleepPhase;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.SleepSession;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.SleepSummary;
import com.repocare.backend.ai.healthdata.HealthChatPeriod.Range;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Clarification;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Metric;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.PeriodKind;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.SleepStage;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Metrics;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.PatternFinding;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Patterns;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Sufficiency;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.SourceMode;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodComparisonResponse;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Renders health-data answers in Java: the source, the requested period with its exact dates, the data that exists,
 * the numbers with units and what is missing. Every number comes from the retrievers; nothing is generated. Rounding
 * is half-up at display time only. Western digits, Arabic or English wording.
 */
public final class HealthDataAnswerFormatter {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_LISTED_DATES = 7;

    private final ZoneId zone;
    private final LocalDate today;
    private final AnswerLanguage l;

    public HealthDataAnswerFormatter(ZoneId zone, LocalDate today, AnswerLanguage language) {
        this.zone = zone;
        this.today = today;
        this.l = language == null ? AnswerLanguage.EN : language;
    }

    // ---- clarifications and fixed messages -------------------------------------------------------------------------

    String assessmentLimit() {
        return t("هذه الأرقام تصف القراءات المتاحة في الفترة. لا تكفي وحدها لتحديد ما هو طبيعي بالنسبة لك.",
                "These numbers describe the available readings for the period. They cannot determine what is normal for you on their own.");
    }

    public String clarification(Clarification reason) {
        return switch (reason) {
            case BAND_OR_GOOGLE_HEALTH -> t("سؤالك يذكر سوار RepoCare و Google Health معًا. من أي مصدر تريد الإجابة؟ "
                            + "مثال: «متوسط نبضي هذا الأسبوع من Google Health» أو «آخر قراءات سواري».",
                    "Your question mentions both RepoCare Band and Google Health. Which source do you mean? For example: "
                            + "\"my average heart rate this week from Google Health\" or \"my latest band readings\".");
            case LAB_OR_CGM -> t("هل تقصد قراءات حساس السكر المستمر (CGM) من Nightscout أو CareLink، أم نتيجة تحليل "
                            + "سكر مخبري من تقاريرك؟ مثال: «متوسط السكر من الحساس آخر 7 أيام» أو «السكر في آخر تحليل».",
                    "Do you mean continuous glucose monitor (CGM) readings from Nightscout or CareLink, or a laboratory "
                            + "glucose result from your reports? For example: \"my average CGM glucose over the last 7 "
                            + "days\" or \"my glucose in my latest lab report\".");
            case UNSUPPORTED_PERIOD -> t("أستطيع الإجابة عن هذه الفترات فقط: اليوم، أمس، البارحة (للنوم)، هذا الأسبوع "
                            + "(من الأحد)، الأسبوع الماضي، آخر 7 أو 14 أو 30 يومًا، والمقارنة بالفترة السابقة لها.",
                    "I can answer for these periods only: today, yesterday, last night (sleep), this week (from Sunday), "
                            + "last week, the last 7, 14 or 30 days, and a comparison with the period before.");
            case MULTIPLE_METRICS -> t("اسأل عن مقياس واحد في كل سؤال، مثل النوم أو الخطوات أو النبض أو السكر، "
                            + "حتى تكون الأرقام والفترة واضحة.",
                    "Please ask about one measurement at a time, such as sleep, steps, heart rate or glucose, so the "
                            + "numbers and period stay clear.");
            case GOOGLE_HEALTH_GLUCOSE -> t("إجابات السكر هنا تستخدم قراءات الحساس المستمر (CGM) من Nightscout أو "
                            + "CareLink فقط، ولا تستخدم بيانات السكر في Google Health. مثال: «متوسط السكر من الحساس آخر 7 أيام».",
                    "Glucose answers here use continuous glucose monitor (CGM) readings from Nightscout or CareLink only, "
                            + "not Google Health glucose. For example: \"my average CGM glucose over the last 7 days\".");
            case NIGHTSCOUT_OR_CARELINK -> t("أي مصدر تريد لقراءات الحساس، Nightscout أم CareLink؟",
                    "Which CGM source do you want to use, Nightscout or CareLink?");
            case NONE -> throw new IllegalArgumentException("No clarification.");
        };
    }

    public String unavailable(HealthChatQuestion.Domain domain) {
        return domain == HealthChatQuestion.Domain.GLUCOSE
                ? t("تعذّرت قراءة بيانات السكر المحفوظة الآن. حاول مرة أخرى لاحقًا.",
                        "I couldn't read your stored glucose data right now. Please try again later.")
                : t("تعذّرت قراءة بيانات Google Health المحفوظة الآن. حاول مرة أخرى لاحقًا.",
                        "I couldn't read your stored Google Health data right now. Please try again later.");
    }

    public String glucoseComparisonUnsupported(Range a) {
        return t("مقارنة السكر تحتاج فترتين مكتملتين بنفس الطول (7 أو 14 أو 30 يومًا)، ولا يمكن مقارنة "
                        + period(a, false) + " بهذه الطريقة. مثال: «قارن السكر آخر 7 أيام بالأسبوع السابق».",
                "Glucose comparisons need two complete periods of the same length (7, 14 or 30 days), so "
                        + period(a, false) + " can't be compared this way. For example: \"compare my glucose over the "
                        + "last 7 days with the previous week\".");
    }

    // ---- Google Health ----------------------------------------------------------------------------------------------

    public String sleep(SleepSummary a, SleepSummary b, SleepStage focus, boolean defaulted) {
        List<String> lines = new ArrayList<>();
        lines.add(title(t("النوم", "Sleep")));
        lines.add(periodLine(a.range(), true, defaulted));
        lines.addAll(sleepBlock(a, focus));
        if (b != null) {
            lines.add("");
            lines.add(t("**للمقارنة:** ", "**Compared with:** ") + period(b.range(), true));
            lines.addAll(sleepBlock(b, focus));
            Double avgA = averageAsleep(a);
            Double avgB = averageAsleep(b);
            if (avgA != null && avgB != null)
                lines.add(t("• الفرق في متوسط وقت النوم الفعلي: ", "• Difference in average time asleep: ")
                        + signedDuration(avgA - avgB) + t(" لكل ليلة", " per night"));
            else lines.add(t("• لا يمكن حساب الفرق لعدم توفر بيانات نوم في إحدى الفترتين.",
                    "• The difference can't be calculated: one of the periods has no sleep data."));
        }
        if (a.range().kind() == PeriodKind.YESTERDAY && b == null)
            lines.add(t("ملاحظة: «أمس» هنا هو النوم الذي انتهى يوم أمس. لنوم الليلة الماضية الذي انتهى صباح اليوم اسأل "
                    + "عن «البارحة».", "Note: \"yesterday\" here is the sleep that ended yesterday. For the sleep that "
                    + "ended this morning, ask about \"last night\"."));
        lines.add(googleHealthFooter(false, false));
        return String.join("\n", lines);
    }

    private List<String> sleepBlock(SleepSummary summary, SleepStage focus) {
        List<String> lines = new ArrayList<>();
        var nights = summary.mainNights();
        int requested = summary.range().days();
        int napCount = summary.nights().stream().mapToInt(n -> n.naps().size()).sum();
        int napMinutes = summary.nights().stream().mapToInt(SleepNight::napMinutes).sum();
        if (nights.isEmpty() && napCount == 0) {
            lines.add(t("• لا توجد جلسات نوم محفوظة من Google Health لهذه الفترة.",
                    "• No Google Health sleep sessions are stored for this period."));
            return lines;
        }
        if (requested == 1) {
            if (nights.isEmpty()) {
                lines.add(t("• لا يوجد نوم رئيسي محفوظ لهذه الليلة.", "• No main sleep is stored for this night."));
            } else {
                SleepNight night = nights.get(0);
                for (SleepSession s : night.main())
                    lines.add(t("• النوم الرئيسي: ", "• Main sleep: ") + iso(clock(s.start()) + " → " + clock(s.end())));
                if (focus != null) lines.add(focusLine(focus, night.phase(phase(focus)), null));
                Integer asleep = night.asleep();
                lines.add(t("• وقت النوم الفعلي: ", "• Time asleep: ")
                        + (asleep == null ? t("غير محفوظ", "not stored") : duration(asleep))
                        + t(" (المدة في السرير: ", " (time in bed: ") + duration(night.inBed()) + ")");
                lines.add(stagesLine(night::phase, null));
            }
        } else {
            List<Integer> asleep = nights.stream().map(SleepNight::asleep).filter(v -> v != null).toList();
            lines.add(t("• ليالٍ فيها نوم رئيسي محفوظ: ", "• Nights with main sleep stored: ")
                    + nights.size() + t(" من ", " of ") + requested);
            if (focus != null) {
                var values = nights.stream().map(n -> n.phase(phase(focus))).filter(v -> v != null).toList();
                lines.add(focusLine(focus, values.isEmpty() ? null : average(values), values.size()));
            }
            lines.add(t("• متوسط وقت النوم الفعلي: ", "• Average time asleep: ")
                    + (asleep.isEmpty() ? t("غير محفوظ", "not stored")
                    : duration(average(asleep)) + t(" لكل ليلة (", " per night (") + asleep.size()
                    + t(" ليالٍ)", asleep.size() == 1 ? " night)" : " nights)")));
            List<Integer> inBed = nights.stream().map(SleepNight::inBed).toList();
            lines.add(t("• متوسط المدة في السرير: ", "• Average time in bed: ") + duration(average(inBed)));
            lines.add(stagesLine(phase -> {
                var values = nights.stream().map(n -> n.phase(phase)).filter(v -> v != null).toList();
                return values.isEmpty() ? null : (int) Math.round(average(values));
            }, nights));
            Set<LocalDate> missing = new TreeSet<>();
            for (LocalDate d = summary.range().start(); !d.isAfter(summary.range().end()); d = d.plusDays(1)) missing.add(d);
            nights.forEach(n -> missing.remove(n.wakeDate()));
            if (!missing.isEmpty()) lines.add(missingLine(missing, true));
        }
        if (napCount > 0)
            lines.add(t("• قيلولات: ", "• Naps: ") + napCount + t(" (المجموع ", " (total ") + duration(napMinutes)
                    + t("، غير محسوبة في النوم الرئيسي)", ", not included in main sleep)"));
        if (summary.duplicatesRemoved() > 0)
            lines.add(t("• تم احتساب الجلسات المتداخلة المكررة مرة واحدة (", "• Overlapping duplicate sessions were "
                    + "counted once (") + summary.duplicatesRemoved() + t(")", ")"));
        return lines;
    }

    private String focusLine(SleepStage focus, Number minutes, Integer nights) {
        String name = switch (focus) {
            case DEEP -> t("النوم العميق", "Deep sleep");
            case LIGHT -> t("النوم الخفيف", "Light sleep");
            case REM -> t("نوم حركة العين السريعة (REM)", "REM sleep");
        };
        String value = minutes == null ? t("غير محفوظ", "not stored") : duration(minutes.doubleValue());
        if (nights == null) return "• " + name + ": " + value;
        return t("• متوسط ", "• Average ") + (l == AnswerLanguage.EN ? name.toLowerCase(Locale.ROOT) : name) + ": "
                + value + (minutes == null ? "" : t(" لكل ليلة (" + nights + " ليالٍ)", " per night (" + nights
                + (nights == 1 ? " night)" : " nights)")));
    }

    private String stagesLine(Function<SleepPhase, Integer> phase, List<SleepNight> nights) {
        List<String> parts = new ArrayList<>();
        boolean any = false;
        for (SleepPhase p : SleepPhase.values()) {
            Integer minutes = phase.apply(p);
            any |= minutes != null;
            parts.add(phaseName(p) + " " + (minutes == null ? t("غير محفوظ", "not stored") : duration(minutes)));
        }
        if (!any) return t("• مراحل النوم: غير محفوظة", "• Sleep stages: not stored");
        return (nights == null ? t("• المراحل: ", "• Stages: ") : t("• متوسط المراحل: ", "• Average stages: "))
                + String.join(" · ", parts);
    }

    private String phaseName(SleepPhase p) {
        return switch (p) {
            case DEEP -> t("عميق", "deep");
            case LIGHT -> t("خفيف", "light");
            case REM -> "REM";
            case AWAKE -> t("استيقاظ", "awake");
        };
    }

    private static SleepPhase phase(SleepStage stage) {
        return switch (stage) {
            case DEEP -> SleepPhase.DEEP;
            case LIGHT -> SleepPhase.LIGHT;
            case REM -> SleepPhase.REM;
        };
    }

    static Double averageAsleep(SleepSummary summary) {
        List<Integer> values = summary.mainNights().stream().map(SleepNight::asleep).filter(v -> v != null).toList();
        return values.isEmpty() ? null : average(values);
    }

    public String heartRate(HeartRateSummary a, HeartRateSummary b, boolean defaulted) {
        List<String> lines = new ArrayList<>();
        lines.add(title(t("النبض", "Heart rate")));
        lines.add(periodLine(a.range(), false, defaulted));
        lines.addAll(heartRateBlock(a));
        if (b != null) {
            lines.add("");
            lines.add(t("**للمقارنة:** ", "**Compared with:** ") + period(b.range(), false));
            lines.addAll(heartRateBlock(b));
            lines.add(a.average() != null && b.average() != null
                    ? t("• الفرق في المتوسط: ", "• Difference in average: ") + signed(a.average() - b.average(), 0)
                            + " " + t("نبضة/دقيقة", "bpm")
                    : t("• لا يمكن حساب الفرق لعدم توفر قراءات في إحدى الفترتين.",
                            "• The difference can't be calculated: one of the periods has no readings."));
        }
        lines.add(googleHealthFooter(true, false));
        return String.join("\n", lines);
    }

    private List<String> heartRateBlock(HeartRateSummary s) {
        List<String> lines = new ArrayList<>();
        if (s.readings() == 0) {
            lines.add(t("• لا توجد قراءات نبض محفوظة من Google Health لهذه الفترة.",
                    "• No Google Health heart-rate readings are stored for this period."));
            return lines;
        }
        String bpm = " " + t("نبضة/دقيقة", "bpm");
        lines.add(t("• متوسط النبض: ", "• Average heart rate: ") + number(s.average(), 0) + bpm
                + t(" (متوسط موزون على ", " (weighted over ") + number(s.readings(), 0) + t(" قراءة)", " readings)"));
        lines.add(t("• الأدنى: ", "• Lowest: ") + (s.min() == null ? t("غير محفوظ", "not stored") : number(s.min(), 0) + bpm)
                + " · " + t("الأعلى: ", "Highest: ") + (s.max() == null ? t("غير محفوظ", "not stored") : number(s.max(), 0) + bpm));
        lines.add(t("• أيام فيها قراءات: ", "• Days with readings: ") + s.daysWithData() + t(" من ", " of ")
                + s.range().days());
        if (s.unusableBuckets() > 0)
            lines.add(t("• بعض فترات القراءات المحفوظة غير مكتملة ولم تُحتسب (", "• Some stored reading intervals were "
                    + "incomplete and were left out (") + s.unusableBuckets() + ")");
        return lines;
    }

    /** Resting heart rate, HRV, SpO2, steps, distance and calories: one stored value per day. */
    public String daily(Metric metric, DailySeries a, DailySeries b, boolean defaulted) {
        List<String> lines = new ArrayList<>();
        lines.add(title(dailyName(metric)));
        lines.add(periodLine(a.range(), false, defaulted));
        lines.addAll(dailyBlock(metric, a));
        if (b != null) {
            lines.add("");
            lines.add(t("**للمقارنة:** ", "**Compared with:** ") + period(b.range(), false));
            lines.addAll(dailyBlock(metric, b));
            Double avgA = a.average();
            Double avgB = b.average();
            lines.add(avgA != null && avgB != null
                    ? t("• الفرق في المتوسط اليومي: ", "• Difference in daily average: ")
                            + signed(display(metric, avgA) - display(metric, avgB), decimals(metric)) + " " + unit(metric)
                    : t("• لا يمكن حساب الفرق لعدم توفر بيانات في إحدى الفترتين.",
                            "• The difference can't be calculated: one of the periods has no data."));
        }
        lines.add(googleHealthFooter(metric == Metric.RESTING_HEART_RATE, cumulative(metric) && includesToday(a.range())));
        return String.join("\n", lines);
    }

    private List<String> dailyBlock(Metric metric, DailySeries s) {
        List<String> lines = new ArrayList<>();
        String unit = " " + unit(metric);
        int dec = decimals(metric);
        if (s.daysWithData() == 0) {
            lines.add(t("• لا توجد بيانات محفوظة من Google Health لهذه الفترة.",
                    "• No Google Health data is stored for this period."));
            return lines;
        }
        if (s.range().days() == 1) {
            lines.add("• " + dailyName(metric) + ": " + number(display(metric, s.days().get(0).value()), dec) + unit);
            return lines;
        }
        if (cumulative(metric))
            lines.add(t("• المجموع: ", "• Total: ") + number(display(metric, s.total()), dec) + unit);
        lines.add(t("• المتوسط اليومي: ", "• Daily average: ") + number(display(metric, s.average()), dec) + unit
                + t(" (على الأيام التي فيها بيانات)", " (over days with data)"));
        lines.add(t("• الأدنى: ", "• Lowest day: ") + number(display(metric, s.min()), dec) + unit + " · "
                + t("الأعلى: ", "Highest day: ") + number(display(metric, s.max()), dec) + unit);
        lines.add(t("• أيام فيها بيانات: ", "• Days with data: ") + s.daysWithData() + t(" من ", " of ") + s.range().days());
        Set<LocalDate> missing = new TreeSet<>();
        for (LocalDate d = s.range().start(); !d.isAfter(s.range().end()); d = d.plusDays(1)) missing.add(d);
        s.days().stream().map(DayValue::date).forEach(missing::remove);
        if (!missing.isEmpty()) lines.add(missingLine(missing, false));
        return lines;
    }

    public String activity(ActivitySummary a, ActivitySummary b, boolean defaulted) {
        List<String> lines = new ArrayList<>();
        lines.add(title(t("النشاط", "Activity")));
        lines.add(periodLine(a.activeMinutes().range(), false, defaulted));
        lines.addAll(activityBlock(a));
        if (b != null) {
            lines.add("");
            lines.add(t("**للمقارنة:** ", "**Compared with:** ") + period(b.activeMinutes().range(), false));
            lines.addAll(activityBlock(b));
            Double avgA = a.activeMinutes().average();
            Double avgB = b.activeMinutes().average();
            lines.add(avgA != null && avgB != null
                    ? t("• الفرق في متوسط دقائق النشاط اليومي: ", "• Difference in daily average active minutes: ")
                            + signed(avgA - avgB, 0) + " " + t("دقيقة", "min")
                    : t("• لا يمكن حساب الفرق لعدم توفر بيانات في إحدى الفترتين.",
                            "• The difference can't be calculated: one of the periods has no data."));
        }
        lines.add(googleHealthFooter(false, includesToday(a.activeMinutes().range())));
        return String.join("\n", lines);
    }

    private List<String> activityBlock(ActivitySummary s) {
        List<String> lines = new ArrayList<>(dailyBlock(Metric.ACTIVITY, s.activeMinutes()));
        lines.add(t("• جلسات التمرين المسجلة: ", "• Exercise sessions recorded: ") + s.exerciseSessions()
                + (s.exerciseSessions() == 0 ? "" : t(" (المدة الإجمالية ", " (total ") + duration(s.exerciseMinutes()) + ")"));
        return lines;
    }

    private String dailyName(Metric metric) {
        return switch (metric) {
            case RESTING_HEART_RATE -> t("نبض الراحة", "Resting heart rate");
            case HRV -> t("تقلب معدل ضربات القلب (HRV)", "Heart rate variability (HRV)");
            case SPO2 -> t("تشبع الأكسجين (SpO2)", "Blood oxygen (SpO2)");
            case STEPS -> t("الخطوات", "Steps");
            case DISTANCE -> t("المسافة", "Distance");
            case TOTAL_CALORIES -> t("السعرات الإجمالية", "Total calories");
            case ACTIVE_CALORIES -> t("السعرات النشطة", "Active calories");
            case ACTIVITY -> t("دقائق النشاط", "Active minutes");
            default -> throw new IllegalArgumentException("Not a daily metric.");
        };
    }

    String unit(Metric metric) {
        return switch (metric) {
            case RESTING_HEART_RATE -> t("نبضة/دقيقة", "bpm");
            case HRV -> t("مللي ثانية", "ms");
            case SPO2 -> "%";
            case STEPS -> t("خطوة", "steps");
            case DISTANCE -> t("كم", "km");
            case TOTAL_CALORIES, ACTIVE_CALORIES -> t("سعرة", "kcal");
            case ACTIVITY -> t("دقيقة", "min");
            default -> "";
        };
    }

    static int decimals(Metric metric) {
        return switch (metric) {
            case DISTANCE -> 2;
            case SPO2 -> 1;
            default -> 0;
        };
    }

    /** Stored distance is in metres; it is shown in kilometres. */
    static double display(Metric metric, double value) {
        return metric == Metric.DISTANCE ? value / 1000.0 : value;
    }

    private static boolean cumulative(Metric metric) {
        return metric == Metric.STEPS || metric == Metric.DISTANCE || metric == Metric.TOTAL_CALORIES
                || metric == Metric.ACTIVE_CALORIES || metric == Metric.ACTIVITY;
    }

    private boolean includesToday(Range range) {
        return !range.end().isBefore(today);
    }

    private String googleHealthFooter(boolean heartRate, boolean todayInProgress) {
        String text = t("المصدر: بيانات Google Health المزامَنة مسبقًا في RepoCare، وليست قراءات سوار RepoCare.",
                "Source: Google Health data already synced to RepoCare, not RepoCare Band readings.");
        if (todayInProgress) text += t(" أرقام اليوم قد تتغير حتى المزامنة التالية.",
                " Today's numbers may change until the next sync.");
        if (heartRate) text += t(" للاطلاع على آخر قراءة من السوار اسأل عن «قراءات سواري».",
                " For your latest band reading, ask about \"my band readings\".");
        // The chat adds its own informational footer below; this line attributes the source only.
        return "\n_" + text + "_";
    }

    // ---- glucose ----------------------------------------------------------------------------------------------------

    public String glucose(AnalyticsResponse r, Range requested, boolean patternsAsked, boolean defaulted,
            SourceMode source) {
        List<String> lines = new ArrayList<>();
        String provider = r.source() == null ? null : providerName(r.source().provider());
        lines.add(title(t("السكر (حساس مستمر CGM)", "Glucose (CGM)") + (provider == null ? "" : " — " + provider)));
        lines.add(periodLine(requested, false, defaulted));
        Metrics m = r.metrics();
        if (m == null || m.readings() == 0 || provider == null) {
            String requestedSource = source == SourceMode.AUTO ? t("Nightscout أو CareLink", "Nightscout or CareLink")
                    : providerName(source.name());
            lines.add(t("• لا توجد قراءات حساس سكر (CGM) محفوظة من " + requestedSource + " لهذه الفترة.",
                    "• No CGM readings from " + requestedSource + " are stored for this period."));
            lines.add(glucoseFooter());
            return String.join("\n", lines);
        }
        if (r.period() != null && r.period().partial() && r.period().measureEnd() != null)
            lines.add(t("• البيانات متاحة حتى ", "• Data observed until ") + iso(dateTime(r.period().measureEnd())));
        lines.add(dataLine(m.readings(), m.coverage() == null ? null : m.coverage().percent(), r.sufficiency()));
        if (patternsAsked) {
            lines.addAll(patterns(r.patterns()));
        }
        lines.addAll(glucoseMetrics(m.meanMgDl(), m.tirPercent(), m.tarPercent(), m.tbrPercent(), m.gmiPercent(),
                m.cvPercent(), m.gmiSuppressedReason()));
        if (r.sufficiency() != null && "DESCRIPTIVE".equals(r.sufficiency().status()))
            lines.add(descriptiveNote(r.sufficiency()));
        var excluded = r.source() == null || r.source().excluded() == null ? List.<com.repocare.backend.glucose.analytics
                .GlucoseAnalyticsDtos.ExcludedSource>of() : r.source().excluded();
        if (!excluded.isEmpty()) {
            List<String> names = excluded.stream().map(e -> providerName(e.provider()) + " (" + number(e.cgmReadings(), 0)
                    + t(" قراءة)", " readings)")).toList();
            lines.add(t("• مصادر أخرى فيها قراءات لنفس الفترة لم تُدمج: ", "• Other sources with readings in this period "
                    + "were not combined: ") + String.join(", ", names));
        }
        lines.add(glucoseFooter());
        return String.join("\n", lines);
    }

    private List<String> patterns(Patterns p) {
        List<String> lines = new ArrayList<>();
        if (p == null || "INSUFFICIENT_EVIDENCE".equals(p.status())) {
            lines.add(t("• التكرار: لا توجد بيانات مكتملة كافية للتحقق من وجود ارتفاع أو انخفاض متكرر في وقت محدد من اليوم"
                            + (p == null || p.rules() == null ? "" : " (يلزم " + p.rules().minEligibleDays()
                            + " أيام مؤهلة على الأقل لكل فترة زمنية)") + ".",
                    "• Repeats: there isn't enough complete data to check for a repeated high or low at a time of day"
                            + (p == null || p.rules() == null ? "" : " (at least " + p.rules().minEligibleDays()
                            + " eligible days per time block are needed)") + "."));
            return lines;
        }
        List<PatternFinding> findings = p.findings() == null ? List.of() : p.findings();
        if (findings.isEmpty()) {
            lines.add(t("• التكرار: لم يظهر ارتفاع أو انخفاض متكرر يحقق قواعد الاكتشاف في هذه الفترة.",
                    "• Repeats: no repeated high or low met the detection rules in this period."));
            return lines;
        }
        for (PatternFinding f : findings) {
            boolean high = "HIGH".equals(f.kind());
            String block = iso(String.format(Locale.ROOT, "%02d:00–%02d:00", f.blockStartHour(), f.blockEndHour() % 24));
            String threshold = number(f.thresholdMgDl(), 0) + " mg/dL";
            lines.add(high
                    ? t("• ارتفاع متكرر (أعلى من " + threshold + ") يبدأ بين " + block + " في " + f.affectedDays() + " من "
                            + f.eligibleDays() + " أيام مؤهلة (" + f.episodes() + " نوبات)",
                    "• Repeated highs (above " + threshold + ") starting between " + block + " on " + f.affectedDays()
                            + " of " + f.eligibleDays() + " eligible days (" + f.episodes() + " episodes)")
                    : t("• انخفاض متكرر (أقل من " + threshold + ") يبدأ بين " + block + " في " + f.affectedDays() + " من "
                            + f.eligibleDays() + " أيام مؤهلة (" + f.episodes() + " نوبات)",
                    "• Repeated lows (below " + threshold + ") starting between " + block + " on " + f.affectedDays()
                            + " of " + f.eligibleDays() + " eligible days (" + f.episodes() + " episodes)"));
        }
        lines.add(t("• هذا يوضح متى تكررت القراءات، ولا يحدد سببها.",
                "• This shows when the readings repeated, not why."));
        return lines;
    }

    public String glucoseComparison(PeriodComparisonResponse r, Range requestedA, Range requestedB, boolean defaulted,
            SourceMode source) {
        List<String> lines = new ArrayList<>();
        String provider = r.source() == null || r.source().provider() == null ? null : providerName(r.source().provider());
        lines.add(title(t("مقارنة السكر (حساس مستمر CGM)", "Glucose comparison (CGM)")
                + (provider == null ? "" : " — " + provider)));
        lines.add(periodLine(requestedA, false, defaulted));
        lines.add(t("**مقارنة بـ:** ", "**Compared with:** ") + period(requestedB, false));
        if (provider == null || r.a() == null || r.b() == null) {
            lines.add(source == SourceMode.AUTO ? t("• لا يوجد مصدر سكر واحد فيه قراءات في الفترتين، لذلك لم تتم المقارنة (لا يتم دمج المصادر).",
                    "• No single CGM source has readings in both periods, so they were not compared (sources are "
                            + "never combined).") : t("• لا تتوفر قراءات من " + providerName(source.name()) + " في كلتا الفترتين.",
                            "• " + providerName(source.name()) + " does not have readings in both periods."));
            lines.add(glucoseFooter());
            return String.join("\n", lines);
        }
        lines.add(t("**الفترة الحالية:**", "**Current period:**"));
        lines.addAll(periodResult(r.a()));
        lines.add(t("**الفترة السابقة:**", "**Previous period:**"));
        lines.addAll(periodResult(r.b()));
        var d = r.deltas();
        if (d != null) {
            List<String> parts = new ArrayList<>();
            if (d.meanMgDl() != null) parts.add(t("المتوسط ", "average ") + signed(d.meanMgDl(), 0) + " mg/dL");
            if (d.tirPp() != null) parts.add("TIR " + signed(d.tirPp(), 1) + t(" نقطة مئوية", " percentage points"));
            if (d.tarPp() != null) parts.add("TAR " + signed(d.tarPp(), 1) + t(" نقطة مئوية", " percentage points"));
            if (d.tbrPp() != null) parts.add("TBR " + signed(d.tbrPp(), 1) + t(" نقطة مئوية", " percentage points"));
            if (d.cvPp() != null) parts.add("CV " + signed(d.cvPp(), 1) + t(" نقطة مئوية", " percentage points"));
            if (d.gmiPp() != null) parts.add("GMI " + signed(d.gmiPp(), 1) + t(" نقطة مئوية", " percentage points"));
            if (!parts.isEmpty())
                lines.add(t("• الفرق (الحالية ناقص السابقة): ", "• Difference (current minus previous): ")
                        + String.join(" · ", parts));
        }
        lines.add(glucoseFooter());
        return String.join("\n", lines);
    }

    private List<String> periodResult(PeriodResult p) {
        List<String> lines = new ArrayList<>();
        Metrics m = p.metrics();
        if (m == null || m.readings() == 0) {
            lines.add(t("• لا توجد قراءات في هذه الفترة.", "• No readings in this period."));
            return lines;
        }
        lines.add(dataLine(m.readings(), m.coverage() == null ? null : m.coverage().percent(), p.sufficiency()));
        lines.addAll(glucoseMetrics(m.meanMgDl(), m.tirPercent(), m.tarPercent(), m.tbrPercent(), m.gmiPercent(),
                m.cvPercent(), m.gmiSuppressedReason()));
        return lines;
    }

    /** Why the numbers are descriptive only, from the analytics service's own reasons; never a guessed reason. */
    private String descriptiveNote(Sufficiency s) {
        List<String> why = new ArrayList<>();
        List<String> reasons = s.reasons() == null ? List.of() : s.reasons();
        if (reasons.contains("PERIOD_TOO_SHORT"))
            why.add(t("المدة المرصودة حتى الآن أقل من " + s.requiredDays() + " يومًا كاملة",
                    "the period observed so far is shorter than " + s.requiredDays() + " full days"));
        if (reasons.contains("LOW_COVERAGE"))
            why.add(t("تغطية الحساس أقل من " + number(s.requiredCoveragePercent(), 0) + "%",
                    "sensor coverage is below " + number(s.requiredCoveragePercent(), 0) + "%"));
        if (reasons.contains("IRREGULAR_CADENCE"))
            why.add(t("القراءات ليست على فاصل زمني منتظم", "the readings are not at a regular interval"));
        String base = t("• هذه الأرقام تصف القراءات المتاحة فقط وليست ملخصًا ممثِّلًا للفترة",
                "• These numbers describe the available readings only, not a representative summary of the period");
        return why.isEmpty() ? base + "." : base + t(" (", " (") + String.join(t("، ", "; "), why) + ").";
    }

    private String dataLine(int readings, Double coverage, Sufficiency sufficiency) {
        String status = sufficiency == null ? null : switch (sufficiency.status()) {
            case "REPRESENTATIVE" -> t("ممثِّلة للفترة", "representative");
            case "DESCRIPTIVE" -> t("محدودة (وصفية فقط)", "limited (descriptive only)");
            default -> t("لا توجد بيانات", "no data");
        };
        return t("• القراءات: ", "• Readings: ") + number(readings, 0)
                + (coverage == null ? "" : t(" · التغطية: ", " · coverage: ") + number(coverage, 1) + "%")
                + (status == null ? "" : t(" · كفاية البيانات: ", " · data sufficiency: ") + status);
    }

    private List<String> glucoseMetrics(Double mean, Double tir, Double tar, Double tbr, Double gmi, Double cv,
            String gmiSuppressed) {
        List<String> lines = new ArrayList<>();
        String na = t("غير متاح", "not available");
        lines.add(t("• متوسط السكر: ", "• Average glucose: ") + (mean == null ? na : number(mean, 0) + " mg/dL"));
        lines.add(t("• الوقت ضمن النطاق (TIR، 70–180 mg/dL): ", "• Time in Range (TIR, 70–180 mg/dL): ")
                + (tir == null ? na : number(tir, 1) + "%"));
        lines.add(t("• الوقت فوق النطاق (TAR، أعلى من 180 mg/dL): ", "• Time Above Range (TAR, above 180 mg/dL): ")
                + (tar == null ? na : number(tar, 1) + "%"));
        lines.add(t("• الوقت تحت النطاق (TBR، أقل من 70 mg/dL): ", "• Time Below Range (TBR, below 70 mg/dL): ")
                + (tbr == null ? na : number(tbr, 1) + "%"));
        lines.add("• GMI: " + (gmi == null
                ? t("غير معروض لأن البيانات غير كافية لفترة ممثِّلة", "not shown because the data is not enough for a "
                        + "representative period")
                : number(gmi, 1) + "%" + t(" (تقدير من متوسط الحساس، وليس تحليل HbA1c مخبري)",
                        " (an estimate from CGM average glucose, not a laboratory HbA1c)")));
        lines.add(t("• معامل التذبذب (CV): ", "• Variability (CV): ") + (cv == null ? na : number(cv, 1) + "%"));
        return lines;
    }

    private String glucoseFooter() {
        return "\n_" + t("المصدر: قراءات حساس السكر المستمر (CGM) من Nightscout أو CareLink المحفوظة في RepoCare، "
                        + "وليست تحليل سكر مخبري._",
                "Source: continuous glucose monitor (CGM) readings from Nightscout or CareLink stored in RepoCare, not "
                        + "a laboratory glucose test._");
    }

    private static String providerName(String provider) {
        if (provider == null) return null;
        return switch (provider) {
            case "NIGHTSCOUT" -> "Nightscout";
            case "CARELINK_CSV" -> "CareLink CSV";
            default -> "CGM";
        };
    }

    // ---- shared -----------------------------------------------------------------------------------------------------

    private String title(String metric) {
        return "**" + metric + (metric.startsWith(t("السكر", "Glucose")) || metric.contains("CGM") ? "" : " — Google Health")
                + "**";
    }

    private String periodLine(Range range, boolean sleep, boolean defaulted) {
        return (defaulted ? t("**الفترة (لم تُحدد فترة، فاستُخدمت الافتراضية):** ", "**Period (none given, default used):** ")
                : t("**الفترة:** ", "**Period:** ")) + period(range, sleep);
    }

    String period(Range r, boolean sleep) {
        String start = iso(r.start().toString());
        String end = iso(r.end().toString());
        String zoneNote = t(" (بتوقيت الرياض)", " (Asia/Riyadh)");
        return switch (r.kind()) {
            case TODAY -> sleep ? t("اليوم — النوم الذي انتهى يوم ", "today — sleep that ended on ") + start + zoneNote
                    : t("اليوم، ", "today, ") + start + zoneNote;
            case YESTERDAY -> sleep ? t("أمس — النوم الذي انتهى يوم ", "yesterday — sleep that ended on ") + start + zoneNote
                    : t("أمس، ", "yesterday, ") + start + zoneNote;
            case LAST_NIGHT -> t("البارحة — النوم الذي انتهى صباح يوم ", "last night — sleep that ended on the morning of ")
                    + start + zoneNote;
            case THIS_WEEK -> t("هذا الأسبوع (أسبوع تقويمي من الأحد)، من ", "this calendar week (from Sunday), ") + start
                    + t(" إلى اليوم ", " to today ") + end + zoneNote;
            case LAST_WEEK -> t("الأسبوع التقويمي الماضي، من الأحد ", "last calendar week, Sunday ") + start
                    + t(" إلى السبت ", " to Saturday ") + end + zoneNote;
            case ROLLING -> t("آخر " + r.days() + " أيام (تشمل اليوم)، من ", "the last " + r.days()
                    + " days (including today), ") + start + t(" إلى ", " to ") + end + zoneNote;
        } + (sleep && r.days() > 1 ? t("، حسب تاريخ الاستيقاظ", ", by wake-up date") : "");
    }

    private String missingLine(Set<LocalDate> missing, boolean nights) {
        String label = nights ? t("• ليالٍ بلا نوم رئيسي محفوظ: ", "• Nights without stored main sleep: ")
                : t("• أيام بلا بيانات محفوظة: ", "• Days without stored data: ");
        if (missing.size() > MAX_LISTED_DATES) return label + missing.size();
        return label + String.join(", ", missing.stream().map(d -> iso(d.toString())).toList());
    }

    private String duration(double minutes) {
        long total = Math.round(minutes);
        long h = total / 60;
        long m = total % 60;
        if (h == 0) return m + t(" د", " min");
        return h + t(" س ", " h ") + m + t(" د", " min");
    }

    private String signedDuration(double minutes) {
        long rounded = Math.round(minutes);
        return (rounded > 0 ? "+" : rounded < 0 ? "−" : "") + duration(Math.abs(rounded));
    }

    private String signed(double value, int decimals) {
        BigDecimal rounded = round(value, decimals);
        String sign = rounded.signum() > 0 ? "+" : rounded.signum() < 0 ? "−" : "";
        return sign + number(rounded.abs().doubleValue(), decimals);
    }

    static String number(double value, int decimals) {
        DecimalFormat format = new DecimalFormat(decimals == 0 ? "#,##0" : "#,##0." + "0".repeat(decimals),
                DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        return format.format(round(value, decimals));
    }

    private static BigDecimal round(double value, int decimals) {
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP);
    }

    private static double average(List<Integer> values) {
        return values.stream().mapToInt(Integer::intValue).average().orElse(Double.NaN);
    }

    private String clock(Instant instant) {
        return TIME.format(instant.atZone(zone));
    }

    private String dateTime(Instant instant) {
        return instant.atZone(zone).toLocalDate() + " " + TIME.format(instant.atZone(zone));
    }

    /** Keeps dates, times and ranges left-to-right inside Arabic text. */
    private String iso(String text) {
        return l == AnswerLanguage.AR ? "⁦" + text + "⁩" : text;
    }

    private String t(String ar, String en) {
        return l == AnswerLanguage.AR ? ar : en;
    }
}
