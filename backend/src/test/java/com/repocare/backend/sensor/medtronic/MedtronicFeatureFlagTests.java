package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

class MedtronicFeatureFlagTests {

    private static final String BASE = "/api/v1/devices/medtronic";

    abstract static class Base {

        @Autowired
        MockMvc mockMvc;

        @Autowired
        ApplicationContext context;

        @MockitoBean(name = "aiChatProvider")
        AiProvider aiProvider;

        @MockitoBean
        RetrievalManager retrievalManager;

        @MockitoBean
        FirebaseTokenVerifier tokenVerifier;

        @MockitoBean
        Firestore firestore;

        @MockitoBean
        ReportFileStorage reportFileStorage;

        @BeforeEach
        void authenticate() {
            when(tokenVerifier.verify("token-a"))
                    .thenReturn(new AuthenticatedFirebasePrincipal("uid-a", "a@example.com", "A", true));
        }
    }

    /** Default configuration: the whole integration is absent. */
    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class Disabled extends Base {

        @Test
        void noMedtronicBeanOrRouteExists() throws Exception {
            assertThat(context.getBeanNamesForType(MedtronicOAuthService.class)).isEmpty();
            assertThat(context.getBeanNamesForType(CareLinkBridgeClient.class)).isEmpty();
            assertThat(context.getBeanNamesForType(MedtronicSessionCipher.class)).isEmpty();
            mockMvc.perform(get(BASE + "/status").header("Authorization", "Bearer token-a"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post(BASE + "/connect").header("Authorization", "Bearer token-a")
                    .contentType("application/json").content("{\"careLinkUsername\":\"u\"}"))
                    .andExpect(status().isNotFound());
        }
    }

    /** The scheduler flag alone does nothing while the Medtronic integration itself is off. */
    @Nested
    @SpringBootTest(properties = "repocare.medtronic.scheduler.enabled=true")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class SchedulerFlagWithoutMedtronic extends Base {

        @Test
        void noSchedulerExists() {
            assertThat(context.getBeanNamesForType(MedtronicSyncScheduler.class)).isEmpty();
            assertThat(context.getBeanNamesForType(MedtronicGlucoseService.class)).isEmpty();
        }
    }

    /** Both flags on: the scheduler bean exists (1 h tick so no tick runs against the mocked Firestore here). */
    @Nested
    @SpringBootTest(properties = {
            "repocare.medtronic.enabled=true",
            "repocare.medtronic.scheduler.enabled=true",
            "repocare.medtronic.scheduler.tick-interval=1h",
            "repocare.medtronic.bridge-token=" + MedtronicTestSupport.BRIDGE_TOKEN,
            "repocare.medtronic.token-keys=" + MedtronicTestSupport.KEY_ONE,
            "repocare.medtronic.token-active-key-id=m1"
    })
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class SchedulerEnabled extends Base {

        @MockitoBean
        CareLinkBridgeClient bridge;

        @Test
        void theSchedulerExistsWithItsConfiguredSettings() {
            assertThat(context.getBeanNamesForType(MedtronicSyncScheduler.class)).hasSize(1);
            MedtronicProperties properties = context.getBean(MedtronicProperties.class);
            assertThat(properties.scheduler().enabled()).isTrue();
            assertThat(properties.scheduler().syncInterval()).isEqualTo(java.time.Duration.ofMinutes(5));
            assertThat(properties.scheduler().leaseDuration()).isEqualTo(java.time.Duration.ofMinutes(3));
            // The status API reports the scheduler as running.
            assertThat(context.getBean(MedtronicConnectionService.class).automaticSync()).isTrue();
        }
    }

    /** Enabled, but manual completion left at its default (off): the code-accepting route does not exist. */
    @Nested
    @SpringBootTest(properties = {
            "repocare.medtronic.enabled=true",
            "repocare.medtronic.bridge-token=" + MedtronicTestSupport.BRIDGE_TOKEN,
            "repocare.medtronic.token-keys=" + MedtronicTestSupport.KEY_ONE,
            "repocare.medtronic.token-active-key-id=m1"
    })
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class EnabledWithoutManualCompletion extends Base {

        @MockitoBean
        CareLinkBridgeClient bridge;

        @Test
        void theBackgroundSchedulerIsOffByDefault() {
            assertThat(context.getBeanNamesForType(MedtronicGlucoseService.class)).hasSize(1);
            assertThat(context.getBeanNamesForType(MedtronicSyncScheduler.class)).isEmpty();
        }

        @Test
        void theCompletionRouteIsAbsentByDefault() throws Exception {
            assertThat(context.getBeanNamesForType(MedtronicOAuthService.class)).hasSize(1);
            assertThat(context.getBeanNamesForType(MedtronicManualCompletionController.class)).isEmpty();
            mockMvc.perform(post(BASE + "/connect/complete").header("Authorization", "Bearer token-a")
                            .contentType("application/json")
                            .content("{\"state\":\"" + "s".repeat(43) + "\",\"code\":\"c\"}"))
                    .andExpect(status().isNotFound());
        }
    }
}
