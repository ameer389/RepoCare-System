package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.ProcessingAttemptTransition;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * Task E1: a full medical-report executor must never surface as 500 on upload or retry.
 *
 * <p>Runs on a real embedded Tomcat (not MockMvc) so an unhandled exception would go through the same /error dispatch
 * a client sees. The real {@link MedicalReportService}, {@link MedicalReportProcessingLifecycleService} and
 * {@code GlobalExceptionHandler} run; the dispatcher is forced to reject, and the Firestore repositories and storage
 * are small in-memory stand-ins so the end state (what is left behind) can be checked, not only the calls.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class MedicalReportDispatchRejectionHttpTests {

    private static final String TOKEN = "tok-dispatch-rejection";
    private static final String UID = "uid-dispatch-rejection";
    private static final String FILE_NAME = "cbc-dispatch-rejection.pdf";
    private static final String BUSY_MESSAGE = "Report processing is busy. Please try again shortly.";
    private static final byte[] PDF_BYTES = "%PDF-1.7\n%report\n".getBytes(StandardCharsets.US_ASCII);
    private static final Instant UPLOADED_AT = Instant.parse("2026-06-20T13:25:11Z");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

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
    private MedicalReportReadRepository readRepository;

    @MockitoBean
    private MedicalReportWriteRepository writeRepository;

    @MockitoBean
    private ReportIdGenerator reportIdGenerator;

    @MockitoBean
    private MedicalReportAlertIntegrationService alertIntegrationService;

    @MockitoBean
    private ReportProcessingDispatcher dispatcher;

    /** In-memory stand-ins: report documents by id, and stored object paths. */
    private final Map<String, MedicalReportDocument> reports = new ConcurrentHashMap<>();
    private final Set<String> storedObjects = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void setUp() {
        // Apache HttpClient 5 retries even a POST once on 503 after waiting Retry-After; each call here must be
        // exactly one request so attempts and log lines can be counted.
        restTemplate.getRestTemplate().setRequestFactory(new HttpComponentsClientHttpRequestFactory(
                HttpClients.custom().disableAutomaticRetries().build()));
        when(tokenVerifier.verify(TOKEN))
                .thenReturn(new AuthenticatedFirebasePrincipal(UID, "user@example.com", "User", true));
        rejectEveryDispatch();
        stubInMemoryReportsAndStorage();
    }

    @Test
    void uploadRejectedByFullExecutorReturns503WithRetryAfter() throws Exception {
        String reportId = "rep-busy-upload";
        when(reportIdGenerator.generate()).thenReturn(reportId);

        ResponseEntity<String> response = upload();

        assertBusyResponse(response);
    }

    @Test
    void uploadRejectedByFullExecutorRollsBackReportAndStoredFileWithoutHealthAlert() throws Exception {
        String reportId = "rep-busy-rollback";
        when(reportIdGenerator.generate()).thenReturn(reportId);

        assertBusyResponse(upload());

        // Nothing is left behind: no report in the list (so a re-upload is not a duplicate), no Storage object,
        // and no failure Health Alert for a report that no longer exists.
        assertThat(reports).isEmpty();
        assertThat(storedObjects).isEmpty();
        assertThat(listReports().path("data").path("reports")).isEmpty();
        verify(reportFileStorage).deleteOriginal(ReportFileStorage.originalStoragePath(UID, reportId));
        verify(writeRepository).deleteByFirestoreDocumentId(reportId);
        verify(writeRepository, never()).markFailedIfCurrentAttempt(anyString(), anyInt(), any());
        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void retryRejectedByFullExecutorReturns503WithRetryAfter() throws Exception {
        String reportId = "rep-busy-retry";
        reports.put(reportId, report(reportId, "FAILED", 1));

        ResponseEntity<String> response = retry(reportId);

        assertBusyResponse(response);
    }

    @Test
    void retryRejectedByFullExecutorLeavesReportFailedWithAlertAndRetryableLater() throws Exception {
        String reportId = "rep-busy-retry-state";
        reports.put(reportId, report(reportId, "FAILED", 1));

        assertBusyResponse(retry(reportId));

        // Back to FAILED for the new attempt (N+1), never left PROCESSING; the failure alert cleared for the retry
        // is restored; nothing is deleted.
        assertThat(reports.get(reportId).status()).isEqualTo("FAILED");
        assertThat(reports.get(reportId).processingAttempt()).isEqualTo(2);
        assertThat(getReport(reportId).path("data").path("status").asText()).isEqualTo("FAILED");
        verify(alertIntegrationService).clearForRetry(UID, reportId);
        verify(writeRepository).markFailedIfCurrentAttempt(eq(reportId), eq(2), any());
        verify(alertIntegrationService).reconcileFailed(UID, reportId);
        verify(writeRepository, never()).deleteByFirestoreDocumentId(anyString());
        verify(reportFileStorage, never()).deleteOriginal(anyString());

        // Once the executor has room again, the same report can be retried normally.
        doNothing().when(dispatcher).dispatch(anyString(), anyInt(), any(Runnable.class));
        ResponseEntity<String> secondRetry = retry(reportId);

        assertThat(secondRetry.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(secondRetry.getBody()).path("data").path("status").asText())
                .isEqualTo("PROCESSING");
        assertThat(reports.get(reportId).status()).isEqualTo("PROCESSING");
        assertThat(reports.get(reportId).processingAttempt()).isEqualTo(3);
    }

    @Test
    void uploadAndRetryWithRoomInTheExecutorAreUnchanged() throws Exception {
        doNothing().when(dispatcher).dispatch(anyString(), anyInt(), any(Runnable.class));
        when(reportIdGenerator.generate()).thenReturn("rep-normal-upload");
        reports.put("rep-normal-retry", report("rep-normal-retry", "FAILED", 1));

        ResponseEntity<String> uploaded = upload();
        ResponseEntity<String> retried = retry("rep-normal-retry");

        assertThat(uploaded.getStatusCode().value()).isEqualTo(201);
        assertThat(objectMapper.readTree(uploaded.getBody()).path("data").path("status").asText())
                .isEqualTo("PROCESSING");
        assertThat(uploaded.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNull();
        assertThat(reports).containsKey("rep-normal-upload");
        assertThat(storedObjects).containsExactly(ReportFileStorage.originalStoragePath(UID, "rep-normal-upload"));
        assertThat(retried.getStatusCode().value()).isEqualTo(200);
        assertThat(reports.get("rep-normal-retry").status()).isEqualTo("PROCESSING");
        verify(writeRepository, never()).deleteByFirestoreDocumentId(anyString());
        verify(writeRepository, never()).markFailedIfCurrentAttempt(anyString(), anyInt(), any());
        verify(alertIntegrationService, never()).reconcileFailed(anyString(), anyString());
    }

    @Test
    void busyResponseIsLoggedByClassNameOnly(CapturedOutput output) throws Exception {
        when(reportIdGenerator.generate()).thenReturn("rep-busy-logging");
        reports.put("rep-busy-logging-retry", report("rep-busy-logging-retry", "FAILED", 1));

        assertBusyResponse(upload());
        assertBusyResponse(retry("rep-busy-logging-retry"));

        List<String> handlerLines = output.getAll().lines()
                .filter(line -> line.contains("Request rejected with 503"))
                .toList();
        assertThat(handlerLines).hasSize(2);
        for (String line : handlerLines) {
            String message = line.substring(line.indexOf("Request rejected with 503"));
            assertThat(message).isEqualTo(
                    "Request rejected with 503: com.repocare.backend.report.ReportProcessingDispatchException");
        }
        // No stack trace, exception message, file name or storage path anywhere in the output.
        assertThat(output.getAll()).doesNotContain(
                "rejected the job", "TaskRejectedException", "Executor queue full", FILE_NAME, "users/" + UID);
    }

    private void assertBusyResponse(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("30");
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("success").booleanValue()).isFalse();
        assertThat(body.path("message").asText()).isEqualTo(BUSY_MESSAGE);
        assertThat(body.path("data").isNull()).isTrue();
        assertThat(body.path("errors").isNull()).isTrue();
        assertThat(response.getBody()).doesNotContain(
                "ReportProcessingDispatchException", "TaskRejectedException", "Executor", "rejected the job", UID);
    }

    private void rejectEveryDispatch() {
        doThrow(new TaskRejectedException("Executor queue full"))
                .when(dispatcher).dispatch(anyString(), anyInt(), any(Runnable.class));
    }

    /** Mirrors the guarded Firestore transitions and the Storage object lifecycle the service relies on. */
    private void stubInMemoryReportsAndStorage() {
        doAnswer(invocation -> {
            MedicalReportDocument document = invocation.getArgument(0);
            reports.put(document.firestoreDocumentId(), document);
            return null;
        }).when(writeRepository).create(any());
        doAnswer(invocation -> {
            String id = invocation.getArgument(0);
            int attempt = invocation.getArgument(3);
            reports.computeIfPresent(id, (key, current) -> withState(current, "PROCESSING", attempt));
            return null;
        }).when(writeRepository).markOriginalStoredAndStartProcessing(anyString(), anyString(), anyString(), anyInt(), any());
        when(writeRepository.retryFailedReport(anyString(), anyString(), any())).thenAnswer(invocation -> {
            MedicalReportDocument current = reports.get((String) invocation.getArgument(0));
            if (current == null) {
                return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.NOT_FOUND, null);
            }
            if (!"FAILED".equals(current.status())) {
                return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.INVALID_STATE, null);
            }
            int next = current.processingAttempt() + 1;
            reports.put(current.firestoreDocumentId(), withState(current, "PROCESSING", next));
            return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.STARTED, next);
        });
        when(writeRepository.markFailedIfCurrentAttempt(anyString(), anyInt(), any())).thenAnswer(invocation -> {
            MedicalReportDocument current = reports.get((String) invocation.getArgument(0));
            int attempt = invocation.getArgument(1);
            if (current == null || !"PROCESSING".equals(current.status())
                    || current.processingAttempt() == null || current.processingAttempt() != attempt) {
                return false;
            }
            reports.put(current.firestoreDocumentId(), withState(current, "FAILED", attempt));
            return true;
        });
        doAnswer(invocation -> {
            reports.remove((String) invocation.getArgument(0));
            return null;
        }).when(writeRepository).deleteByFirestoreDocumentId(anyString());
        when(readRepository.findByUidAndReportId(anyString(), anyString())).thenAnswer(invocation ->
                Optional.ofNullable(reports.get((String) invocation.getArgument(1)))
                        .filter(report -> report.uid().equals(invocation.getArgument(0))));
        when(readRepository.findByUidOrderByUploadedAtDesc(anyString())).thenAnswer(invocation ->
                new ArrayList<>(reports.values()).stream()
                        .filter(report -> report.uid().equals(invocation.getArgument(0)))
                        .toList());

        when(reportFileStorage.storeOriginal(any())).thenAnswer(invocation -> {
            OriginalReportFile file = invocation.getArgument(0);
            String path = ReportFileStorage.originalStoragePath(file.uid(), file.reportId());
            storedObjects.add(path);
            return new StoredReportFile(path, file.fileName(), file.contentType(), file.content());
        });
        doAnswer(invocation -> {
            storedObjects.remove((String) invocation.getArgument(0));
            return null;
        }).when(reportFileStorage).deleteOriginal(anyString());
    }

    private ResponseEntity<String> upload() {
        HttpHeaders filePartHeaders = new HttpHeaders();
        filePartHeaders.setContentType(MediaType.APPLICATION_PDF);
        ByteArrayResource file = new ByteArrayResource(PDF_BYTES) {
            @Override
            public String getFilename() {
                return FILE_NAME;
            }
        };
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new HttpEntity<>(file, filePartHeaders));
        form.add("reportType", "CBC");
        form.add("reportDate", "2026-06-20");

        HttpHeaders headers = authHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return restTemplate.exchange("/api/v1/reports", HttpMethod.POST, new HttpEntity<>(form, headers), String.class);
    }

    private ResponseEntity<String> retry(String reportId) {
        return restTemplate.exchange(
                "/api/v1/reports/" + reportId + "/retry", HttpMethod.POST, new HttpEntity<>(authHeaders()), String.class);
    }

    private JsonNode getReport(String reportId) throws Exception {
        return objectMapper.readTree(restTemplate.exchange(
                "/api/v1/reports/" + reportId, HttpMethod.GET, new HttpEntity<>(authHeaders()), String.class).getBody());
    }

    private JsonNode listReports() throws Exception {
        return objectMapper.readTree(restTemplate.exchange(
                "/api/v1/reports", HttpMethod.GET, new HttpEntity<>(authHeaders()), String.class).getBody());
    }

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.setBearerAuth(TOKEN);
        return headers;
    }

    private static MedicalReportDocument report(String reportId, String status, int processingAttempt) {
        return new MedicalReportDocument(
                reportId,
                UID,
                reportId,
                "Report",
                ReportExpectationType.CBC,
                List.of(),
                status,
                LocalDate.parse("2026-06-20"),
                UPLOADED_AT,
                null,
                FILE_NAME,
                ReportFileStorage.originalStoragePath(UID, reportId),
                null,
                null,
                null,
                null,
                processingAttempt,
                null,
                null,
                List.of(),
                UPLOADED_AT,
                UPLOADED_AT);
    }

    private static MedicalReportDocument withState(MedicalReportDocument d, String status, int processingAttempt) {
        return new MedicalReportDocument(
                d.firestoreDocumentId(), d.uid(), d.reportId(), d.reportName(), d.selectedReportType(),
                d.detectedReportTypes(), status, d.reportDate(), d.uploadedAt(), d.processedAt(), d.fileName(),
                d.storagePath(), d.rawExtractedText(), d.extractionSource(), d.ocrProvider(), d.ocrProviderVersion(),
                processingAttempt, d.processingStartedAt(), d.extractionVersion(), d.biomarkers(), d.createdAt(),
                d.updatedAt());
    }
}
