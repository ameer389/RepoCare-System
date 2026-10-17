package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

/** Local-only personal grounding. No provider, serialization, or history dependency. */
public final class PersonalizedGroundingComposer {
    private static final Pattern RESULT_LOOKUP = Pattern.compile(
            "\\b(?:results?|values?|levels?|flags?|flagged|marked)\\b", Pattern.CASE_INSENSITIVE);
    // Closed vocabulary: stored display names/codes are matching inputs, never provider text.
    public enum SafeTopic {
        ALT("ALT"), AST("AST"), GLUCOSE("glucose"), CHOLESTEROL("cholesterol"),
        CREATININE("creatinine"), HEMOGLOBIN("hemoglobin"), HBA1C("HbA1c"),
        TOTAL_BILIRUBIN("Total Bilirubin"), DIRECT_BILIRUBIN("Direct Bilirubin"),
        INDIRECT_BILIRUBIN("Indirect Bilirubin"), BILIRUBIN("bilirubin"),
        HEART_RATE("heartRate"), SPO2("spo2"), STRESS_LEVEL("stressLevel"),
        REPORT("medical laboratory results"), SUMMARY("health summary information"),
        SENSOR("health sensor readings"), PROFILE("health profile information"),
        DEVICE("connected health device information"), ALERT("health alert information"),
        INSIGHT("medical report findings");

        private final String text;
        SafeTopic(String text) { this.text = text; }
        public String text() { return text; }
    }

    public record GroundingResult(String deterministicFacts, SafeTopic safeTopic,
            List<ContextReferenceDocument> references) {
        public GroundingResult { references = List.copyOf(references); }
    }

    public GroundingResult compose(String originalQuestion, String resolvedTopic,
            List<RetrievedPersonalContext> contexts) {
        var current = ChatBiomarkerLexicon.match(originalQuestion);
        var resolved = ChatBiomarkerLexicon.match(resolvedTopic);
        if (current.ambiguous() || resolved.ambiguous()) throw new com.repocare.backend.ai.retrieval.IntentClarificationRequiredException();
        return compose(originalQuestion, resolvedTopic, contexts, current.codes().isEmpty() ? resolved.codes() : current.codes());
    }

    public GroundingResult compose(String originalQuestion, String resolvedTopic,
            List<RetrievedPersonalContext> contexts, Set<String> requestedCodes) {
        if (requestedCodes == null || !ChatBiomarkerLexicon.codes().containsAll(requestedCodes) || requestedCodes.size() > 4) throw malformed();
        List<String> facts = new ArrayList<>();
        Map<ReferenceKey, ContextReferenceDocument> references = new LinkedHashMap<>();
        SafeTopic topic = canonical(resolvedTopic);
        SafeTopic matchedTopic = null;
        SafeTopic fallback = null;
        int longestMatch = 0;
        for (RetrievedPersonalContext context : contexts) {
            if (context.status() == PersonalContextStatus.UNSUPPORTED) continue;
            if (context.status() != PersonalContextStatus.AVAILABLE || context.contextType() == null) throw malformed();
            // Validate all nested elements, including those outside the selected bounded subset.
            List<String> current = new ArrayList<>();
            SafeTopic contextFallback;
            List<MedicalReportBiomarkerContext> biomarkers = List.of();
            switch (context.contextType()) {
                case "MEDICAL_REPORT" -> {
                    var report = require(context.payload(), MedicalReportContext.class);
                    biomarkers = typed(report.biomarkers(), MedicalReportBiomarkerContext.class);
                    contextFallback = SafeTopic.REPORT;
                }
                case "HEALTH_SUMMARY" -> {
                    var summary = require(context.payload(), HealthSummaryContext.class);
                    biomarkers = typed(summary.latestBiomarkers(), BiomarkerHighlightContext.class).stream()
                            .map(b -> new MedicalReportBiomarkerContext(b.code(), b.displayName(), b.value(),
                                    b.valueComparator(), b.unit(), null, null, b.flag())).toList();
                    typed(summary.activeAlerts(), HealthAlertContext.class);
                    typed(summary.connectedDevices(), DeviceSummaryContext.class);
                    field(current, "Stored health summary score", summary.healthScore());
                    field(current, "Stored health summary status", summary.overallStatus());
                    field(current, "Stored processed health summary", summary.latestSummary());
                    contextFallback = SafeTopic.SUMMARY;
                }
                case "PROFILE" -> {
                    var profile = require(context.payload(), HealthProfileContext.class);
                    field(current, "User-provided profile age", profile.age());
                    field(current, "User-provided profile gender", profile.gender());
                    field(current, "User-provided profile height (cm)", formatNumber(profile.heightCm()));
                    field(current, "User-provided profile weight (kg)", formatNumber(profile.weightKg()));
                    profileList(current, "conditions", profile.chronicConditions());
                    profileList(current, "health goals", profile.healthGoals());
                    profileList(current, "allergies", profile.allergies());
                    profileList(current, "medications", profile.medications());
                    contextFallback = SafeTopic.PROFILE;
                }
                case "SENSOR_READING" -> {
                    var sensors = require(context.payload(), SensorReadingsContext.class);
                    for (var reading : typed(sensors.readings(), SensorReadingContext.class)) {
                        if (!"VALID".equals(reading.quality()) || reading.value() == null
                                || !Double.isFinite(reading.value())) continue;
                        field(current, "RepoCare recorded sensor " + label(reading.readingType()),
                                formatNumber(reading.value()) + unit(reading.unit()));
                        SafeTopic candidate = canonical(reading.readingType());
                        if (candidate != null && matches(originalQuestion, reading.readingType())
                                && reading.readingType().length() > longestMatch) {
                            matchedTopic = candidate;
                            longestMatch = reading.readingType().length();
                        }
                    }
                    contextFallback = SafeTopic.SENSOR;
                }
                case "DEVICE" -> {
                    List<DeviceContext> devices = context.payload() instanceof DevicesContext group
                            ? typed(group.devices(), DeviceContext.class)
                            : List.of(require(context.payload(), DeviceContext.class));
                    for (var device : devices.stream().limit(3).toList()) {
                        field(current, "Stored connected device name", device.deviceName());
                        field(current, "Stored connected device status", device.status());
                    }
                    contextFallback = SafeTopic.DEVICE;
                }
                case "HEALTH_ALERT" -> {
                    List<HealthAlertContext> alerts = context.payload() instanceof List<?> group
                            ? typed(group, HealthAlertContext.class)
                            : List.of(require(context.payload(), HealthAlertContext.class));
                    for (var alert : alerts.stream().limit(3).toList()) {
                        field(current, "Stored health alert title", alert.title());
                        field(current, "Stored health alert message", alert.message());
                        field(current, "Stored health alert severity", alert.severity());
                    }
                    contextFallback = SafeTopic.ALERT;
                }
                case "REPORT_INSIGHT" -> {
                    var insight = require(context.payload(), ReportInsightContext.class);
                    var findings = typed(insight.abnormalFindings(), AbnormalFindingContext.class);
                    current.add("Stored/processed report insight; not a primary measurement.");
                    field(current, "Stored processed insight summary", insight.summary());
                    for (var finding : findings.stream().limit(3).toList())
                        field(current, "Stored processed finding", finding.message());
                    contextFallback = SafeTopic.INSIGHT;
                }
                default -> throw malformed();
            }
            if (!requestedCodes.isEmpty() && ("MEDICAL_REPORT".equals(context.contextType())
                    || "HEALTH_SUMMARY".equals(context.contextType()))) {
                for (String code : requestedCodes) {
                    var selected = biomarkers.stream().filter(b -> code.equals(ChatBiomarkerLexicon.storedCode(b.code())))
                            .findFirst().orElse(null);
                    if (selected == null || ChatBiomarkerLexicon.unsupportedStoredSpecimen(originalQuestion)) {
                        current.add("The requested biomarker could not be matched in this report. (" + code + ")");
                    } else {
                        biomarker(current, selected);
                        SafeTopic candidate = canonical(selected.displayName());
                        if (candidate == null) candidate = canonical(selected.code());
                        if (candidate != null && code.length() > longestMatch) { matchedTopic = candidate; longestMatch = code.length(); }
                    }
                }
            } else if (!biomarkers.isEmpty() && (resolvedTopic != null || RESULT_LOOKUP.matcher(originalQuestion).find())) {
                current.add("The requested biomarker could not be matched in this report.");
            } else {
                biomarkers.stream().limit(3).forEach(b -> biomarker(current, b));
            }
            if (current.isEmpty()) current.add("No stored facts available in this " + contextFallback.text() + " context.");
            if (fallback == null) fallback = contextFallback;
            ReferenceKey key = new ReferenceKey(context.contextType(), context.contextId());
            if (!references.containsKey(key)) {
                // Select complete facts; never cut stored text or a numeric value to fit.
                // Four requested measurements may each need result, comparator-unit, reference and flag lines.
                int factLimit = !requestedCodes.isEmpty() && ("MEDICAL_REPORT".equals(context.contextType())
                        || "HEALTH_SUMMARY".equals(context.contextType())) ? 16 : 12;
                List<String> selectedFacts = current.stream().limit(factLimit).toList();
                int before = facts.size();
                for (String fact : selectedFacts) {
                    if (String.join("\n", facts).length() + fact.length() + 1 <= 3000) facts.add(fact);
                }
                if (facts.size() > before) references.put(key,
                        new ContextReferenceDocument(context.contextType(), context.contextId(), context.label()));
            }
        }
        if (fallback == null) throw malformed();
        if (facts.isEmpty()) facts.add("Stored personal facts could not be displayed within the response limit.");
        return new GroundingResult("RepoCare stored facts (selected):\n" + String.join("\n", facts),
                topic != null ? topic : matchedTopic != null ? matchedTopic : fallback,
                List.copyOf(references.values()));
    }

    private void biomarker(List<String> facts, MedicalReportBiomarkerContext b) {
        // Keep a result, its range, and its flag together when selecting the size-bounded subset.
        List<String> result = new ArrayList<>();
        String name = label(b.displayName() == null ? b.code() : b.displayName());
        if (b.value() == null) {
            facts.add("RepoCare recorded " + name + ": no stored value available.");
            return;
        }
        String operator = b.valueComparator() == null ? null : switch (b.valueComparator()) {
            case "EQ" -> "";
            case "LT" -> "< ";
            case "LTE" -> "\u2264 ";
            case "GT" -> "> ";
            case "GTE" -> "\u2265 ";
            default -> null;
        };
        if (operator == null) {
            // Pre-integration DTOs cannot distinguish a threshold from an exact result.
            // Keep the numeric fact in context, but withhold its ambiguous number from grounding.
            result.add("RepoCare recorded " + name + ": a numeric value is stored, but its comparator is missing"
                    + " or unsupported; exact or bounded result meaning is unavailable.");
            field(result, "Stored result unit", b.unit());
        } else {
            result.add("RepoCare recorded " + name + ": " + operator + formatNumber(b.value()) + unit(b.unit()) + ".");
        }
        boolean legacyReference = b.referenceRule() == null;
        if ((legacyReference || "RANGE".equals(b.referenceRule()))
                && b.referenceMin() != null && b.referenceMax() != null
                && Double.isFinite(b.referenceMin()) && Double.isFinite(b.referenceMax())
                && b.referenceMin() < b.referenceMax()) {
            result.add("The stored reference range in this report is " + formatNumber(b.referenceMin()) + "–"
                    + formatNumber(b.referenceMax()) + unit(b.unit()) + ".");
        } else if (legacyReference) {
            field(result, "Stored reference minimum" + unit(b.unit()), formatNumber(b.referenceMin()));
            field(result, "Stored reference maximum" + unit(b.unit()), formatNumber(b.referenceMax()));
        } else {
            String referenceOperator = switch (b.referenceRule()) {
                case "LT" -> "< ";
                case "LTE" -> "\u2264 ";
                case "GT" -> "> ";
                case "GTE" -> "\u2265 ";
                default -> null;
            };
            Double boundary = switch (b.referenceRule()) {
                case "LT", "LTE" -> b.referenceMin() == null ? b.referenceMax() : null;
                case "GT", "GTE" -> b.referenceMax() == null ? b.referenceMin() : null;
                default -> null;
            };
            if (referenceOperator != null && boundary != null && Double.isFinite(boundary)) {
                result.add("The stored reference threshold in this report is " + referenceOperator
                        + formatNumber(boundary) + unit(b.unit()) + ".");
            }
        }
        if (b.flag() != null) result.add("The report flags this result as " + b.flag() + ".");
        facts.add(String.join("\n", result));
    }

    private static SafeTopic canonical(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.replace('_', ' ').strip();
        return Arrays.stream(SafeTopic.values()).filter(t -> t.text().equalsIgnoreCase(normalized)).findFirst().orElse(null);
    }

    private static int matchLength(String query, String value) { return matches(query, value) ? value.length() : 0; }
    private static boolean matches(String query, String value) {
        return query != null && value != null && !value.isBlank()
                && Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(value) + "(?![\\p{L}\\p{N}])",
                        Pattern.CASE_INSENSITIVE).matcher(query).find();
    }
    private static String label(String value) { return value == null ? "unspecified" : value; }
    private static String unit(String unit) { return unit == null || unit.isBlank() ? "" : " " + unit; }
    private static String formatNumber(Double value) {
        if (value == null) return null;
        if (!Double.isFinite(value)) return value.toString();
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
    private static void field(List<String> facts, String label, Object value) {
        if (value != null) {
            String text = value.toString();
            String ending = text.stripTrailing();
            boolean punctuated = ending.endsWith(".") || ending.endsWith("?") || ending.endsWith("!");
            facts.add(label + ": " + text + (punctuated ? "" : "."));
        }
    }
    private static void profileList(List<String> facts, String label, List<?> values) {
        for (String value : typed(values, String.class).stream().limit(3).toList())
            field(facts, "User-provided profile " + label, value);
    }
    private static <T> List<T> typed(List<?> values, Class<T> type) {
        if (values == null) return List.of();
        return values.stream().map(value -> require(value, type)).toList();
    }
    private static <T> T require(Object value, Class<T> type) {
        if (!type.isInstance(value)) throw malformed();
        return type.cast(value);
    }
    private static AiProviderException malformed() {
        return new AiProviderException(AiProviderException.Reason.INVALID_REQUEST, "Unable to prepare response context.");
    }
    private record ReferenceKey(String type, String id) { }
}
