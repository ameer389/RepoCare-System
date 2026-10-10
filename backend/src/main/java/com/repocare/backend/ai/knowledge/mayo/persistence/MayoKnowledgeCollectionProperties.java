package com.repocare.backend.ai.knowledge.mayo.persistence;

import com.repocare.backend.ai.knowledge.mayo.persistence.FirestoreMayoVectorKnowledgeRepository.CollectionIdentity;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Selects the Mayo knowledge collection used by the Spring-managed repository. An unknown value fails startup
 * through Spring Boot's binding failure report; there is no fallback.
 */
@ConfigurationProperties(prefix = "repocare.ai.mayo")
public record MayoKnowledgeCollectionProperties(CollectionIdentity collection) {

    public MayoKnowledgeCollectionProperties {
        if (collection == null) {
            collection = CollectionIdentity.PRODUCTION;
        }
    }
}
