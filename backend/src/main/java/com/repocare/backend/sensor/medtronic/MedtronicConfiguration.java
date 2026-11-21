package com.repocare.backend.sensor.medtronic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Wires the Medtronic integration. Nothing here is created unless {@code repocare.medtronic.enabled=true}, so
 * deployments without the feature flag are unaffected. The bridge is reached only over its internal API with the
 * shared secret; it never receives Firebase tokens and has no access to Firestore.
 */
@Configuration
@ConditionalOnProperty(prefix = "repocare.medtronic", name = "enabled", havingValue = "true")
class MedtronicConfiguration {

    @Bean
    MedtronicSessionCipher medtronicSessionCipher(MedtronicProperties properties) {
        properties.validateForUse();
        return new MedtronicSessionCipher(properties.tokenKeys(), properties.tokenActiveKeyId(), new SecureRandom());
    }

    @Bean
    MedtronicSessionCodec medtronicSessionCodec(MedtronicSessionCipher cipher, ObjectMapper objectMapper) {
        return new MedtronicSessionCodec(cipher, objectMapper);
    }

    @Bean
    CareLinkBridgeClient careLinkBridgeClient(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            MedtronicProperties properties
    ) {
        properties.validateForUse();
        return new CareLinkBridgeClient(bridgeRestClient(restClientBuilder, properties), objectMapper);
    }

    /** Bounded, redirect-free client for the bridge that always sends the shared secret. */
    static RestClient bridgeRestClient(RestClient.Builder restClientBuilder, MedtronicProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.bridgeConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.bridgeReadTimeout());
        return restClientBuilder.clone()
                .baseUrl(properties.bridgeUrl())
                .requestFactory(requestFactory)
                .defaultHeader(CareLinkBridgeClient.TOKEN_HEADER, properties.bridgeToken())
                .build();
    }

    @Bean
    MedtronicOAuthService medtronicOAuthService(
            MedtronicProperties properties,
            CareLinkBridgeClient bridge,
            MedtronicSessionCodec codec,
            OAuthStateRepository stateRepository,
            ProviderConnectionRepository connectionRepository
    ) {
        return new MedtronicOAuthService(properties, bridge, codec, stateRepository, connectionRepository,
                new SecureRandom(), Clock.systemUTC());
    }

    @Bean
    MedtronicGlucoseService medtronicGlucoseService(
            MedtronicConnectionService connectionService,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            MedtronicProperties properties
    ) {
        return new MedtronicGlucoseService(connectionService, connectionRepository, sampleRepository, properties,
                Clock.systemUTC());
    }

    @Bean
    MedtronicConnectionService medtronicConnectionService(
            ProviderConnectionRepository connectionRepository,
            CareLinkBridgeClient bridge,
            MedtronicSessionCodec codec
    ) {
        return new MedtronicConnectionService(connectionRepository, bridge, codec, Clock.systemUTC());
    }
}
