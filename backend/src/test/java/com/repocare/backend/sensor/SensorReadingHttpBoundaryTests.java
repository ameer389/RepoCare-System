package com.repocare.backend.sensor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingSubmissionRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SensorReadingHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean(name = "aiChatProvider")
    private AiProvider aiProvider;

    @MockitoBean
    private RetrievalManager retrievalManager;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private Firestore firestore;

    @MockitoBean
    private ReportFileStorage reportFileStorage;

    @MockitoBean
    private DeviceReadRepository deviceReadRepository;

    @MockitoBean
    private SensorReadingReadRepository sensorReadingReadRepository;

    @MockitoBean
    private SensorReadingSubmissionRepository sensorReadingSubmissionRepository;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-2"))
                .thenReturn(Optional.of(band("dev-2")));
    }

    @Test
    void authenticatedSubmitReturnsCreatedReadingShape() throws Exception {
        String recordedAt = Instant.now().minusSeconds(60).toString();

        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceId\":\"dev-2\",\"readingType\":\"heartRate\",\"value\":78,"
                                + "\"unit\":\"bpm\",\"recordedAt\":\"" + recordedAt + "\","
                                + "\"source\":\"FLUTTER_BLE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Sensor reading submitted successfully."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.readingId").isNotEmpty())
                .andExpect(jsonPath("$.data.deviceId").value("dev-2"))
                .andExpect(jsonPath("$.data.deviceName").value("RepoCare Band"))
                .andExpect(jsonPath("$.data.readingType").value("heartRate"))
                .andExpect(jsonPath("$.data.value").value(78.0))
                .andExpect(jsonPath("$.data.unit").value("bpm"))
                .andExpect(jsonPath("$.data.quality").value("VALID"))
                .andExpect(jsonPath("$.data.source").value("FLUTTER_BLE"))
                .andExpect(jsonPath("$.data.recordedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.receivedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.syncBatchId").doesNotExist());

        verify(sensorReadingSubmissionRepository).saveReadingAndMarkDeviceSynced(
                any(SensorReadingDocument.class), eq("dev-2"), any(Instant.class));
    }

    @Test
    void failedAtomicSaveReturnsServerErrorInsteadOfCreated() throws Exception {
        doThrow(new FirestorePersistenceException("Failed to save sensor reading."))
                .when(sensorReadingSubmissionRepository).saveReadingAndMarkDeviceSynced(any(), any(), any());

        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody("heartRate", "bpm", "FLUTTER_BLE")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Unexpected server error."))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void unauthenticatedSubmitReturnsUnauthorizedBeforeAnyWrite() throws Exception {
        mockMvc.perform(post("/api/v1/sensor-readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody("heartRate", "bpm", "FLUTTER_BLE")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required."));

        verifyNoInteractions(sensorReadingSubmissionRepository, deviceReadRepository);
    }

    @Test
    void gatewayAndExternalSourcesReturnUnprocessableEntity() throws Exception {
        for (String source : new String[]{"RASPBERRY_PI_GATEWAY", "EXTERNAL_API", "UNKNOWN"}) {
            mockMvc.perform(post("/api/v1/sensor-readings")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validBody("heartRate", "bpm", source)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andExpect(jsonPath("$.errors[0].field").value("source"));
        }
        verifyNoInteractions(sensorReadingSubmissionRepository);
    }

    @Test
    void invalidReadingTypeUnitAndValueReturnUnprocessableEntity() throws Exception {
        String[][] cases = {
                {"temperature", "celsius", "36.5", "readingType"},
                {"heartRate", "percent", "78", "unit"},
                {"spo2", "bpm", "97", "unit"},
                {"heartRate", "bpm", "0", "value"},
                {"heartRate", "bpm", "-4", "value"},
        };
        for (String[] test : cases) {
            mockMvc.perform(post("/api/v1/sensor-readings")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":\"dev-2\",\"readingType\":\"" + test[0] + "\","
                                    + "\"value\":" + test[2] + ",\"unit\":\"" + test[1] + "\","
                                    + "\"recordedAt\":\"" + Instant.now().minusSeconds(60) + "\","
                                    + "\"source\":\"FLUTTER_BLE\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andExpect(jsonPath("$.errors[0].field").value(test[3]));
        }
        verifyNoInteractions(sensorReadingSubmissionRepository);
    }

    @Test
    void recordedAtOutsideAllowedWindowReturnsUnprocessableEntity() throws Exception {
        String future = Instant.now().plusSeconds(3600).toString();
        String tooOld = Instant.now().minusSeconds(8L * 24 * 3600).toString();

        for (String recordedAt : new String[]{future, tooOld}) {
            mockMvc.perform(post("/api/v1/sensor-readings")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceId\":\"dev-2\",\"readingType\":\"heartRate\",\"value\":78,"
                                    + "\"unit\":\"bpm\",\"recordedAt\":\"" + recordedAt + "\","
                                    + "\"source\":\"FLUTTER_BLE\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.errors[0].field").value("recordedAt"));
        }
        verifyNoInteractions(sensorReadingSubmissionRepository);
    }

    @Test
    void missingRequiredFieldReturnsUnprocessableEntity() throws Exception {
        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceId\":\"dev-2\",\"readingType\":\"heartRate\",\"unit\":\"bpm\","
                                + "\"recordedAt\":\"" + Instant.now().minusSeconds(60) + "\","
                                + "\"source\":\"FLUTTER_BLE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("value"));

        verifyNoInteractions(sensorReadingSubmissionRepository);
    }

    @Test
    void deviceNotOwnedByUserReturnsNotFound() throws Exception {
        when(deviceReadRepository.findByUidAndDeviceId("uid-123", "dev-other")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody("heartRate", "bpm", "FLUTTER_BLE").replace("dev-2", "dev-other")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Device not found."));

        verifyNoInteractions(sensorReadingSubmissionRepository);
    }

    // ---- SD-1: clientReadingId ------------------------------------------------------------------------------------

    @Test
    void keyedSubmitIsCreatedThenARepeatReturnsOkWithTheSameStoredReading() throws Exception {
        Map<String, SensorReadingDocument> store = storeKeyedReadingsInMemory();
        String body = keyedBody("dev-2", 78, "A1B2C3D4E5F60718-1A2B3C4D-5");

        String firstId = com.jayway.jsonpath.JsonPath.read(mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Sensor reading submitted successfully."))
                .andExpect(jsonPath("$.data.value").value(78.0))
                .andReturn().getResponse().getContentAsString(), "$.data.readingId");

        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyedBody("dev-2", 79, "A1B2C3D4E5F60718-1A2B3C4D-5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Sensor reading already submitted."))
                .andExpect(jsonPath("$.data.readingId").value(firstId))
                .andExpect(jsonPath("$.data.value").value(78.0));

        org.assertj.core.api.Assertions.assertThat(store).hasSize(1);
        verify(sensorReadingSubmissionRepository, never()).saveReadingAndMarkDeviceSynced(any(), any(), any());
    }

    @Test
    void sameClientReadingIdFromAnotherUserIsASeparateCreatedReading() throws Exception {
        Map<String, SensorReadingDocument> store = storeKeyedReadingsInMemory();
        when(tokenVerifier.verify("other-token")).thenReturn(
                new AuthenticatedFirebasePrincipal("uid-456", "other@example.com", "Other", true));
        when(deviceReadRepository.findByUidAndDeviceId("uid-456", "dev-9")).thenReturn(Optional.of(band("dev-9")));

        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyedBody("dev-2", 78, "A1B2C3D4E5F60718-1A2B3C4D-5")))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer other-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyedBody("dev-9", 64, "A1B2C3D4E5F60718-1A2B3C4D-5")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.value").value(64.0));

        org.assertj.core.api.Assertions.assertThat(store.values())
                .extracting(SensorReadingDocument::uid).containsExactlyInAnyOrder("uid-123", "uid-456");
    }

    @Test
    void malformedClientReadingIdReturnsUnprocessableEntityWithItsField() throws Exception {
        mockMvc.perform(post("/api/v1/sensor-readings")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyedBody("dev-2", 78, "has space")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("clientReadingId"));

        verifyNoInteractions(sensorReadingSubmissionRepository);
    }

    // ---- SD-4: GET filters --------------------------------------------------------------------------------------------

    @Test
    void getReadingsWithFromAfterToReturnsUnprocessableEntityWithFromField() throws Exception {
        mockMvc.perform(get("/api/v1/sensor-readings")
                        .param("from", "2026-07-05T00:00:00Z")
                        .param("to", "2026-07-04T00:00:00Z")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("from"));

        verifyNoInteractions(sensorReadingReadRepository);
    }

    @Test
    void malformedFromToAndLimitReturnUnprocessableEntityWithTheParameterName() throws Exception {
        for (String[] parameter : new String[][]{{"from", "yesterday"}, {"to", "2026-13-40"}, {"limit", "ten"}}) {
            mockMvc.perform(get("/api/v1/sensor-readings")
                            .param(parameter[0], parameter[1])
                            .header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andExpect(jsonPath("$.errors[0].field").value(parameter[0]))
                    .andExpect(jsonPath("$.errors[0].message").value(
                            org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(parameter[1]))));
        }

        verifyNoInteractions(sensorReadingReadRepository);
    }

    @Test
    void getReadingsAcceptsBodyTemperatureFilter() throws Exception {
        when(sensorReadingReadRepository.findByUid("uid-123", null, "bodyTemperature", null, null, 50))
                .thenReturn(List.of(temperatureReading()));

        mockMvc.perform(get("/api/v1/sensor-readings")
                        .param("readingType", "bodyTemperature")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.readings[0].readingType").value("bodyTemperature"))
                .andExpect(jsonPath("$.data.readings[0].unit").value("celsius"));

        verify(sensorReadingReadRepository).findByUid("uid-123", null, "bodyTemperature", null, null, 50);
    }

    /** Simulates the create-if-absent transaction with an in-memory store keyed by document id. */
    private Map<String, SensorReadingDocument> storeKeyedReadingsInMemory() {
        Map<String, SensorReadingDocument> store = new java.util.concurrent.ConcurrentHashMap<>();
        when(sensorReadingSubmissionRepository.createReadingIfAbsentAndMarkDeviceSynced(any(), any(), any()))
                .thenAnswer(invocation -> {
                    SensorReadingDocument reading = invocation.getArgument(0);
                    SensorReadingDocument previous = store.putIfAbsent(reading.firestoreDocumentId(), reading);
                    return Optional.ofNullable(previous);
                });
        return store;
    }

    private String keyedBody(String deviceId, int value, String clientReadingId) {
        return "{\"deviceId\":\"" + deviceId + "\",\"readingType\":\"heartRate\",\"value\":" + value + ","
                + "\"unit\":\"bpm\",\"recordedAt\":\"" + Instant.now().minusSeconds(60) + "\","
                + "\"source\":\"FLUTTER_BLE\",\"clientReadingId\":\"" + clientReadingId + "\"}";
    }

    private String validBody(String readingType, String unit, String source) {
        return "{\"deviceId\":\"dev-2\",\"readingType\":\"" + readingType + "\",\"value\":78,"
                + "\"unit\":\"" + unit + "\",\"recordedAt\":\"" + Instant.now().minusSeconds(60) + "\","
                + "\"source\":\"" + source + "\"}";
    }

    private SensorReadingDocument temperatureReading() {
        Instant recordedAt = Instant.parse("2026-11-22T09:00:00Z");
        return new SensorReadingDocument("reading_t1", "uid-123", "reading_t1", "dev-2", "RepoCare Band",
                "bodyTemperature", 36.4, "celsius", "VALID", "FLUTTER_BLE", recordedAt, recordedAt, null);
    }

    private DeviceDocument band(String deviceId) {
        return new DeviceDocument(
                deviceId,
                "uid-123",
                deviceId,
                "RepoCare Band",
                "REPOCARE_BAND",
                "FLUTTER_BLE",
                null,
                "CONNECTED",
                null,
                null,
                Instant.parse("2026-07-01T10:00:00Z"),
                Instant.parse("2026-07-01T10:00:00Z"));
    }
}
