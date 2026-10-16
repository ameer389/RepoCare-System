package com.repocare.backend.insight.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.ClassPathResource;

/** Test fixtures built from the real knowledge base file. */
public final class TestKnowledgeBases {

    private static final ObjectMapper JSON = new ObjectMapper();

    private TestKnowledgeBases() {
    }

    /** The real knowledge base with one biomarker entry removed. */
    public static BiomarkerInsightKnowledgeBase withoutEntry(String code) {
        try (InputStream input = new ClassPathResource(BiomarkerInsightKnowledgeBase.RESOURCE_PATH).getInputStream()) {
            ObjectNode root = (ObjectNode) JSON.readTree(input);
            if (((ObjectNode) root.get("biomarkers")).remove(code) == null) {
                throw new IllegalArgumentException("No knowledge-base entry to remove: " + code);
            }
            return new BiomarkerInsightKnowledgeBase("without-" + code, new ByteArrayInputStream(JSON.writeValueAsBytes(root)));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
