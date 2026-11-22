package com.repocare.backend.device;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.DeviceWriteRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.util.List;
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
class DeviceRegisterHttpBoundaryTests {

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
    private DeviceWriteRepository deviceWriteRepository;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
        when(deviceReadRepository.findByUidOrderByUpdatedAtDesc("uid-123")).thenReturn(List.of());
    }

    @Test
    void authenticatedRegisterReturnsCreatedDeviceShape() throws Exception {
        mockMvc.perform(post("/api/v1/devices/register")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceName\":\"  RepoCare Band \",\"deviceType\":\"REPOCARE_BAND\","
                                + "\"connectionSource\":\"FLUTTER_BLE\",\"gatewayId\":null}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Device registered successfully."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.deviceId").value(startsWith("dev_")))
                .andExpect(jsonPath("$.data.deviceName").value("RepoCare Band"))
                .andExpect(jsonPath("$.data.deviceType").value("REPOCARE_BAND"))
                .andExpect(jsonPath("$.data.connectionSource").value("FLUTTER_BLE"))
                .andExpect(jsonPath("$.data.gatewayId").doesNotExist())
                .andExpect(jsonPath("$.data.status").value("CONNECTED"))
                .andExpect(jsonPath("$.data.batteryLevel").doesNotExist())
                .andExpect(jsonPath("$.data.lastSyncAt").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

        verify(deviceWriteRepository).create(any(DeviceDocument.class));
    }

    @Test
    void unauthenticatedRegisterReturnsUnauthorizedBeforeAnyWrite() throws Exception {
        mockMvc.perform(post("/api/v1/devices/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceName\":\"Band\",\"deviceType\":\"REPOCARE_BAND\","
                                + "\"connectionSource\":\"FLUTTER_BLE\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required."));

        verifyNoInteractions(deviceReadRepository, deviceWriteRepository);
    }

    @Test
    void gatewayAndExternalSourcesReturnUnprocessableEntity() throws Exception {
        for (String source : new String[]{"RASPBERRY_PI_GATEWAY", "EXTERNAL_API"}) {
            mockMvc.perform(post("/api/v1/devices/register")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"deviceName\":\"Source\",\"deviceType\":\"OXIMETER\","
                                    + "\"connectionSource\":\"" + source + "\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andExpect(jsonPath("$.errors[0].field").value("connectionSource"));
        }
        verifyNoInteractions(deviceWriteRepository);
    }

    @Test
    void missingBlankAndUnsupportedFieldsReturnUnprocessableEntity() throws Exception {
        String[] bodies = {
                "{\"deviceType\":\"REPOCARE_BAND\",\"connectionSource\":\"FLUTTER_BLE\"}",
                "{\"deviceName\":\"   \",\"deviceType\":\"REPOCARE_BAND\",\"connectionSource\":\"FLUTTER_BLE\"}",
                "{\"deviceName\":\"Band\",\"connectionSource\":\"FLUTTER_BLE\"}",
                "{\"deviceName\":\"Band\",\"deviceType\":\"REPOCARE_BAND\"}",
                "{\"deviceName\":\"Band\",\"deviceType\":\"SMARTWATCH\",\"connectionSource\":\"FLUTTER_BLE\"}",
        };
        for (String body : bodies) {
            mockMvc.perform(post("/api/v1/devices/register")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andExpect(jsonPath("$.errors[0].field").isNotEmpty());
        }
        verifyNoInteractions(deviceWriteRepository);
    }

    @Test
    void duplicateDeviceTypeAndSourceReturnsConflict() throws Exception {
        when(deviceReadRepository.findByUidOrderByUpdatedAtDesc("uid-123")).thenReturn(List.of(existingBand()));

        mockMvc.perform(post("/api/v1/devices/register")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceName\":\"Band again\",\"deviceType\":\"REPOCARE_BAND\","
                                + "\"connectionSource\":\"FLUTTER_BLE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Device is already registered."))
                .andExpect(jsonPath("$.data").doesNotExist());

        verifyNoInteractions(deviceWriteRepository);
    }

    private DeviceDocument existingBand() {
        return new DeviceDocument(
                "dev_existing",
                "uid-123",
                "dev_existing",
                "RepoCare Band",
                "REPOCARE_BAND",
                "FLUTTER_BLE",
                null,
                "SYNCED",
                82,
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-01T10:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z"));
    }
}
