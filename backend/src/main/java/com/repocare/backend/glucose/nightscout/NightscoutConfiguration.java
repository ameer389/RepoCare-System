package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.random.RandomGenerator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the Nightscout integration. Nothing here exists unless {@code repocare.nightscout.enabled=true}, so
 * deployments without the flag are unaffected. Background synchronization additionally needs
 * {@code repocare.nightscout.scheduler.enabled=true}; the initial synchronization after connecting runs either way.
 */
@Configuration
@ConditionalOnProperty(prefix = "repocare.nightscout", name = "enabled", havingValue = "true")
class NightscoutConfiguration {

    @Bean(destroyMethod = "close")
    ApacheNightscoutTransport nightscoutTransport(NightscoutProperties properties) {
        return new ApacheNightscoutTransport(properties);
    }

    @Bean
    NightscoutClient nightscoutClient(ApacheNightscoutTransport transport, ObjectMapper objectMapper) {
        return new NightscoutClient(transport, objectMapper);
    }

    @Bean
    NightscoutCredentials nightscoutCredentials(NightscoutProperties properties, ObjectMapper objectMapper) {
        properties.validateForUse();
        return new NightscoutCredentials(new GoogleHealthTokenCipher(properties.tokenKeys(),
                properties.tokenActiveKeyId(), new SecureRandom()), objectMapper);
    }

    @Bean(destroyMethod = "close")
    BoundedCalls nightscoutBoundedCalls(NightscoutProperties properties) {
        return new BoundedCalls(properties.firestoreCallTimeout(), 8);
    }

    @Bean
    NightscoutConnectionService nightscoutConnectionService(NightscoutProperties properties, NightscoutClient client,
            NightscoutCredentials credentials, ProviderConnectionRepository connections,
            GlucoseSourceRepository sources, GlucoseRecordRepository records, BoundedCalls nightscoutBoundedCalls,
            ObjectProvider<NightscoutSyncScheduler> scheduler) {
        return new NightscoutConnectionService(properties, client, credentials, connections, sources, records,
                nightscoutBoundedCalls, uid -> scheduler.getObject().startInitialSync(uid), Clock.systemUTC());
    }

    @Bean
    NightscoutSyncService nightscoutSyncService(NightscoutProperties properties, NightscoutClient client,
            NightscoutCredentials credentials, ProviderConnectionRepository connections,
            GlucoseSourceRepository sources, GlucoseIngestionService ingestion,
            NightscoutConnectionService connectionService, BoundedCalls nightscoutBoundedCalls) {
        return new NightscoutSyncService(properties, client, credentials, connections, sources, ingestion,
                connectionService, nightscoutBoundedCalls, Clock.systemUTC());
    }

    @Bean(destroyMethod = "close")
    NightscoutSyncScheduler nightscoutSyncScheduler(NightscoutSyncService syncService,
            ProviderConnectionRepository connections, BoundedCalls nightscoutBoundedCalls,
            NightscoutProperties properties) {
        NightscoutSyncScheduler scheduler = new NightscoutSyncScheduler(syncService, connections,
                nightscoutBoundedCalls, properties, Clock.systemUTC(), RandomGenerator.getDefault());
        if (properties.scheduler().enabled()) {
            scheduler.start();
        }
        return scheduler;
    }
}
