package com.repocare.backend.glucose.carelink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.glucose.history.GlucoseHistoryService;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Without the feature flag the import route and service do not exist. The read-only history service does: it only
 * reads the user's own stored data, so Nightscout and earlier imports stay visible.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CareLinkCsvDisabledByDefaultTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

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

    @Test
    void theImportRouteAndServiceAreAbsentButHistoryExists() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));

        mockMvc.perform(multipart("/api/v1/glucose/imports/carelink-csv")
                        .file(new MockMultipartFile("file", "export.csv", "text/csv", new byte[] {'a'}))
                        .param("timeZone", "Asia/Riyadh").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound());
        assertThat(context.getBeanNamesForType(CareLinkCsvImportService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(GlucoseHistoryService.class)).hasSize(1);
    }
}
