package com.repocare.backend.report;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
class MedicalReportStaleProcessingRecovery implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportStaleProcessingRecovery.class);

    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final MedicalReportAsyncProperties asyncProperties;
    private final Clock clock;

    @Autowired
    MedicalReportStaleProcessingRecovery(
            MedicalReportWriteRepository medicalReportWriteRepository,
            MedicalReportAsyncProperties asyncProperties
    ) {
        this(medicalReportWriteRepository, asyncProperties, Clock.systemUTC());
    }

    MedicalReportStaleProcessingRecovery(
            MedicalReportWriteRepository medicalReportWriteRepository,
            MedicalReportAsyncProperties asyncProperties,
            Clock clock
    ) {
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.asyncProperties = asyncProperties;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        Instant now = Instant.now(clock);
        Instant staleBefore = now.minus(asyncProperties.staleProcessingThreshold());
        int recovered = medicalReportWriteRepository.recoverStaleProcessing(staleBefore, now);
        if (recovered > 0) {
            LOGGER.info("Recovered {} stale medical report processing attempt(s) to FAILED.", recovered);
        }
    }
}
