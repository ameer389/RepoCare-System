package com.repocare.backend.glucose.carelink;

import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** CareLink CSV import beans; registered only when {@code repocare.glucose.carelink-csv.enabled=true}. */
@Configuration
@ConditionalOnProperty(prefix = "repocare.glucose.carelink-csv", name = "enabled", havingValue = "true")
class CareLinkCsvConfiguration {

    @Bean
    CareLinkCsvImportService careLinkCsvImportService(CareLinkCsvProperties properties,
            GlucoseIngestionService ingestion, GlucoseRecordRepository records, GlucoseSourceRepository sources) {
        return new CareLinkCsvImportService(properties, ingestion, records, sources, Clock.systemUTC());
    }
}
