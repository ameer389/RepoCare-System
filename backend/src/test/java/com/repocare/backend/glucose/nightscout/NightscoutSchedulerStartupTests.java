package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Nightscout and its background scheduler enabled, as on a deployment: the real configuration creates and starts
 * the scheduler (its jitter uses a generator from java.base, which every Java 17 runtime image has). Dummy keys; the
 * long tick keeps the first tick out of the test.
 */
@SpringBootTest(properties = {
        "repocare.nightscout.enabled=true",
        "repocare.nightscout.token-keys=k1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "repocare.nightscout.token-active-key-id=k1",
        "repocare.nightscout.scheduler.enabled=true",
        "repocare.nightscout.scheduler.tick-interval=1h"
})
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class NightscoutSchedulerStartupTests {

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
    void theEnabledSchedulerInitializesAndStarts(CapturedOutput output) {
        assertThat(context.getBeanNamesForType(NightscoutSyncService.class)).hasSize(1);
        assertThat(context.getBeansOfType(NightscoutSyncScheduler.class)).hasSize(1);
        assertThat(output).contains("Nightscout background sync started");
    }
}
