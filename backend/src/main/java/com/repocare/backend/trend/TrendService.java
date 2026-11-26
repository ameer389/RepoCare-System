package com.repocare.backend.trend;

import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorDailyPoint;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.trend.dto.GetTrendsResponse;
import com.repocare.backend.trend.dto.TrendPointResponse;
import com.repocare.backend.trend.dto.TrendResponse;
import com.repocare.backend.trend.dto.TrendSummaryResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class TrendService {

    private static final String COMPLETED_STATUS = "COMPLETED";
    private static final String BIOMARKER_CATEGORY = "BIOMARKER";
    private static final String MEDICAL_REPORT_SOURCE = "MEDICAL_REPORT";

    private static final Comparator<BiomarkerPoint> POINT_ORDER = Comparator
            .comparing((BiomarkerPoint point) -> point.response().recordedDate())
            .thenComparing(point -> point.response().sourceId(), Comparator.nullsLast(String::compareTo))
            .thenComparing(point -> point.response().value(), Comparator.nullsLast(Double::compareTo))
            .thenComparing(point -> point.response().flag(), Comparator.nullsLast(String::compareTo));

    private static final String SENSOR_CATEGORY = "SENSOR";
    // Point sourceType values are fixed by shared/dto-specs/Trends/TrendPointResponse.md.
    private static final String SENSOR_READING_SOURCE = "SENSOR_READING";
    private static final String SENSOR_POINT_QUALITY = "VALID";
    private static final Map<String, String> SENSOR_TREND_NAMES = Map.of(
            "heartRate", "Heart Rate",
            "spo2", "Blood Oxygen (SpO2)",
            "bodyTemperature", "Wrist Temperature");

    private final MedicalReportReadRepository medicalReportReadRepository;
    private final SensorReadingService sensorReadingService;
    private final TrendDirectionCalculator directionCalculator;
    private final Clock clock;

    @Autowired
    public TrendService(
            MedicalReportReadRepository medicalReportReadRepository,
            SensorReadingService sensorReadingService,
            TrendDirectionCalculator directionCalculator
    ) {
        this(medicalReportReadRepository, sensorReadingService, directionCalculator, Clock.systemUTC());
    }

    TrendService(
            MedicalReportReadRepository medicalReportReadRepository,
            SensorReadingService sensorReadingService,
            TrendDirectionCalculator directionCalculator,
            Clock clock
    ) {
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.sensorReadingService = sensorReadingService;
        this.directionCalculator = directionCalculator;
        this.clock = clock;
    }

    public GetTrendsResponse getTrends(
            AuthenticatedFirebasePrincipal principal,
            String categoryValue,
            LocalDate from,
            LocalDate to,
            Integer limit
    ) {
        Objects.requireNonNull(principal, "principal must not be null");
        TrendCategory category = validate(categoryValue, from, to, limit);

        List<TrendResponse> biomarkerTrends = category == null || category == TrendCategory.BIOMARKER
                ? buildBiomarkerTrends(principal.uid(), from, to, limit)
                : List.of();

        List<TrendResponse> sensorTrends = category == null || category == TrendCategory.SENSOR
                ? buildSensorTrends(principal.uid(), from, to, limit)
                : List.of();

        // HEALTH_SCORE requires Trends to read the Health Summary score history; until then it stays null.
        return new GetTrendsResponse(biomarkerTrends, sensorTrends, null, Instant.now(clock));
    }

    /** One SENSOR trend per reading type, from the daily averages owned by Sensor Readings. */
    private List<TrendResponse> buildSensorTrends(String uid, LocalDate from, LocalDate to, Integer limit) {
        Map<String, List<SensorDailyPoint>> dailyPoints = sensorReadingService.getDailyAverages(uid, from, to);
        List<TrendResponse> trends = new ArrayList<>();
        for (String readingType : SensorReadingService.DAILY_READING_TYPES) {
            buildSensorTrend(readingType, dailyPoints.getOrDefault(readingType, List.of()), from, to, limit)
                    .ifPresent(trends::add);
        }
        return List.copyOf(trends);
    }

    private java.util.Optional<TrendResponse> buildSensorTrend(
            String readingType,
            List<SensorDailyPoint> dailyPoints,
            LocalDate from,
            LocalDate to,
            Integer limit
    ) {
        // Contract processing order: date filter, then the latest `limit` points, returned ascending.
        List<SensorDailyPoint> ordered = dailyPoints.stream()
                .filter(point -> isInRange(point.date(), from, to))
                .sorted(Comparator.comparing(SensorDailyPoint::date))
                .toList();
        List<SensorDailyPoint> selected = ordered;
        if (limit != null && ordered.size() > limit) {
            selected = ordered.subList(ordered.size() - limit, ordered.size());
        }
        if (selected.size() < 2) {
            return java.util.Optional.empty();
        }

        List<TrendPointResponse> points = selected.stream()
                .map(point -> new TrendPointResponse(
                        point.value(),
                        point.unit(),
                        point.date(),
                        SENSOR_READING_SOURCE,
                        null,
                        null,
                        SENSOR_POINT_QUALITY))
                .toList();
        // Two points always give UNKNOWN. Three or more use the generic mathematical fallback tolerance, with no
        // sensor-specific or clinical thresholds.
        TrendDirection direction = points.size() < 3
                ? TrendDirection.UNKNOWN
                : directionCalculator.calculate(points.stream().map(TrendPointResponse::value).toList());
        String name = SENSOR_TREND_NAMES.get(readingType);

        return java.util.Optional.of(new TrendResponse(
                "sensor:" + readingType,
                SENSOR_CATEGORY,
                name,
                readingType,
                points.get(0).unit(),
                direction.name(),
                points,
                createSensorSummary(name, points.size(), direction)));
    }

    private TrendSummaryResponse createSensorSummary(String name, int dayCount, TrendDirection direction) {
        String base = "Daily average from your device readings over " + dayCount + " days.";
        String movement = switch (direction) {
            case INCREASING -> " The daily averages went up over this period.";
            case DECREASING -> " The daily averages went down over this period.";
            case STABLE -> " The daily averages stayed about the same over this period.";
            case FLUCTUATING -> " The daily averages moved up and down over this period.";
            case UNKNOWN -> " More days of readings are needed to show a direction.";
        };
        return new TrendSummaryResponse(name + " trend", base + movement);
    }

    private TrendCategory validate(String categoryValue, LocalDate from, LocalDate to, Integer limit) {
        TrendCategory category = null;
        if (StringUtils.hasText(categoryValue)) {
            try {
                category = TrendCategory.valueOf(categoryValue);
            } catch (IllegalArgumentException exception) {
                throw new TrendValidationException("category", "Invalid trend category.");
            }
        } else if (categoryValue != null) {
            throw new TrendValidationException("category", "Invalid trend category.");
        }

        if (from != null && to != null && from.isAfter(to)) {
            throw new TrendValidationException("from", "From date must be on or before to date.");
        }
        if (limit != null && limit <= 0) {
            throw new TrendValidationException("limit", "Limit must be greater than zero.");
        }
        return category;
    }

    private List<TrendResponse> buildBiomarkerTrends(String uid, LocalDate from, LocalDate to, Integer limit) {
        Map<String, List<BiomarkerPoint>> pointsByCode = new TreeMap<>();
        for (MedicalReportDocument report : medicalReportReadRepository.findByUidOrderByUploadedAtDesc(uid)) {
            // TR-1: the same effective date as Health Summary, so a legacy report without reportDate is not left out.
            LocalDate sourceDate = RepoCareTime.reportEffectiveDate(report.reportDate(), report.uploadedAt());
            if (!COMPLETED_STATUS.equals(report.status()) || !isInRange(sourceDate, from, to)) {
                continue;
            }
            for (BiomarkerDocument biomarker : report.biomarkers()) {
                if (!isEligible(biomarker)) {
                    continue;
                }
                String code = biomarker.code().trim();
                TrendPointResponse point = new TrendPointResponse(
                        biomarker.value(),
                        biomarker.unit(),
                        sourceDate,
                        MEDICAL_REPORT_SOURCE,
                        report.reportId(),
                        biomarker.flag(),
                        null
                );
                pointsByCode.computeIfAbsent(code, ignored -> new ArrayList<>())
                        .add(new BiomarkerPoint(point, biomarker.displayName()));
            }
        }

        List<TrendResponse> trends = new ArrayList<>();
        pointsByCode.forEach((code, candidates) -> buildBiomarkerTrend(code, candidates, limit)
                .ifPresent(trends::add));
        return List.copyOf(trends);
    }

    private java.util.Optional<TrendResponse> buildBiomarkerTrend(
            String code,
            List<BiomarkerPoint> candidates,
            Integer limit
    ) {
        if (hasIncompatibleUnits(candidates)) {
            return java.util.Optional.empty();
        }

        List<BiomarkerPoint> ordered = candidates.stream().sorted(POINT_ORDER).toList();
        List<BiomarkerPoint> selected = ordered;
        if (limit != null && ordered.size() > limit) {
            selected = ordered.subList(ordered.size() - limit, ordered.size());
        }
        if (selected.size() < 2) {
            return java.util.Optional.empty();
        }

        List<TrendPointResponse> points = selected.stream().map(BiomarkerPoint::response).toList();
        String name = selected.stream()
                .map(BiomarkerPoint::displayName)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(code);
        TrendDirection direction = calculateDirection(code, points);
        TrendSummaryResponse summary = createSummary(name, points.size(), direction);

        return java.util.Optional.of(new TrendResponse(
                "biomarker:" + code,
                BIOMARKER_CATEGORY,
                name,
                code,
                points.get(0).unit(),
                direction.name(),
                points,
                summary
        ));
    }

    private TrendDirection calculateDirection(String code, List<TrendPointResponse> points) {
        Map<LocalDate, List<Double>> valuesByDate = new LinkedHashMap<>();
        for (TrendPointResponse point : points) {
            valuesByDate.computeIfAbsent(point.recordedDate(), ignored -> new ArrayList<>()).add(point.value());
        }

        List<Double> directionValues = new ArrayList<>();
        for (List<Double> sameDayValues : valuesByDate.values()) {
            Double first = sameDayValues.get(0);
            boolean identical = sameDayValues.stream().allMatch(value -> numericallyEqual(first, value));
            if (identical) {
                directionValues.add(first);
            }
        }
        double tolerancePercent = BiomarkerDirectionTolerancePolicy.effectiveTolerancePercent(code);
        return directionCalculator.calculate(directionValues, tolerancePercent);
    }

    private boolean numericallyEqual(Double left, Double right) {
        return Double.compare(left, right) == 0 || (left == 0.0d && right == 0.0d);
    }

    private TrendSummaryResponse createSummary(String name, int pointCount, TrendDirection direction) {
        String title = name + " history";
        String message = switch (direction) {
            case INCREASING -> name + " values increased across the available results.";
            case DECREASING -> name + " values decreased across the available results.";
            case STABLE -> name + " values remained relatively stable across the available results.";
            case FLUCTUATING -> name + " values moved up and down across the available results.";
            case UNKNOWN -> pointCount == 2
                    ? "Two " + name + " results are available. More usable dates are needed to determine a direction."
                    : name + " has multiple historical results, but there are not enough unambiguous dates to determine a direction.";
        };
        return new TrendSummaryResponse(title, message);
    }

    private boolean hasIncompatibleUnits(List<BiomarkerPoint> candidates) {
        return candidates.stream()
                .map(point -> normalizedUnit(point.response().unit()))
                .distinct()
                .limit(2)
                .count() > 1;
    }

    private String normalizedUnit(String unit) {
        return unit == null || unit.isBlank() ? "<missing>" : unit.trim().toLowerCase(Locale.ROOT);
    }

    private boolean isEligible(BiomarkerDocument biomarker) {
        return biomarker != null
                && StringUtils.hasText(biomarker.code())
                && biomarker.value() != null
                && Double.isFinite(biomarker.value())
                && biomarker.valueComparator() == ValueComparator.EQ;
    }

    private boolean isInRange(LocalDate date, LocalDate from, LocalDate to) {
        return date != null
                && (from == null || !date.isBefore(from))
                && (to == null || !date.isAfter(to));
    }

    private record BiomarkerPoint(TrendPointResponse response, String displayName) {
    }

    private enum TrendCategory {
        BIOMARKER,
        SENSOR,
        HEALTH_SCORE
    }
}
