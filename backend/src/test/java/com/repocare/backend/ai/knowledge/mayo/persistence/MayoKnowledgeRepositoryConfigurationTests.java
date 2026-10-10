package com.repocare.backend.ai.knowledge.mayo.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class MayoKnowledgeRepositoryConfigurationTests {

    private final Firestore firestore = mock(Firestore.class);

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class, MayoKnowledgeRepositoryConfiguration.class)
            .withBean(Firestore.class, () -> firestore);

    private final Logger logger = (Logger) LoggerFactory.getLogger(MayoKnowledgeRepositoryConfiguration.class);
    private final ListAppender<ILoggingEvent> logEvents = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void captureLogs() {
        // Other Spring tests in the same JVM may raise the root level; pin INFO for this logger.
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
        logEvents.start();
        logger.addAppender(logEvents);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logEvents);
        logger.setLevel(previousLevel);
    }

    @Test
    void applicationYmlDefaultIsVerifiedR2() {
        stubMissingChunk("mayoKnowledgeChunks_r2");

        // Loads application.yml so the REPOCARE_MAYO_COLLECTION placeholder default is what gets tested.
        contextRunner.withInitializer(new ConfigDataApplicationContextInitializer()).run(context -> {
            assertThat(context).hasNotFailed();
            context.getBean(MayoVectorKnowledgeRepository.class).findByChunkId("missing");
        });

        verify(firestore).collection("mayoKnowledgeChunks_r2");
        verify(firestore, never()).collection("mayoKnowledgeChunks");
        assertThat(logEvents.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Mayo knowledge collection: mayoKnowledgeChunks_r2");
    }

    @Test
    void productionRollbackSelectsOnlyLegacyCollection() {
        stubMissingChunk("mayoKnowledgeChunks");

        contextRunner.withPropertyValues("repocare.ai.mayo.collection=PRODUCTION").run(context -> {
            assertThat(context).hasNotFailed();
            context.getBean(MayoVectorKnowledgeRepository.class).findByChunkId("missing");
        });

        verify(firestore).collection("mayoKnowledgeChunks");
        verify(firestore, never()).collection("mayoKnowledgeChunks_r2");
        assertThat(logEvents.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Mayo knowledge collection: mayoKnowledgeChunks");
    }

    @Test
    void verifiedR2SelectsOnlyR2Collection() {
        stubMissingChunk("mayoKnowledgeChunks_r2");

        contextRunner.withPropertyValues("repocare.ai.mayo.collection=VERIFIED_R2").run(context -> {
            assertThat(context).hasNotFailed();
            context.getBean(MayoVectorKnowledgeRepository.class).findByChunkId("missing");
        });

        verify(firestore).collection("mayoKnowledgeChunks_r2");
        verify(firestore, never()).collection("mayoKnowledgeChunks");
        assertThat(logEvents.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Mayo knowledge collection: mayoKnowledgeChunks_r2");
    }

    @Test
    void invalidCollectionFailsStartup() {
        contextRunner.withPropertyValues("repocare.ai.mayo.collection=VERIFIED_R3").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .isInstanceOf(ConfigurationPropertiesBindException.class)
                    .hasStackTraceContaining("Failed to bind properties under 'repocare.ai.mayo.collection'")
                    .hasStackTraceContaining("VERIFIED_R3");
        });
        assertThat(logEvents.list).isEmpty();
    }

    private void stubMissingChunk(String collectionName) {
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot missingSnapshot = mock(DocumentSnapshot.class);
        when(firestore.collection(collectionName)).thenReturn(collection);
        when(collection.document("missing")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(missingSnapshot));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MayoKnowledgeCollectionProperties.class)
    static class PropertiesConfiguration {
    }
}
