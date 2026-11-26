package com.repocare.backend.meal.notes;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.meal.FoodCategory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The Java table equals the approved table in shared/domain/meal-notes.md: version, biomarker names, sentences,
 * sources and every row (key, categories, conditions in order, English, Arabic, source). Edit the shared file first.
 */
class MealNotesTableParityTest {

    private static final Path SHARED = Path.of("..", "shared", "domain", "meal-notes.md");
    
     @org.junit.jupiter.api.BeforeAll
    static void requireSharedTable() {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                java.nio.file.Files.exists(java.nio.file.Path.of("../shared/domain/meal-notes.md")),
                "shared/ is not in the build context (Render Docker build); CI runs this test from the repo checkout");
    }

    @Test
    void versionMatches() throws IOException {
        Matcher version = Pattern.compile("\\*\\*Table version: (\\S+)\\*\\*").matcher(markdown());
        assertThat(version.find()).isTrue();
        assertThat(version.group(1)).isEqualTo(MealNotesTable.VERSION);
    }

    @Test
    void rowsMatch() throws IOException {
        List<String[]> rows = table("# Table", 8);
        assertThat(rows).hasSameSizeAs(MealNotesTable.ROWS);
        for (int i = 0; i < rows.size(); i++) {
            String[] cells = rows.get(i);
            MealNotesTable.Row row = MealNotesTable.ROWS.get(i);
            assertThat(cells[0]).as("row number").isEqualTo(Integer.toString(i + 1));
            assertThat(cells[1]).as("key").isEqualTo(row.key());
            assertThat(cells[2]).as(row.key() + " kind").isEqualTo(row.kind().name());
            assertThat(Arrays.stream(cells[3].split(",")).map(String::strip).map(FoodCategory::valueOf).toList())
                    .as(row.key() + " categories").isEqualTo(row.categories());
            assertThat(Arrays.stream(cells[4].split(";")).map(String::strip)
                    .map(condition -> condition.split(" "))
                    .map(parts -> new MealNotesTable.Condition(parts[0], parts[1])).toList())
                    .as(row.key() + " conditions").isEqualTo(row.conditions());
            assertThat(cells[5]).as(row.key() + " English").isEqualTo(row.en());
            assertThat(cells[6]).as(row.key() + " Arabic").isEqualTo(row.ar());
            assertThat(cells[7]).as(row.key() + " source").isEqualTo(row.source().name());
        }
    }

    @Test
    void biomarkerNamesMatch() throws IOException {
        List<String[]> rows = table("# Biomarkers", 3);
        assertThat(rows.stream().map(cells -> new MealNotesTable.BiomarkerName(cells[0], cells[1], cells[2])).toList())
                .isEqualTo(List.copyOf(MealNotesTable.BIOMARKERS.values()));
    }

    @Test
    void sentencesMatch() throws IOException {
        List<String[]> rows = table("# Sentences", 3);
        assertThat(rows.stream().map(cells -> new MealNotesTable.Sentence(cells[0], cells[1], cells[2])).toList())
                .isEqualTo(MealNotesTable.SENTENCES);
    }

    @Test
    void sourcesMatch() throws IOException {
        List<String[]> rows = table("# Sources", 4);
        assertThat(rows).hasSize(MealNotesTable.Source.values().length);
        for (String[] cells : rows) {
            MealNotesTable.Source source = MealNotesTable.Source.valueOf(cells[0]);
            assertThat(cells[1]).isEqualTo(source.en());
            assertThat(cells[2]).isEqualTo(source.ar());
        }
    }

    @Test
    void sharedTableIsMarkedApproved() throws IOException {
        assertThat(markdown()).contains("**Status: Approved by Ameer, 2026-11-26.**");
    }

    /** The data rows of the first Markdown table under the heading, each with exactly the expected cell count. */
    private static List<String[]> table(String heading, int columns) throws IOException {
        List<String> lines = Files.readAllLines(SHARED, StandardCharsets.UTF_8);
        int start = lines.indexOf(heading);
        assertThat(start).as(heading).isNotNegative();
        List<String[]> rows = new ArrayList<>();
        int seen = 0;
        for (int i = start + 1; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.startsWith("|")) {
                seen++;
                if (seen > 2) {
                    String[] cells = Arrays.stream(line.substring(1, line.length() - 1).split("\\|", -1))
                            .map(String::strip).toArray(String[]::new);
                    assertThat(cells).as(line).hasSize(columns);
                    rows.add(cells);
                }
            } else if (seen > 0) {
                break;
            }
        }
        return rows;
    }

    private static String markdown() throws IOException {
        return Files.readString(SHARED, StandardCharsets.UTF_8);
    }
}
