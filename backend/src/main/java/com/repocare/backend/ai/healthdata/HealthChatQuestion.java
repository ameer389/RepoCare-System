package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.chat.EmergencySignalDetector;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.SourceMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognizes Google Health and CGM glucose questions (Arabic and English) locally and deterministically: no provider,
 * no storage, no I/O. A question that is not clearly one of them returns empty and keeps its existing chat route:
 * an explicit band question stays a band question, an explicit lab or HbA1c question stays a report question, a bare
 * "my heart rate" stays the band's latest reading and a bare "my glucose" stays the lab route.
 */
public final class HealthChatQuestion {

    public enum Domain { GOOGLE_HEALTH, GLUCOSE }

    public enum Metric {
        SLEEP(Domain.GOOGLE_HEALTH), HEART_RATE(Domain.GOOGLE_HEALTH), RESTING_HEART_RATE(Domain.GOOGLE_HEALTH),
        HRV(Domain.GOOGLE_HEALTH), SPO2(Domain.GOOGLE_HEALTH), STEPS(Domain.GOOGLE_HEALTH),
        DISTANCE(Domain.GOOGLE_HEALTH), TOTAL_CALORIES(Domain.GOOGLE_HEALTH), ACTIVE_CALORIES(Domain.GOOGLE_HEALTH),
        ACTIVITY(Domain.GOOGLE_HEALTH), GLUCOSE_SUMMARY(Domain.GLUCOSE), GLUCOSE_PATTERNS(Domain.GLUCOSE);

        private final Domain domain;

        Metric(Domain domain) { this.domain = domain; }

        public Domain domain() { return domain; }
    }

    public enum SleepStage { DEEP, LIGHT, REM }

    /** Why a recognized question is answered with a fixed clarification instead of data. */
    public enum Clarification {
        NONE, BAND_OR_GOOGLE_HEALTH, LAB_OR_CGM, UNSUPPORTED_PERIOD, MULTIPLE_METRICS, GOOGLE_HEALTH_GLUCOSE,
        NIGHTSCOUT_OR_CARELINK
    }

    /** The requested period. LAST_NIGHT is sleep only (wake-up date today); ROLLING uses {@code days}. */
    public enum PeriodKind { TODAY, YESTERDAY, LAST_NIGHT, THIS_WEEK, LAST_WEEK, ROLLING }

    public record Period(PeriodKind kind, int days, boolean compare, boolean stated) {
        static Period of(PeriodKind kind) { return new Period(kind, kind == PeriodKind.ROLLING ? 7 : 1, false, true); }
        static Period rolling(int days) { return new Period(PeriodKind.ROLLING, days, false, true); }
        Period compared() { return new Period(kind, days, true, stated); }
        Period defaulted() { return new Period(kind, days, compare, false); }
    }

    public record Parsed(Metric metric, SleepStage stage, Period period, Clarification clarification,
            boolean followUp, SourceMode glucoseSource) {
        public Domain domain() { return metric.domain(); }
    }

    private static final String NB = "(?<!\\p{L})";
    private static final String NA = "(?!\\p{L})";

    // ---- sources --------------------------------------------------------------------------------------------------
    private static final Pattern BAND = Pattern.compile("\\b(?:band|bracelet|wristband)\\b|سوار|اسوار");
    private static final Pattern GOOGLE_HEALTH = Pattern.compile("\\b(?:google|fitbit|pixel watch|smart ?watch|watch)\\b"
            + "|جوجل|قوقل|غوغل|فيتبت|" + NB + "(?:ساعتي|ساعتي الذكيه|الساعه الذكيه|ساعه ذكيه)" + NA);
    private static final Pattern LAB = Pattern.compile("\\b(?:labs?|laboratory|reports?|tests?|fasting|hba1c|a1c)\\b"
            + "|تحليل|تحاليل|مختبر|تقرير|صايم|صائم|صيام|تراكمي");
    private static final Pattern CGM_SOURCE = Pattern.compile("\\b(?:cgm|nightscout|carelink|dexcom|libre|sensor)\\b"
            + "|مستشعر|حساس|القياس المستمر|مراقبه مستمره|نايت ?سكاوت|كير ?لينك|كيرلنك");
    private static final Pattern NIGHTSCOUT = Pattern.compile("\\bnightscout\\b|نايت ?سكاوت");
    private static final Pattern CARELINK = Pattern.compile("\\bcarelink\\b|كير ?لينك|كيرلنك");

    // ---- glucose ----------------------------------------------------------------------------------------------------
    private static final Pattern GLUCOSE_WORD = Pattern.compile("\\b(?:glucose|blood sugar|sugar|bg|hypoglyc\\w*|hyperglyc\\w*|hypos?|hypers?)\\b"
            + "|سكر(?!يات)|جلوكوز|غلوكوز");
    /** CGM metrics that name glucose on their own. */
    private static final Pattern CGM_METRIC_ALONE = Pattern.compile("\\b(?:time (?:in|above|below) range|tir|tar|tbr|gmi"
            + "|glucose management indicator)\\b|الوقت (?:في|ضمن|داخل|فوق|تحت) النطاق|مؤشر اداره الجلوكوز");
    /** CGM metrics that need a glucose word ("average", "in range", "variability"). */
    private static final Pattern CGM_METRIC_WITH_WORD = Pattern.compile("\\b(?:in range|above range|below range|average"
            + "|mean|cv|variability|coefficient of variation)\\b|ضمن النطاق|في النطاق|داخل النطاق|فوق النطاق|تحت النطاق"
            + "|متوسط|تذبذب|تقلب|معامل الاختلاف");
    private static final Pattern REPEATED = Pattern.compile("\\b(?:patterns?|repeat\\w*|recurr\\w*|when does|when do"
            + "|usually|times? of (?:the )?day|what time)\\b|يتكرر|تكرر|متكرر|" + NB + "متي" + NA + "|اي وقت|اوقات|عاده|نمط");
    private static final Pattern HIGH_LOW = Pattern.compile("\\b(?:high|highs|low|lows|spikes?|hypoglyc\\w*|hyperglyc\\w*|hypos?|hypers?)\\b"
            + "|ارتفاع|انخفاض|هبوط|يرتفع|ينخفض|يطلع|ينزل");

    // ---- Google Health metrics (checked in this order; each match is masked so "heart rate" inside HRV is not counted
    // again) ----------------------------------------------------------------------------------------------------------
    private static final Pattern SLEEP = Pattern.compile("\\b(?:sleep\\w*|slept|naps?|napped)\\b|نوم|نمت|نايم|قيلوله");
    private static final Pattern DEEP = Pattern.compile("\\bdeep\\b|عميق");
    private static final Pattern LIGHT = Pattern.compile("\\blight\\b|خفيف");
    private static final Pattern REM = Pattern.compile("\\brem\\b|حركه العين");
    private static final Pattern HRV = Pattern.compile("\\b(?:hrv|heart rate variability)\\b"
            + "|(?:تقلب|تباين|تغير) (?:معدل )?(?:نبض|النبض|نبضي|ضربات القلب)");
    private static final Pattern HEART = Pattern.compile("\\b(?:heart ?rate|pulse|bpm)\\b|نبض|ضربات القلب");
    private static final Pattern RESTING = Pattern.compile("\\bresting\\b|الراحه");
    private static final Pattern SPO2 = Pattern.compile("\\b(?:spo2|blood oxygen|oxygen saturation|oxygen level|oxygen)\\b"
            + "|اكسجين|تشبع");
    private static final Pattern CALORIES = Pattern.compile("\\b(?:calorie\\w*|kcal|burn\\w*)\\b"
            + "|كيلو ?(?:سعر\\p{L}*|كالوري\\p{L}*)|سعرات|سعره|كالوري|حرقت|حرق");
    private static final Pattern ACTIVE_ENERGY = Pattern.compile("\\b(?:active|activity|exercise)\\b|نشط|النشاط|الحركه|بالحركه");
    private static final Pattern DISTANCE = Pattern.compile("\\b(?:distance|how far|km|kilomet\\w*|miles?)\\b|مسافه|كيلو ?متر|كم كيلو");
    private static final Pattern STEPS = Pattern.compile("\\b(?:steps?|walk\\w*)\\b|خطوه|خطوات|خطو|مشيت|مشي");
    private static final Pattern ACTIVITY = Pattern.compile("\\b(?:active minutes|activity|activities|exercis\\w*"
            + "|workouts?|work out|worked out|trained|training)\\b|دقائق النشاط|نشاط|تمرين|تمارين|تمرنت|تدريب|رياضتي");

    // ---- wording -----------------------------------------------------------------------------------------------------
    private static final Pattern PERSONAL = Pattern.compile("\\b(?:my|i|me|mine|did i|have i)\\b|" + NB
            + "(?:عندي|لي|حقي|حقتي|معي|نومي|نمت|مشيت|حرقت|تمرنت|نبضي|خطواتي|سعراتي|نشاطي|سكري|مستواي|قياساتي|بياناتي"
            + "|نسبتي|معدلي|متوسطي)" + NA);
    private static final Pattern EDUCATION = Pattern.compile("\\b(?:should|normal|healthy|recommended|ideal|enough"
            + "|need|define|meaning)\\b|\\bwhat (?:is|are) (?!my)|طبيعي|المفروض|المثالي|ينصح|يحتاج|احتاج|يكفي|كافي"
            + "|" + NB + "(?:ما هو|ماهو|ما هي|ماهي|ايش يعني|وش يعني|ماذا يعني|ما معني)" + NA);
    private static final Pattern AGGREGATE = Pattern.compile("\\b(?:average|mean|min|minimum|max|maximum|highest"
            + "|lowest|peak)\\b|متوسط|اعلي|اقل|ادني|اقصي");
    private static final Pattern COMPARE = Pattern.compile("\\b(?:compare\\w*|vs|versus|changed?|difference)\\b"
            + "|قارن|مقارنه|بالمقارنه|مقابل|الفرق|تغير");
    /** A short message that continues the previous health-data turn: "and my steps?", "والنبض؟", "طيب الخطوات". */
    private static final Pattern FOLLOW_UP_MARKER = Pattern.compile("^(?:and|what about|how about|also)\\b"
            + "|^(?:طيب|وش عن|ماذا عن|وماذا عن|وماذا|بالنسبه)" + NA + "|^و\\p{L}");

    // ---- periods (matched spans are masked, in this order) -----------------------------------------------------------
    private static final Pattern ROLLING_NUMBER = Pattern.compile(
            "\\b(?:last|past|previous)\\s+(\\d{1,3})\\s+days?\\b|" + NB + "[وفب]?(?:اخر|خلال)(?: ال)?\\s*(\\d{1,3})\\s*(?:يوم|ايام)"
                    + NA + "|" + NB + "(\\d{1,3})\\s*(?:يوم|ايام)\\s*(?:الماضيه|الاخيره|اللي فاتت)" + NA);
    private static final Pattern ROLLING_7 = Pattern.compile("\\b(?:(?:last|past) seven days|(?:over|in|during) the"
            + " (?:last|past) week|the (?:last|past) week|this past week|past week|weekly|during the week"
            + "|over the week)\\b"
            + "|" + NB + "[وفب]?(?:اخر سبع(?:ه)? ايام|اخر اسبوع|خلال (?:ال)?اسبوع|طوال الاسبوع|الاسبوع الاخير|اسبوعيا)" + NA);
    private static final Pattern ROLLING_14 = Pattern.compile("\\b(?:(?:last|past) (?:two|2) weeks|fortnight|(?:last|past)"
            + " fourteen days)\\b|اسبوعين");
    private static final Pattern ROLLING_30 = Pattern.compile("\\b(?:(?:last|past) thirty days|past month|the last month"
            + "|over the last month|in the last month)\\b|" + NB + "[وفب]?(?:اخر شهر|خلال (?:اخر )?شهر|اخر ثلاثين يوم)" + NA);
    private static final Pattern THIS_WEEK = Pattern.compile("\\bthis week\\b|هذا الاسبوع|الاسبوع هذا|هالاسبوع|الاسبوع الحالي");
    private static final Pattern LAST_WEEK = Pattern.compile("\\b(?:last week|previous week|the week before)\\b"
            + "|الاسبوع (?:الماضي|السابق|اللي فات|الفايت|اللي قبله|الي قبله|الذي قبله)");
    private static final Pattern LAST_NIGHT = Pattern.compile("\\blast night\\b|" + NB
            + "[وفب]?(?:البارحه|ليله امس|ليلت امس|امس بالليل|الليله الماضيه|الليله اللي فاتت)" + NA);
    /** Days other than today and yesterday are not supported; masked first so "yesterday" inside them is not read. */
    private static final Pattern OTHER_DAY = Pattern.compile("\\b(?:the )?day before yesterday\\b|\\b\\d+ days ago\\b"
            + "|" + NB + "(?:اول امس|اول من امس|قبل امس|قبل يومين)" + NA);
    private static final Pattern TODAY = Pattern.compile("\\btoday\\b|" + NB + "(?:اليوم|لليوم|باليوم|واليوم)" + NA);
    private static final Pattern YESTERDAY = Pattern.compile("\\byesterday\\b|" + NB + "(?:امس|بامس|وامس|البارح)" + NA);
    private static final Pattern UNSUPPORTED = Pattern.compile("\\b(?:years?|months|this month|last month|january|february"
            + "|march|april|june|july|august|september|october|november|december|\\d{4})\\b"
            + "|" + NB + "(?:سنه|السنه|عام|العام|اشهر|شهور)" + NA + "|هذا الشهر|الشهر الماضي|الشهر اللي فات|الشهر السابق|يناير|فبراير|مارس|ابريل|مايو"
            + "|يونيو|يوليو|اغسطس|سبتمبر|اكتوبر|نوفمبر|ديسمبر");
    private static final Pattern PERIOD_FOLLOW_UP_WORDS = Pattern.compile(
            "(?:(?:and|what about|how about|also|compare|it|with|to|for|in|over|the|last|past|previous|طيب|وش عن|ماذا عن|وماذا عن|و|قارن|هذا|عن|مع)(?:\\s+|$))*");

    private static final int MAX_FOLLOW_UP_WORDS = 7;

    private HealthChatQuestion() {
    }

    /**
     * @param question         the current message
     * @param priorRestricted  earlier USER messages of this session that were health-data turns, newest first; a short
     *                         follow-up ("وأمس؟", "and last week?", "والخطوات؟") borrows the metric or period from them
     * @param googleHealth     Google Health chat retrieval is enabled
     * @param glucose          glucose chat retrieval is enabled
     */
    public static Optional<Parsed> parse(String question, List<String> priorRestricted, boolean googleHealth,
            boolean glucose) {
        if (question == null || question.isBlank() || (!googleHealth && !glucose)) return Optional.empty();
        Signals s = Signals.of(question);
        Optional<Parsed> standalone = standalone(s, googleHealth, glucose);
        if (standalone.isPresent() && (standalone.get().period().stated() || s.bothCgmSources)) return standalone;
        Optional<Parsed> followUp = followUp(s, priorRestricted, googleHealth, glucose);
        return followUp.isPresent() ? followUp : standalone;
    }

    private static Optional<Parsed> standalone(Signals s, boolean googleHealth, boolean glucose) {
        if (s.lab || s.band && !s.googleHealth) return Optional.empty();
        if (s.multipleMetrics) {
            Metric first = s.metric;
            boolean enabled = first != null && (first.domain() == Domain.GOOGLE_HEALTH ? googleHealth : glucose);
            if (enabled && (s.personal || s.period != null))
                return Optional.of(new Parsed(first, null, defaultPeriod(first), Clarification.MULTIPLE_METRICS, false,
                        s.glucoseSource));
            return Optional.empty();
        }
        if (s.metric == null) return Optional.empty();
        if (s.metric.domain() == Domain.GLUCOSE) return glucose ? glucoseQuestion(s) : Optional.empty();
        return googleHealth ? googleHealthQuestion(s) : Optional.empty();
    }

    private static Optional<Parsed> glucoseQuestion(Signals s) {
        // An explicit lab, fasting or HbA1c question keeps the report route.
        if (s.lab) return Optional.empty();
        if (s.education && !s.personal && s.period == null) return Optional.empty();
        boolean framed = s.personal || s.period != null || s.compare || s.glucoseSource != SourceMode.AUTO;
        if (!framed) return Optional.empty();
        if (s.bothCgmSources) return Optional.of(parsed(s, Clarification.NIGHTSCOUT_OR_CARELINK, false));
        if (s.googleHealth && !s.cgmSource)
            return Optional.of(parsed(s, Clarification.GOOGLE_HEALTH_GLUCOSE, false));
        if (!s.cgmMetric && !s.cgmSource && !s.compare && s.metric != Metric.GLUCOSE_PATTERNS) {
            // "my glucose last week" may mean a lab result or CGM data: ask. A bare "my glucose" keeps the lab route.
            // A period comparison ("compared with the previous week") is CGM: lab results are not compared by period.
            return s.period != null ? Optional.of(parsed(s, Clarification.LAB_OR_CGM, false)) : Optional.empty();
        }
        if (s.unsupportedPeriod) return Optional.of(parsed(s, Clarification.UNSUPPORTED_PERIOD, false));
        return Optional.of(parsed(s, Clarification.NONE, false));
    }

    private static Optional<Parsed> googleHealthQuestion(Signals s) {
        if (s.band && s.googleHealth) return Optional.of(parsed(s, Clarification.BAND_OR_GOOGLE_HEALTH, false));
        // An explicit band question keeps the band route.
        if (s.band) return Optional.empty();
        if (s.education && s.period == null && !s.compare) return Optional.empty();
        if (!(s.personal || s.period != null || s.compare || s.googleHealth)) return Optional.empty();
        // A bare "my heart rate" / "my oxygen" keeps the band's latest reading; a period, a summary word or Google
        // Health makes it a historical Google Health question.
        if ((s.metric == Metric.HEART_RATE || s.metric == Metric.SPO2)
                && !(s.period != null || s.compare || s.aggregate || s.googleHealth)) return Optional.empty();
        if (s.unsupportedPeriod) return Optional.of(parsed(s, Clarification.UNSUPPORTED_PERIOD, false));
        return Optional.of(parsed(s, Clarification.NONE, false));
    }

    private static Optional<Parsed> followUp(Signals s, List<String> priorRestricted, boolean googleHealth,
            boolean glucose) {
        if (priorRestricted == null || priorRestricted.isEmpty() || s.words > MAX_FOLLOW_UP_WORDS || s.band || s.lab)
            return Optional.empty();
        if (s.multipleMetrics) return Optional.empty();
        if (s.metric != null && s.period != null) return Optional.empty();
        // A metric without a period borrows the previous period only when worded as a continuation ("والخطوات؟").
        if (s.metric != null && !s.followUpMarker && s.glucoseSource == SourceMode.AUTO) return Optional.empty();
        if (s.metric == null && !s.periodOnly) return Optional.empty();
        Metric metric = s.metric;
        SleepStage stage = s.stage;
        Period period = s.period;
        boolean compare = s.compare;
        SourceMode source = s.glucoseSource;
        for (String prior : priorRestricted) {
            Signals p = Signals.of(prior);
            if (metric == null && p.metric != null && !p.multipleMetrics) {
                metric = p.metric;
                if (stage == null) stage = p.stage;
            }
            if (period == null && p.period != null) period = p.period;
            if (metric != null && metric.domain() == Domain.GLUCOSE && source == SourceMode.AUTO && p.metric != null) {
                if (p.metric.domain() != Domain.GLUCOSE) break;
                source = p.glucoseSource;
            }
            if (metric != null && (period != null || compare)
                    && (metric.domain() != Domain.GLUCOSE || source != SourceMode.AUTO || p.metric != null)) break;
        }
        if (metric == null) return Optional.empty();
        if (metric.domain() == Domain.GLUCOSE ? !glucose : !googleHealth) return Optional.empty();
        if (s.unsupportedPeriod) return Optional.of(new Parsed(metric, stage, defaultPeriod(metric),
                Clarification.UNSUPPORTED_PERIOD, true, source));
        Period resolved = period == null ? defaultPeriod(metric) : period;
        if (compare && !resolved.compare()) resolved = resolved.compared();
        return Optional.of(new Parsed(metric, stage, normalizeForMetric(metric, resolved), Clarification.NONE, true, source));
    }

    private static Parsed parsed(Signals s, Clarification clarification, boolean followUp) {
        Period period = s.period == null ? defaultPeriod(s.metric) : s.period;
        if (s.compare && !period.compare()) period = period.compared();
        return new Parsed(s.metric, s.stage, normalizeForMetric(s.metric, period), clarification, followUp, s.glucoseSource);
    }

    static boolean isPeriodFollowUp(String question) {
        return Signals.of(question).periodOnly;
    }

    /** LAST_NIGHT is a sleep period; for any other metric it is yesterday. */
    private static Period normalizeForMetric(Metric metric, Period period) {
        if (period.kind() == PeriodKind.LAST_NIGHT && metric != Metric.SLEEP)
            return new Period(PeriodKind.YESTERDAY, 1, period.compare(), period.stated());
        return period;
    }

    static Period defaultPeriod(Metric metric) {
        return switch (metric) {
            case SLEEP -> Period.of(PeriodKind.LAST_NIGHT).defaulted();
            case STEPS, DISTANCE, TOTAL_CALORIES, ACTIVE_CALORIES, ACTIVITY -> Period.of(PeriodKind.TODAY).defaulted();
            case HEART_RATE, RESTING_HEART_RATE, HRV, SPO2 -> Period.rolling(7).defaulted();
            case GLUCOSE_SUMMARY, GLUCOSE_PATTERNS -> Period.rolling(14).defaulted();
        };
    }

    /** Everything recognized in one message. */
    private record Signals(Metric metric, SleepStage stage, boolean multipleMetrics, Period period,
            boolean unsupportedPeriod, boolean compare, boolean personal, boolean education, boolean aggregate,
            boolean band, boolean googleHealth, boolean lab, boolean cgmSource, boolean cgmMetric, boolean followUpMarker,
            int words, boolean periodOnly, SourceMode glucoseSource, boolean bothCgmSources) {

        static Signals of(String question) {
            String text = EmergencySignalDetector.normalize(question);
            int words = text.isBlank() ? 0 : text.split(" ").length;
            boolean band = BAND.matcher(text).find();
            boolean googleHealth = GOOGLE_HEALTH.matcher(text).find();
            boolean lab = LAB.matcher(text).find();
            boolean cgmSource = CGM_SOURCE.matcher(text).find();
            boolean nightscout = NIGHTSCOUT.matcher(text).find();
            boolean carelink = CARELINK.matcher(text).find();
            SourceMode source = nightscout == carelink ? SourceMode.AUTO
                    : nightscout ? SourceMode.NIGHTSCOUT : SourceMode.CARELINK_CSV;
            boolean personal = PERSONAL.matcher(text).find();
            boolean education = EDUCATION.matcher(text).find();
            boolean aggregate = AGGREGATE.matcher(text).find();
            boolean compare = COMPARE.matcher(HRV.matcher(text).replaceAll(" ")).find();
            boolean followUpMarker = FOLLOW_UP_MARKER.matcher(text).find();

            // Periods first, masking each match so "the last week" is not also "last week".
            StringBuilder rest = new StringBuilder(text);
            Period period = null;
            boolean unsupported = false;
            boolean thisWeek;
            boolean lastWeek;
            boolean today;
            boolean yesterday;
            boolean lastNight;
            Integer rolling = rollingNumber(rest);
            if (rolling != null && (rolling < 1 || rolling > 30)) {
                unsupported = true;
                rolling = null;
            }
            if (rolling == null && mask(rest, ROLLING_30)) rolling = 30;
            if (rolling == null && mask(rest, ROLLING_14)) rolling = 14;
            if (rolling == null && mask(rest, ROLLING_7)) rolling = 7;
            thisWeek = mask(rest, THIS_WEEK);
            lastWeek = mask(rest, LAST_WEEK);
            if (mask(rest, OTHER_DAY)) unsupported = true;
            lastNight = mask(rest, LAST_NIGHT);
            today = mask(rest, TODAY);
            yesterday = mask(rest, YESTERDAY);
            String periodRemainder = UNSUPPORTED.matcher(rest).replaceAll(" ").strip().replaceAll("\\s+", " ");
            if (UNSUPPORTED.matcher(rest).find()) unsupported = true;
            if (compare) {
                if (thisWeek) period = Period.of(PeriodKind.THIS_WEEK);
                else if (rolling != null) period = Period.rolling(rolling);
                else if (today) period = Period.of(PeriodKind.TODAY);
                else if (lastNight) period = Period.of(PeriodKind.LAST_NIGHT);
                else if (yesterday) period = Period.of(PeriodKind.YESTERDAY);
                else if (lastWeek && !thisWeek) period = Period.rolling(7); // "compared with the previous week"
                if (period != null) period = period.compared();
            } else if (rolling != null) {
                period = Period.rolling(rolling);
            } else if (thisWeek) {
                period = Period.of(PeriodKind.THIS_WEEK);
            } else if (lastWeek) {
                period = Period.of(PeriodKind.LAST_WEEK);
            } else if (lastNight) {
                period = Period.of(PeriodKind.LAST_NIGHT);
            } else if (yesterday) {
                period = Period.of(PeriodKind.YESTERDAY);
            } else if (today) {
                period = Period.of(PeriodKind.TODAY);
            }
            if (period != null && unsupported) unsupported = false;

            // Metrics on the text without the period words.
            StringBuilder m = new StringBuilder(rest);
            List<Metric> metrics = new ArrayList<>();
            SleepStage stage = null;
            boolean glucoseWord = GLUCOSE_WORD.matcher(m).find();
            boolean cgmAlone = CGM_METRIC_ALONE.matcher(m).find();
            boolean cgmWithWord = glucoseWord && CGM_METRIC_WITH_WORD.matcher(m).find();
            boolean patterns = glucoseWord && REPEATED.matcher(m).find() && HIGH_LOW.matcher(m).find();
            if (glucoseWord || cgmAlone) {
                metrics.add(patterns ? Metric.GLUCOSE_PATTERNS : Metric.GLUCOSE_SUMMARY);
                mask(m, GLUCOSE_WORD);
                mask(m, CGM_METRIC_ALONE);
                // "average" etc. belong to the glucose metric here.
                mask(m, AGGREGATE);
            }
            if (mask(m, SLEEP)) {
                metrics.add(Metric.SLEEP);
                if (mask(m, DEEP)) stage = SleepStage.DEEP;
                else if (mask(m, REM)) stage = SleepStage.REM;
                else if (mask(m, LIGHT)) stage = SleepStage.LIGHT;
            }
            if (mask(m, HRV)) metrics.add(Metric.HRV);
            if (HEART.matcher(m).find()) {
                boolean resting = mask(m, RESTING);
                mask(m, HEART);
                metrics.add(resting ? Metric.RESTING_HEART_RATE : Metric.HEART_RATE);
            }
            if (mask(m, SPO2)) metrics.add(Metric.SPO2);
            if (mask(m, CALORIES)) metrics.add(mask(m, ACTIVE_ENERGY) ? Metric.ACTIVE_CALORIES : Metric.TOTAL_CALORIES);
            if (mask(m, DISTANCE)) {
                metrics.add(Metric.DISTANCE);
                mask(m, STEPS); // "how far did I walk"
            }
            if (mask(m, STEPS)) metrics.add(Metric.STEPS);
            if (mask(m, ACTIVITY)) metrics.add(Metric.ACTIVITY);
            if (metrics.isEmpty() && !education && (nightscout || carelink)) metrics.add(Metric.GLUCOSE_SUMMARY);
            Metric metric = metrics.isEmpty() ? null : metrics.get(0);
            boolean periodOnly = metric == null && !band && !lab && (period != null || unsupported || compare)
                    && PERIOD_FOLLOW_UP_WORDS.matcher(periodRemainder).matches();
            return new Signals(metric, stage, metrics.size() > 1, period, unsupported, compare, personal, education,
                    aggregate, band, googleHealth, lab, cgmSource, cgmAlone || cgmWithWord, followUpMarker, words,
                    periodOnly, source, nightscout && carelink);
        }

        private static Integer rollingNumber(StringBuilder rest) {
            Matcher matcher = ROLLING_NUMBER.matcher(rest);
            if (!matcher.find()) return null;
            String digits = matcher.group(1) != null ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            blank(rest, matcher.start(), matcher.end());
            return Integer.parseInt(digits);
        }

        private static boolean mask(StringBuilder text, Pattern pattern) {
            Matcher matcher = pattern.matcher(text);
            boolean found = false;
            List<int[]> spans = new ArrayList<>();
            while (matcher.find()) {
                found = true;
                spans.add(new int[] {matcher.start(), matcher.end()});
            }
            for (int[] span : spans) blank(text, span[0], span[1]);
            return found;
        }

        private static void blank(StringBuilder text, int start, int end) {
            for (int i = start; i < end; i++) text.setCharAt(i, ' ');
        }
    }
}
