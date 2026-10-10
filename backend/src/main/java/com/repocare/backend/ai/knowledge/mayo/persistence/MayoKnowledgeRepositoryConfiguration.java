package com.repocare.backend.ai.knowledge.mayo.persistence;

import com.google.cloud.firestore.Firestore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring wiring for the Mayo vector repository. Explicit evaluation, indexing and migration constructions pin
 * their own collection and do not go through this bean.
 */
@Configuration
public class MayoKnowledgeRepositoryConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(MayoKnowledgeRepositoryConfiguration.class);

    // Bean name kept from the former @Repository registration.
    @Bean
    FirestoreMayoVectorKnowledgeRepository firestoreMayoVectorKnowledgeRepository(
            Firestore firestore,
            MayoKnowledgeCollectionProperties properties
    ) {
        LOGGER.info("Mayo knowledge collection: {}", properties.collection().collectionName());
        return new FirestoreMayoVectorKnowledgeRepository(firestore, properties.collection());
    }
}
