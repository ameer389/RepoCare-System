package com.repocare.backend.sensor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingSubmissionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.dto.SubmitSensorReadingRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class SensorReadingServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final SensorReadingReadRepository repository = mock(SensorReadingReadRepository.class);
    private final DeviceReadRepository deviceReadRepository = mock(DeviceReadRepository.class);
    private final SensorReadingSubmissionRepository submissionRepository = mock(SensorReadingSubmissionRepository.class);
    private final SensorReadingService service = new SensorReadingService(
            repository, deviceReadRepository, submissionRepository, CLOCK);

    @Test
    void getReadingsPassesUidFiltersAndDefaultLimit() {
        Instant from = Instant.parse("2026-07-04T00:00:00Z");
        Instant to = Instant.parse("2026-07-05T00:00:00Z");
        when(repository.findByUid("uid-123", "dev-1", "spo2", from, to, 50))
                .thenReturn(List.of(reading("r-1", "dev-1", "spo2", "2026-07-04T12:00:00Z")));

        var response = service.getReadings(PRINCIPAL, "dev-1", "spo2", from, to, null);

        assertThat(response.readings()).hasSize(1);
        assertThat(response.readings().get(0).deviceName()).isEqualTo("Oximeter Sensor");
        verify(repository).findByUid("uid-123", "dev-1", "spo2", from, to, 50);
    }

    @Test
    void getLatestReadingsReturnsLatestPerDeviceAndReadingTypeFromSortedCandidates() {
        when(repository.findLatestCandidatesByUid("uid-123", null, null, 200))
                .thenReturn(List.of(
                        reading("new-spo2", "dev-1", "spo2", "2026-07-04T12:00:00Z"),
                        reading("old-spo2", "dev-1", "spo2", "2026-07-04T11:00:00Z"),
                        reading("heart", "dev-2", "heartRate", "2026-07-04T12:00:00Z")));

        var response = service.getLatestReadings(PRINCIPAL, null, null);

        assertThat(response.latestReadings()).extracting("readingId").containsExactly("new-spo2", "heart");
        verify(repository).findLatestCandidatesByUid("uid-123", null, null, 200);
    }

    @Test
    void getReadingsRejectsUnsupportedReadingTypeAndLimit() {
        assertThatThrownBy(() -> service.getReadings(PRINCIPAL, null, "temperature", null, null, null))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Reading type is not supported.");

        assertThatThrownBy(() -> service.getReadings(PRINCIPAL, null, null, null, null, 0))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Limit must be between 1 and 200.");
    }

    @Test
    void submitStoresBackendOwnedReadingAndMarksDeviceSynced() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "Heart Rate Sensor")));

        var response = submitted(PRINCIPAL, submit("dev-2", "heartRate", 78.0, "bpm", NOW, "FLUTTER_BLE"));

        ArgumentCaptor<SensorReadingDocument> captor = ArgumentCaptor.forClass(SensorReadingDocument.class);
        // One call carries both the reading and the device sync, so they are committed atomically.
        verify(submissionRepository).saveReadingAndMarkDeviceSynced(captor.capture(), eq("dev-2"), eq(NOW));
        SensorReadingDocument stored = captor.getValue();
        assertThat(stored.readingId()).startsWith("reading_");
        assertThat(stored.firestoreDocumentId()).isEqualTo(stored.readingId());
        assertThat(stored.uid()).isEqualTo("uid-123");
        assertThat(stored.deviceId()).isEqualTo("dev-2");
        assertThat(stored.deviceName()).isEqualTo("Heart Rate Sensor");
        assertThat(stored.readingType()).isEqualTo("heartRate");
        assertThat(stored.value()).isEqualTo(78.0);
        assertThat(stored.unit()).isEqualTo("bpm");
        assertThat(stored.quality()).isEqualTo("VALID");
        assertThat(stored.source()).isEqualTo("FLUTTER_BLE");
        assertThat(stored.recordedAt()).isEqualTo(NOW);
        assertThat(stored.receivedAt()).isEqualTo(NOW);
        assertThat(stored.syncBatchId()).isNull();

        assertThat(response.readingId()).isEqualTo(stored.readingId());
        assertThat(response.quality()).isEqualTo("VALID");
    }

    @Test
    void submitMarksTheOwnedDeviceByItsFirestoreDocumentIdNotItsDeviceIdField() {
        DeviceDocument legacyDevice = new DeviceDocument(
                "firestore-doc-7", "uid-123", "dev-2", "Heart Rate Sensor", "HEART_RATE_SENSOR", "FLUTTER_BLE",
                null, "CONNECTED", null, null, NOW, NOW);
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2")).thenReturn(Optional.of(legacyDevice));

        var response = submitted(PRINCIPAL, submit("dev-2", "heartRate", 78.0, "bpm", NOW, "FLUTTER_BLE"));

        verify(submissionRepository).saveReadingAndMarkDeviceSynced(any(SensorReadingDocument.class),
                eq("firestore-doc-7"), eq(NOW));
        assertThat(response.deviceId()).isEqualTo("dev-2");
    }

    @Test
    void submitFailsWithoutReturningAReadingWhenTheAtomicSaveFails() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "Heart Rate Sensor")));
        doThrow(new FirestorePersistenceException("Failed to save sensor reading."))
                .when(submissionRepository).saveReadingAndMarkDeviceSynced(any(), any(), any());

        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-2", "heartRate", 78.0, "bpm", NOW, "FLUTTER_BLE")))
                .isInstanceOf(FirestorePersistenceException.class);
    }

    @Test
    void getReadingsAndLatestAcceptBodyTemperatureFilter() {
        when(repository.findByUid("uid-123", null, "bodyTemperature", null, null, 50))
                .thenReturn(List.of(reading("temp-1", "dev-1", "bodyTemperature", "2026-07-04T12:00:00Z")));

        var history = service.getReadings(PRINCIPAL, null, "bodyTemperature", null, null, null);
        service.getLatestReadings(PRINCIPAL, null, "bodyTemperature");

        assertThat(history.readings()).extracting("readingId").containsExactly("temp-1");
        verify(repository).findByUid("uid-123", null, "bodyTemperature", null, null, 50);
        verify(repository).findLatestCandidatesByUid("uid-123", null, "bodyTemperature", 200);
    }

    @Test
    void submitAcceptsBodyTemperatureWithCelsiusUnit() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-1"))
                .thenReturn(Optional.of(device("dev-1", "RepoCare Band")));

        var response = submitted(PRINCIPAL,
                submit("dev-1", "bodyTemperature", 36.5, "celsius", NOW, "MANUAL_TEST"));

        assertThat(response.readingType()).isEqualTo("bodyTemperature");
        assertThat(response.unit()).isEqualTo("celsius");
        assertThat(response.quality()).isEqualTo("VALID");
        assertThat(response.source()).isEqualTo("MANUAL_TEST");
    }

    @ParameterizedTest
    @CsvSource({
            "heartRate, bpm, 25, VALID",
            "heartRate, bpm, 24.9, SUSPECT",
            "heartRate, bpm, 250, VALID",
            "heartRate, bpm, 250.1, SUSPECT",
            "spo2, percent, 70, VALID",
            "spo2, percent, 69.9, SUSPECT",
            "spo2, percent, 100, VALID",
            "spo2, percent, 100.1, SUSPECT",
            "bodyTemperature, celsius, 30, VALID",
            "bodyTemperature, celsius, 29.9, SUSPECT",
            "bodyTemperature, celsius, 43, VALID",
            "bodyTemperature, celsius, 43.1, SUSPECT",
            "stressLevel, score, 50, UNKNOWN",
            "glucose, mg/dL, 112, UNKNOWN"
    })
    void submitAssignsBackendQualityFromThresholds(String readingType, String unit, double value, String quality) {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-1"))
                .thenReturn(Optional.of(device("dev-1", "RepoCare Band")));

        var response = submitted(PRINCIPAL,
                submit("dev-1", readingType, value, unit, NOW, "FLUTTER_BLE"));

        assertThat(response.quality()).isEqualTo(quality);
    }

    @ParameterizedTest
    @CsvSource({"RASPBERRY_PI_GATEWAY", "EXTERNAL_API", "UNKNOWN", "flutter_ble"})
    void submitRejectsSourcesOutsideFlutterBleAndManualTest(String source) {
        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-1", "heartRate", 78.0, "bpm", NOW, source)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("source"));

        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @Test
    void submitRejectsUnsupportedReadingType() {
        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-1", "temperature", 36.5, "celsius", NOW, "FLUTTER_BLE")))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Reading type is not supported.");

        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @ParameterizedTest
    @CsvSource({
            "heartRate, percent",
            "heartRate, BPM",
            "spo2, bpm",
            "bodyTemperature, fahrenheit",
            "stressLevel, percent",
            "glucose, mmol/L"
    })
    void submitRejectsUnitThatIsNotTheNormalizedUnit(String readingType, String unit) {
        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-1", readingType, 50.0, unit, NOW, "FLUTTER_BLE")))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("unit"));

        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @ParameterizedTest
    @CsvSource({"0.0", "-1.0", "NaN", "Infinity", "-Infinity"})
    void submitRejectsValueThatIsNotFinitePositive(double value) {
        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-1", "heartRate", value, "bpm", NOW, "FLUTTER_BLE")))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("value"));

        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @Test
    void submitRejectsRecordedAtMoreThanFiveMinutesInTheFuture() {
        Instant tooFarAhead = NOW.plus(Duration.ofMinutes(5)).plusSeconds(1);

        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-1", "heartRate", 78.0, "bpm", tooFarAhead, "FLUTTER_BLE")))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("recordedAt"));

        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @Test
    void submitAcceptsRecordedAtExactlyFiveMinutesInTheFuture() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-1"))
                .thenReturn(Optional.of(device("dev-1", "RepoCare Band")));

        service.submitReading(PRINCIPAL,
                submit("dev-1", "heartRate", 78.0, "bpm", NOW.plus(Duration.ofMinutes(5)), "FLUTTER_BLE"));

        verify(submissionRepository).saveReadingAndMarkDeviceSynced(any(SensorReadingDocument.class), eq("dev-1"), eq(NOW));
    }

    @Test
    void submitRejectsRecordedAtOlderThanSevenDays() {
        Instant tooOld = NOW.minus(Duration.ofDays(7)).minusSeconds(1);

        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-1", "heartRate", 78.0, "bpm", tooOld, "FLUTTER_BLE")))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("recordedAt"));

        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @Test
    void submitAcceptsRecordedAtExactlySevenDaysOld() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-1"))
                .thenReturn(Optional.of(device("dev-1", "RepoCare Band")));

        service.submitReading(PRINCIPAL,
                submit("dev-1", "heartRate", 78.0, "bpm", NOW.minus(Duration.ofDays(7)), "FLUTTER_BLE"));

        verify(submissionRepository).saveReadingAndMarkDeviceSynced(any(SensorReadingDocument.class), eq("dev-1"), eq(NOW));
    }

    @Test
    void submitReturnsNotFoundForDeviceNotOwnedByAuthenticatedUid() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-other-user")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                submit("dev-other-user", "heartRate", 78.0, "bpm", NOW, "FLUTTER_BLE")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Device not found.");

        verify(submissionRepository, never()).saveReadingAndMarkDeviceSynced(any(), any(), any());
    }

    @Test
    void getReadingsRejectsFromAfterToWithTheFromField() {
        Instant from = Instant.parse("2026-07-05T00:00:00Z");
        Instant to = Instant.parse("2026-07-04T00:00:00Z");

        assertThatThrownBy(() -> service.getReadings(PRINCIPAL, null, null, from, to, null))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("From must be on or before to.")
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("from"));
        verifyNoInteractions(repository);
    }

    @Test
    void getReadingsAcceptsEqualFromAndTo() {
        Instant at = Instant.parse("2026-07-05T00:00:00Z");

        service.getReadings(PRINCIPAL, null, null, at, at, null);

        verify(repository).findByUid("uid-123", null, null, at, at, 50);
    }

    // ---- SD-1: clientReadingId -------------------------------------------------------------------------------------

    @Test
    void firstSubmitWithClientReadingIdIsCreatedUnderADeterministicIdInOneTransaction() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "RepoCare Band")));
        when(submissionRepository.createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any()))
                .thenReturn(Optional.empty());

        SensorReadingSubmission submission = service.submitReading(PRINCIPAL, keyed("heartRate", "bpm", 78.0, KEY));

        assertThat(submission.created()).isTrue();
        String expectedId = SensorReadingService.clientKeyedReadingId("uid-123", "heartRate", KEY);
        assertThat(expectedId).matches("reading_[0-9a-f]{64}").doesNotContain(KEY).doesNotContain("uid-123");
        assertThat(submission.reading().readingId()).isEqualTo(expectedId);
        ArgumentCaptor<SensorReadingDocument> captor = ArgumentCaptor.forClass(SensorReadingDocument.class);
        verify(submissionRepository).createReadingIfAbsentAndMarkDeviceSynced(captor.capture(), eq("dev-2"), eq(NOW));
        assertThat(captor.getValue().firestoreDocumentId()).isEqualTo(expectedId);
        assertThat(captor.getValue().readingId()).isEqualTo(expectedId);
        verify(submissionRepository, never()).saveReadingAndMarkDeviceSynced(any(), any(), any());
    }

    @Test
    void repeatWithTheSameClientReadingIdReturnsTheStoredReadingUnchangedAndNotCreated() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "RepoCare Band")));
        String id = SensorReadingService.clientKeyedReadingId("uid-123", "heartRate", KEY);
        Instant firstReceived = NOW.minusSeconds(40);
        SensorReadingDocument stored = new SensorReadingDocument(id, "uid-123", id, "dev-2", "RepoCare Band",
                "heartRate", 78.0, "bpm", "VALID", "FLUTTER_BLE", NOW.minusSeconds(60), firstReceived, null);
        when(submissionRepository.createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any()))
                .thenReturn(Optional.of(stored));

        // The resend carries a different value: the stored reading wins.
        SensorReadingSubmission repeat = service.submitReading(PRINCIPAL, keyed("heartRate", "bpm", 79.0, KEY));

        assertThat(repeat.created()).isFalse();
        assertThat(repeat.reading().readingId()).isEqualTo(id);
        assertThat(repeat.reading().value()).isEqualTo(78.0);
        assertThat(repeat.reading().receivedAt()).isEqualTo(firstReceived);
    }

    @Test
    void sameClientReadingIdForAnotherUserOrAnotherReadingTypeIsASeparateReading() {
        String mine = SensorReadingService.clientKeyedReadingId("uid-123", "heartRate", KEY);

        assertThat(SensorReadingService.clientKeyedReadingId("uid-456", "heartRate", KEY)).isNotEqualTo(mine);
        assertThat(SensorReadingService.clientKeyedReadingId("uid-123", "spo2", KEY)).isNotEqualTo(mine);
        assertThat(SensorReadingService.clientKeyedReadingId("uid-123", "heartRate", KEY)).isEqualTo(mine);
    }

    @Test
    void anotherUsersSubmissionWithTheSameClientReadingIdUsesItsOwnDocumentAndIsCreated() {
        AuthenticatedFirebasePrincipal other =
                new AuthenticatedFirebasePrincipal("uid-456", "other@example.com", "Other", true);
        when(deviceReadRepository.findByUidAndDeviceId("uid-456", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "RepoCare Band")));
        when(submissionRepository.createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any()))
                .thenReturn(Optional.empty());

        SensorReadingSubmission submission = service.submitReading(other, keyed("heartRate", "bpm", 78.0, KEY));

        assertThat(submission.created()).isTrue();
        assertThat(submission.reading().readingId())
                .isEqualTo(SensorReadingService.clientKeyedReadingId("uid-456", "heartRate", KEY))
                .isNotEqualTo(SensorReadingService.clientKeyedReadingId("uid-123", "heartRate", KEY));
    }

    @Test
    void aStoredReadingOfAnotherUserIsNeverReturned() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "RepoCare Band")));
        String id = SensorReadingService.clientKeyedReadingId("uid-123", "heartRate", KEY);
        when(submissionRepository.createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any()))
                .thenReturn(Optional.of(new SensorReadingDocument(id, "uid-456", id, "dev-9", "Other Band",
                        "heartRate", 99.0, "bpm", "VALID", "FLUTTER_BLE", NOW, NOW, null)));

        assertThatThrownBy(() -> service.submitReading(PRINCIPAL, keyed("heartRate", "bpm", 78.0, KEY)))
                .isInstanceOf(FirestorePersistenceException.class);
    }

    @Test
    void withoutClientReadingIdEverySubmitIsANewRandomReading() {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "RepoCare Band")));

        SensorReadingSubmission first = service.submitReading(PRINCIPAL,
                submit("dev-2", "heartRate", 78.0, "bpm", NOW, "FLUTTER_BLE"));
        SensorReadingSubmission second = service.submitReading(PRINCIPAL,
                submit("dev-2", "heartRate", 78.0, "bpm", NOW, "FLUTTER_BLE"));

        assertThat(first.created()).isTrue();
        assertThat(second.created()).isTrue();
        assertThat(first.reading().readingId()).isNotEqualTo(second.reading().readingId());
        verify(submissionRepository, never()).createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", " ", "-starts-with-dash", "has space",
            "slash/inside", "emoji\u2764", "line\nbreak",
            "a1234567890123456789012345678901234567890123456789012345678901234"})
    void malformedClientReadingIdIsRejectedWithItsFieldBeforeAnyRead(String clientReadingId) {
        assertThatThrownBy(() -> service.submitReading(PRINCIPAL,
                keyed("heartRate", "bpm", 78.0, clientReadingId)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("clientReadingId"));
        verifyNoInteractions(deviceReadRepository, submissionRepository);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"A1B2C3D4E5F60718-1A2B3C4D-5",
            "A1B2C3D4E5F60718-00000000-65535", "manual.test_1:2",
            "a123456789012345678901234567890123456789012345678901234567890123"})
    void wellFormedClientReadingIdsAreAccepted(String clientReadingId) {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(device("dev-2", "RepoCare Band")));
        when(submissionRepository.createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any()))
                .thenReturn(Optional.empty());

        assertThat(service.submitReading(PRINCIPAL, keyed("heartRate", "bpm", 78.0, clientReadingId)).created())
                .isTrue();
    }

    @Test
    void dailyAveragesDefaultToTheLast30RiyadhDaysAndReadOnlyTheThreeTrendTypes() {
        // NOW is 13:00 on 2026-11-22 in Riyadh, so the window is 2026-10-24..2026-11-22 Riyadh time.
        Instant windowStart = Instant.parse("2026-10-23T21:00:00Z");
        Instant windowEnd = Instant.parse("2026-11-22T21:00:00Z").minusNanos(1);

        Map<String, List<SensorDailyPoint>> result = service.getDailyAverages("uid-123", null, null);

        assertThat(result).containsOnlyKeys("heartRate", "spo2", "bodyTemperature");
        assertThat(result.keySet()).containsExactly("heartRate", "spo2", "bodyTemperature");
        for (String readingType : List.of("heartRate", "spo2", "bodyTemperature")) {
            verify(repository).findByUid("uid-123", null, readingType, windowStart, windowEnd, 2000);
        }
        verify(repository, never()).findByUid(any(), any(), eq("stressLevel"), any(), any(), anyInt());
        verify(repository, never()).findByUid(any(), any(), eq("glucose"), any(), any(), anyInt());
    }

    @Test
    void dailyAveragesUseInclusiveRiyadhDayBoundsForAnExplicitWindow() {
        service.getDailyAverages("uid-123", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3));

        verify(repository).findByUid("uid-123", null, "heartRate",
                Instant.parse("2026-06-30T21:00:00Z"), Instant.parse("2026-07-03T21:00:00Z").minusNanos(1), 2000);
    }

    @Test
    void dailyAveragesWithOnlyToUseThe30DaysEndingOnTo() {
        service.getDailyAverages("uid-123", null, LocalDate.of(2026, 7, 30));

        verify(repository).findByUid("uid-123", null, "spo2",
                Instant.parse("2026-06-30T21:00:00Z"), Instant.parse("2026-07-30T21:00:00Z").minusNanos(1), 2000);
    }

    @Test
    void dailyAveragesWithFromAfterTodayAndNoToReadNothing() {
        Map<String, List<SensorDailyPoint>> result =
                service.getDailyAverages("uid-123", LocalDate.of(2026, 12, 1), null);

        assertThat(result.values()).allMatch(List::isEmpty);
        verifyNoInteractions(repository);
    }

    @Test
    void dailyAveragesAggregateValidReadingsAndDropTheOldestDayWhenTheReadCapIsHit() {
        List<SensorReadingDocument> capped = new java.util.ArrayList<>();
        for (int index = 0; index < 1000; index++) {
            capped.add(sensorReading("heartRate", 70.0, "2026-11-21T09:00:00Z"));
            capped.add(sensorReading("heartRate", 60.0, "2026-11-20T09:00:00Z"));
        }
        when(repository.findByUid(eq("uid-123"), any(), eq("heartRate"), any(), any(), eq(2000))).thenReturn(capped);
        when(repository.findByUid(eq("uid-123"), any(), eq("spo2"), any(), any(), eq(2000))).thenReturn(List.of(
                sensorReading("spo2", 96.0, "2026-11-20T09:00:00Z"),
                sensorReading("spo2", 98.0, "2026-11-21T09:00:00Z"),
                sensorReading("spo2", 97.0, "2026-11-21T10:00:00Z")));

        Map<String, List<SensorDailyPoint>> result = service.getDailyAverages("uid-123", null, null);

        // heartRate hit the 2000 cap, so 2026-11-20 may be partial and is dropped.
        assertThat(result.get("heartRate")).containsExactly(
                new SensorDailyPoint("heartRate", LocalDate.of(2026, 11, 21), 70.0, "bpm", 1000));
        assertThat(result.get("spo2")).containsExactly(
                new SensorDailyPoint("spo2", LocalDate.of(2026, 11, 20), 96.0, "percent", 1),
                new SensorDailyPoint("spo2", LocalDate.of(2026, 11, 21), 97.5, "percent", 2));
        assertThat(result.get("bodyTemperature")).isEmpty();
    }

    private SensorReadingDocument sensorReading(String readingType, double value, String recordedAt) {
        String unit = Map.of("heartRate", "bpm", "spo2", "percent", "bodyTemperature", "celsius").get(readingType);
        Instant at = Instant.parse(recordedAt);
        return new SensorReadingDocument("r", "uid-123", "r", "dev-1", "RepoCare Band", readingType, value, unit,
                "VALID", "FLUTTER_BLE", at, at, null);
    }

    private static final String KEY = "A1B2C3D4E5F60718-1A2B3C4D-5";

    private SubmitSensorReadingRequest keyed(String readingType, String unit, double value, String clientReadingId) {
        return new SubmitSensorReadingRequest("dev-2", readingType, value, unit, NOW.minusSeconds(60), "FLUTTER_BLE",
                clientReadingId);
    }

    private com.repocare.backend.sensor.dto.SensorReadingResponse submitted(AuthenticatedFirebasePrincipal principal,
            SubmitSensorReadingRequest request) {
        SensorReadingSubmission submission = service.submitReading(principal, request);
        assertThat(submission.created()).isTrue();
        return submission.reading();
    }

    private SubmitSensorReadingRequest submit(
            String deviceId,
            String readingType,
            double value,
            String unit,
            Instant recordedAt,
            String source
    ) {
        return new SubmitSensorReadingRequest(deviceId, readingType, value, unit, recordedAt, source);
    }

    private DeviceDocument device(String deviceId, String deviceName) {
        return new DeviceDocument(
                deviceId,
                "uid-123",
                deviceId,
                deviceName,
                "REPOCARE_BAND",
                "FLUTTER_BLE",
                null,
                "CONNECTED",
                null,
                null,
                NOW,
                NOW);
    }

    private SensorReadingDocument reading(String readingId, String deviceId, String readingType, String recordedAt) {
        return new SensorReadingDocument(
                readingId,
                "uid-123",
                readingId,
                deviceId,
                "Oximeter Sensor",
                readingType,
                97.0,
                "percent",
                "VALID",
                "RASPBERRY_PI_GATEWAY",
                Instant.parse(recordedAt),
                Instant.parse("2026-07-04T12:00:05Z"),
                "batch-1");
    }
}
