package com.repocare.backend.insight.knowledge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Report Insights knowledge base, loaded once at startup from {@value #RESOURCE_PATH}.
 * The file is generated from docs/REPORT_INSIGHTS_CONTENT.md (see backend/tools/report-insights).
 * A missing or invalid file stops startup. Error messages name keys only, never texts.
 */
@Component
public class BiomarkerInsightKnowledgeBase {

    static final String RESOURCE_PATH = "insights/biomarker-insights.json";

    private static final Logger LOGGER = LoggerFactory.getLogger(BiomarkerInsightKnowledgeBase.class);
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]+");
    private static final Set<String> ROOT_FIELDS = Set.of("version", "source", "shared", "biomarkers");
    private static final List<String> SHARED_FIELDS = List.of(
            "normal", "noFlag", "noDirectionText", "fallbackNote", "fallbackNormal", "fallbackOutside",
            "followUp", "sourceAttribution");
    private static final Set<String> ENTRY_FIELDS = Set.of("about", "low", "high", "sourcePages", "review");
    private static final Set<String> TEXT_FIELDS = Set.of("en", "ar");

    private final String version;
    private final String source;
    private final SharedInsightTexts shared;
    private final Map<String, BiomarkerInsightEntry> biomarkers;

    public BiomarkerInsightKnowledgeBase() {
        this(RESOURCE_PATH);
    }

    BiomarkerInsightKnowledgeBase(String resourcePath) {
        this(resourcePath, open(resourcePath));
    }

    BiomarkerInsightKnowledgeBase(String name, InputStream input) {
        JsonNode root = read(name, input);
        Parser parser = new Parser(name);
        parser.requireFields(root, "", ROOT_FIELDS);
        this.version = parser.text(root, "version");
        this.source = parser.text(root, "source");
        this.shared = parser.shared(parser.object(root, "shared"));
        this.biomarkers = parser.biomarkers(parser.object(root, "biomarkers"));
        LOGGER.info("Report Insights knowledge base loaded: version={}, entries={}", version, biomarkers.size());
    }

    public String version() {
        return version;
    }

    public String source() {
        return source;
    }

    public SharedInsightTexts shared() {
        return shared;
    }

    public Optional<BiomarkerInsightEntry> find(String code) {
        return Optional.ofNullable(code == null ? null : biomarkers.get(code));
    }

    /** All entries, in file order. */
    public List<BiomarkerInsightEntry> entries() {
        return List.copyOf(biomarkers.values());
    }

    private static InputStream open(String resourcePath) {
        ClassPathResource resource = new ClassPathResource(resourcePath);
        if (!resource.exists()) {
            throw new IllegalStateException("Report Insights knowledge base not found on classpath: " + resourcePath);
        }
        try {
            return resource.getInputStream();
        } catch (IOException exception) {
            throw new IllegalStateException("Report Insights knowledge base cannot be read: " + resourcePath);
        }
    }

    private static JsonNode read(String name, InputStream input) {
        try (InputStream stream = input) {
            JsonNode root = JSON.readTree(stream);
            if (root == null || !root.isObject()) {
                throw new IllegalStateException(invalid(name, "root must be a JSON object"));
            }
            return root;
        } catch (JsonProcessingException exception) {
            // The cause is not attached: Jackson messages can quote file content.
            var location = exception.getLocation();
            String where = location == null ? "" : " at line " + location.getLineNr() + ", column " + location.getColumnNr();
            throw new IllegalStateException(invalid(name, "malformed JSON" + where));
        } catch (IOException exception) {
            throw new IllegalStateException("Report Insights knowledge base cannot be read: " + name);
        }
    }

    private static String invalid(String name, String reason) {
        return "Report Insights knowledge base is invalid (" + name + "): " + reason + ".";
    }

    private static final class Parser {

        private final String name;

        private Parser(String name) {
            this.name = name;
        }

        private SharedInsightTexts shared(JsonNode node) {
            requireFields(node, "shared", Set.copyOf(SHARED_FIELDS));
            List<LocalizedText> texts = new ArrayList<>();
            for (String field : SHARED_FIELDS) {
                texts.add(localized(node.get(field), "shared." + field));
            }
            return new SharedInsightTexts(texts.get(0), texts.get(1), texts.get(2), texts.get(3),
                    texts.get(4), texts.get(5), texts.get(6), texts.get(7));
        }

        private Map<String, BiomarkerInsightEntry> biomarkers(JsonNode node) {
            if (node.isEmpty()) {
                throw fail("biomarkers must not be empty");
            }
            Map<String, BiomarkerInsightEntry> entries = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                String code = field.getKey();
                if (!CODE.matcher(code).matches()) {
                    throw fail("biomarker code must match " + CODE.pattern() + ": " + code);
                }
                entries.put(code, entry(code, field.getValue()));
            }
            return Collections.unmodifiableMap(entries);
        }

        private BiomarkerInsightEntry entry(String code, JsonNode node) {
            String path = "biomarkers." + code;
            if (node == null || !node.isObject()) {
                throw fail(path + " must be an object");
            }
            requireFields(node, path, ENTRY_FIELDS);
            return new BiomarkerInsightEntry(
                    code,
                    localized(node.get("about"), path + ".about"),
                    optionalLocalized(node.get("low"), path + ".low"),
                    optionalLocalized(node.get("high"), path + ".high"),
                    sourcePages(node.get("sourcePages"), path + ".sourcePages"),
                    review(node.get("review"), path + ".review"));
        }

        private LocalizedText optionalLocalized(JsonNode node, String path) {
            return node.isNull() ? null : localized(node, path);
        }

        private LocalizedText localized(JsonNode node, String path) {
            if (node == null || !node.isObject()) {
                throw fail(path + " must be an object with en and ar");
            }
            requireFields(node, path, TEXT_FIELDS);
            return new LocalizedText(text(node, "en", path), text(node, "ar", path));
        }

        private List<String> sourcePages(JsonNode node, String path) {
            if (!node.isArray()) {
                throw fail(path + " must be an array");
            }
            List<String> pages = new ArrayList<>();
            for (int index = 0; index < node.size(); index++) {
                JsonNode page = node.get(index);
                if (!page.isTextual() || page.asText().isBlank()) {
                    throw fail(path + "[" + index + "] must be non-blank text");
                }
                pages.add(page.asText());
            }
            return pages;
        }

        private InsightReviewStatus review(JsonNode node, String path) {
            if (node.isTextual()) {
                for (InsightReviewStatus status : InsightReviewStatus.values()) {
                    if (status.name().equals(node.asText())) {
                        return status;
                    }
                }
            }
            throw fail(path + " must be PENDING or REVIEWED");
        }

        private JsonNode object(JsonNode node, String field) {
            JsonNode child = node.get(field);
            if (child == null || !child.isObject()) {
                throw fail(field + " must be an object");
            }
            return child;
        }

        private String text(JsonNode node, String field) {
            return text(node, field, "");
        }

        private String text(JsonNode node, String field, String parent) {
            JsonNode value = node.get(field);
            if (value == null || !value.isTextual() || value.asText().isBlank()) {
                throw fail((parent.isEmpty() ? "" : parent + ".") + field + " must be non-blank text");
            }
            return value.asText();
        }

        private void requireFields(JsonNode node, String path, Set<String> expected) {
            String prefix = path.isEmpty() ? "" : path + ".";
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                if (!expected.contains(field.getKey())) {
                    throw fail("unknown field " + prefix + field.getKey());
                }
            }
            for (String field : expected.stream().sorted().toList()) {
                if (!node.has(field)) {
                    throw fail("missing field " + prefix + field);
                }
            }
        }

        private IllegalStateException fail(String reason) {
            return new IllegalStateException(invalid(name, reason));
        }
    }
}
