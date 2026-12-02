package com.repocare.backend.glucose.carelink;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportedSource;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.Rows;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.Totals;
import com.repocare.backend.glucose.history.GlucoseHistoryService;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** HTTP boundary of the CareLink CSV import with the feature enabled (service MOCKED). */
@SpringBootTest(properties = {
        "repocare.glucose.carelink-csv.enabled=true",
        "repocare.glucose.carelink-csv.max-file-bytes=4000",
        "spring.servlet.multipart.max-file-size=8KB",
        "spring.servlet.multipart.max-request-size=9KB",
        "repocare.medical-reports.upload.max-file-size=4KB"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class CareLinkCsvHttpBoundaryTests {

    private static final String PATH = "/api/v1/glucose/imports/carelink-csv";
    private static final String TOKEN = "Bearer valid-token";
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final String FILE_NAME = "Synthetic Person 01.10.2026.csv";
    private static final byte[] CONTENT = "synthetic,csv\n".getBytes(StandardCharsets.UTF_8);
    private static final ImportResponse IMPORTED = new ImportResponse("SUCCEEDED", "Asia/Riyadh",
            Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-10-01T00:00:00Z"),
            Instant.parse("2026-10-30T23:55:00Z"), List.of(new ImportedSource("CARELINK_CSV", "d0123456789abcdef01234567",
                    "MiniMed 780G MMT-1886")), new Totals(8640, 0, 0, 0, 120, 3, 0), Map.of(),
            new Rows(10_000, 9000, 90, Map.of("BASAL", 120), Map.of(), Map.of()), Map.of("INSULIN_TOTALS_INCOMPLETE", 1),
            false);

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
    private CareLinkCsvImportService importService;

    @MockitoBean
    private GlucoseHistoryService historyService;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    private static MockMultipartFile csv(String name, String type, byte[] content) {
        return new MockMultipartFile("file", name, type, content);
    }

    @Test
    void importAndReadRoutesRequireAFirebaseToken() throws Exception {
        mockMvc.perform(multipart(PATH).file(csv(FILE_NAME, "text/csv", CONTENT)).param("timeZone", "Asia/Riyadh"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/glucose/history")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/glucose/sources")).andExpect(status().isUnauthorized());
        verifyNoInteractions(importService, historyService);
    }

    @Test
    void importUsesTheAuthenticatedUserAndNeverLogsTheFileName(CapturedOutput output) throws Exception {
        when(importService.importExport(eq("uid-123"), any(), eq("Asia/Riyadh"), eq(false))).thenReturn(IMPORTED);

        mockMvc.perform(multipart(PATH).file(csv(FILE_NAME, "text/csv", CONTENT)).param("timeZone", "Asia/Riyadh")
                        .param("uid", "someone-else").header("Authorization", TOKEN))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.result").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.timeZone").value("Asia/Riyadh"))
                .andExpect(jsonPath("$.data.totals.accepted").value(8640))
                .andExpect(jsonPath("$.data.insulinComplete").value(false));
        verify(importService).importExport(eq("uid-123"), eq(CONTENT), eq("Asia/Riyadh"), eq(false));
        org.assertj.core.api.Assertions.assertThat(output.getAll()).doesNotContain("Synthetic Person");
    }

    @Test
    void aConfirmedTimeZoneChangeIsPassedOn() throws Exception {
        when(importService.importExport(anyString(), any(), anyString(), anyBoolean())).thenReturn(IMPORTED);
        mockMvc.perform(multipart(PATH).file(csv("export.CSV", null, CONTENT)).param("timeZone", "Europe/London")
                .param("confirmTimeZoneChange", "true").header("Authorization", TOKEN)).andExpect(status().isOk());
        verify(importService).importExport("uid-123", CONTENT, "Europe/London", true);
    }

    @Test
    void onlyNonEmptyCsvUploadsWithinTheLimitReachTheService() throws Exception {
        expectCode(multipart(PATH).param("timeZone", "Asia/Riyadh"), 422, "MISSING_FILE");
        expectCode(multipart(PATH).file(csv("export.xlsx", "text/csv", CONTENT)), 415, "UNSUPPORTED_FILE_TYPE");
        expectCode(multipart(PATH).file(csv("export.zip", "application/zip", CONTENT)), 415, "UNSUPPORTED_FILE_TYPE");
        expectCode(multipart(PATH).file(csv("export.csv", "application/pdf", CONTENT)), 415, "UNSUPPORTED_FILE_TYPE");
        expectCode(multipart(PATH).file(csv("export", "text/csv", CONTENT)), 415, "UNSUPPORTED_FILE_TYPE");
        expectCode(multipart(PATH).file(csv("export.csv", "text/csv", new byte[0])), 422, "EMPTY_FILE");
        expectCode(multipart(PATH).file(csv("export.csv", "text/csv", new byte[5000])), 413, "FILE_TOO_LARGE");
        verifyNoInteractions(importService);
    }

    @Test
    void anUploadOverTheMultipartLimitGetsTheSameCode() throws Exception {
        expectCode(multipart(PATH).file(csv("export.csv", "text/csv", new byte[12_000])), 413, "FILE_TOO_LARGE");
        verifyNoInteractions(importService);
    }

    @Test
    void serviceErrorsCarryAStableCodeAndTheEarlierZone() throws Exception {
        when(importService.importExport(anyString(), any(), anyString(), anyBoolean()))
                .thenThrow(new CareLinkCsvException(Kind.TIMEZONE_MISMATCH, "Asia/Riyadh"));
        mockMvc.perform(multipart(PATH).file(csv("export.csv", "text/csv", CONTENT)).param("timeZone", "Europe/Paris")
                        .header("Authorization", TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].field").value("carelinkCsv"))
                .andExpect(jsonPath("$.errors[0].message").value("TIMEZONE_MISMATCH"))
                .andExpect(jsonPath("$.errors[1].field").value("previousTimeZone"))
                .andExpect(jsonPath("$.errors[1].message").value("Asia/Riyadh"));
    }

    @Test
    void aPartialFailureIsNeverASuccessButKeepsItsCounts() throws Exception {
        ImportResponse partial = new ImportResponse("PARTIAL_FAILURE", "Asia/Riyadh", IMPORTED.importedAt(),
                IMPORTED.observedFrom(), IMPORTED.observedTo(), IMPORTED.sources(), new Totals(8000, 0, 0, 0, 0, 0, 640),
                Map.of(), IMPORTED.rows(), Map.of(), false);
        when(importService.importExport(anyString(), any(), anyString(), anyBoolean())).thenReturn(partial);

        mockMvc.perform(multipart(PATH).file(csv("export.csv", "text/csv", CONTENT)).param("timeZone", "Asia/Riyadh")
                        .header("Authorization", TOKEN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].message").value("STORAGE_FAILURE"))
                .andExpect(jsonPath("$.data.totals.failed").value(640));
    }

    @Test
    void historyUsesTheAuthenticatedUserAndRejectsBadRanges() throws Exception {
        when(historyService.history("uid-123", Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2026-11-02T00:00:00Z"))).thenThrow(new GlucoseHistoryService.InvalidRangeException());
        mockMvc.perform(get("/api/v1/glucose/history").param("from", "2026-11-01T00:00:00Z")
                        .param("to", "2026-11-02T00:00:00Z").header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("INVALID_RANGE"));
        mockMvc.perform(get("/api/v1/glucose/history").param("from", "yesterday").header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("glucose"));
        verify(historyService).history("uid-123", Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2026-11-02T00:00:00Z"));
    }

    private void expectCode(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            int status, String code) throws Exception {
        mockMvc.perform(request.header("Authorization", TOKEN))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].field").value("carelinkCsv"))
                .andExpect(jsonPath("$.errors[0].message").value(code));
    }
}
