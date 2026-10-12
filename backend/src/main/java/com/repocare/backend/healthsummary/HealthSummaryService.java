package com.repocare.backend.healthsummary;

import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class HealthSummaryService {

    private static final Logger LOGGER = LoggerFactory.getLogger(HealthSummaryService.class);

    private final HealthSummaryGenerationService healthSummaryGenerationService;
    private final HealthSummaryReadRepository healthSummaryReadRepository;

    public HealthSummaryService(
            HealthSummaryGenerationService healthSummaryGenerationService,
            HealthSummaryReadRepository healthSummaryReadRepository
    ) {
        this.healthSummaryGenerationService = healthSummaryGenerationService;
        this.healthSummaryReadRepository = healthSummaryReadRepository;
    }

    /**
     * Computes the summary on read. If computation or persistence fails, returns the last persisted snapshot
     * unchanged, or the empty state when none exists. A failure to read that snapshot propagates (500).
     */
    public GetHealthSummaryResponse getHealthSummary(AuthenticatedFirebasePrincipal principal) {
        try {
            return healthSummaryGenerationService.rebuild(principal.uid());
        } catch (RuntimeException exception) {
            // Class and first stack frame only: the message may carry health data. The uid comes from the MDC.
            LOGGER.warn("Health Summary rebuild failed; returning last persisted snapshot. exception={} origin={}",
                    exception.getClass().getName(), origin(exception));
        }
        return healthSummaryReadRepository.findByUid(principal.uid())
                .map(HealthSummaryResponseMapper::toResponse)
                .orElseGet(HealthSummaryResponseMapper::emptyState);
    }

    static String origin(Throwable exception) {
        StackTraceElement[] stackTrace = exception.getStackTrace();
        if (stackTrace.length == 0) {
            return "unknown";
        }
        StackTraceElement frame = stackTrace[0];
        return frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber();
    }
}
