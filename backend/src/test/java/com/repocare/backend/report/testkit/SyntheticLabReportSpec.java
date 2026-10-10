package com.repocare.backend.report.testkit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Synthetic lab report used only for local manual testing. Specs live in
 * {@code src/test/resources/health-summary-kit/specs} and never describe a real person.
 */
record SyntheticLabReportSpec(
        String id,
        String uploadReportType,
        String heading,
        List<Row> rows,
        List<DetectedReportType> expectedPanels,
        List<Expected> expected
) {

    static final String SPECS_RESOURCE = "health-summary-kit/specs";

    record Row(String name, String value, String unit, String reference) {
    }

    record Expected(String code, Double value, ValueComparator comparator, String flag) {
    }

    static List<SyntheticLabReportSpec> loadAll() {
        URL url = SyntheticLabReportSpec.class.getClassLoader().getResource(SPECS_RESOURCE);
        if (url == null) {
            throw new IllegalStateException("Missing test resource folder: " + SPECS_RESOURCE);
        }
        ObjectMapper mapper = new ObjectMapper();
        try (Stream<Path> files = Files.list(Path.of(url.toURI()))) {
            return files
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .map(path -> read(mapper, path))
                    .toList();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (URISyntaxException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static SyntheticLabReportSpec read(ObjectMapper mapper, Path path) {
        try {
            return mapper.readValue(path.toFile(), SyntheticLabReportSpec.class);
        } catch (IOException exception) {
            throw new UncheckedIOException("Invalid spec " + path.getFileName(), exception);
        }
    }
}
