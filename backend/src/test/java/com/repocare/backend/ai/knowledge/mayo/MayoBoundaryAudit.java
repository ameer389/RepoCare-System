package com.repocare.backend.ai.knowledge.mayo;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Manual local-only PDF audit. No Spring, credentials, network, embedding or persistence dependency. */
public final class MayoBoundaryAudit {
    private static final ObjectMapper JSON = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !args[0].matches("[a-z0-9-]{1,30}")) {
            throw new IllegalArgumentException("Usage: <audit-label> <standard.pdf> <interpretive.pdf>");
        }
        Path output = Path.of("target", "mayo-audit-" + args[0]);
        if (args[0].equals("baseline") && Files.exists(output.resolve("expected-chunks.json"))) {
            throw new IllegalStateException("Refusing to overwrite the saved old-parser baseline.");
        }
        Files.createDirectories(output);
        List<MayoKnowledgeChunk> all = new ArrayList<>();
        List<Map<String, Object>> summaries = new ArrayList<>();
        Map<String, String> standardNames = new TreeMap<>();
        List<Map<String, String>> divergences = new ArrayList<>();
        for (MayoSourceDocument source : MayoSourceDocument.values()) {
            Path pdf = Path.of(args[source == MayoSourceDocument.STANDARD ? 1 : 2]);
            String digest;
            try (var input = Files.newInputStream(pdf)) {
                var hash = MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[65536];
                for (int n; (n = input.read(buffer)) >= 0;) hash.update(buffer, 0, n);
                digest = HexFormat.of().formatHex(hash.digest());
            }
            // Extraction implementation changed: never reuse the original positional-only cache.
            Path cache = Path.of("target", "mayo-pages-layout-v3-" + digest + ".json");
            List<MayoPage> pages;
            if (Files.exists(cache)) {
                pages = Arrays.asList(JSON.readValue(cache.toFile(), MayoPage[].class));
            } else {
                System.out.println("Extracting local " + source + " PDF");
                pages = new PdfBoxMayoDocumentExtractor().extract(pdf);
                JSON.writeValue(cache.toFile(), pages);
            }
            var cleaned = new MayoPageCleaner().cleanPages(pages);
            List<Map<String, Object>> footerFindings = new ArrayList<>();
            for (var page : pages) for (String line : page.text().split("\n")) {
                if (line.contains("mayocliniclabs.com") && line.contains("Page") && !line.startsWith("Current as of ")) {
                    String remainder = MayoPageCleaner.footerRemainder(line);
                    footerFindings.add(Map.of("page", page.pageNumber(), "sourceDocument", source,
                            "rawLine", line.substring(0, Math.min(240, line.length())), "retained", remainder,
                            "status", remainder.isBlank() ? "UNRESOLVED_FOOTER_WARNING" : "IDENTITY_RECOVERED"));
                }
            }
            JSON.writeValue(output.resolve(source + "-footers.json").toFile(), footerFindings);
            var blocks = new MayoTestBoundaryDetector().detectTests(cleaned, source);
            var candidates = new MayoTestBoundaryDetector().auditCandidates(cleaned, source);
            var inventory = contentOrderInventory(pdf, digest, candidates, source);
            JSON.writeValue(output.resolve(source + "-content-order-inventory.json").toFile(), inventory);
            List<Map<String, Object>> diagnostics = new ArrayList<>();
            String owner = "PREAMBLE";
            for (var candidate : candidates) {
                if (candidate.accepted()) owner = candidate.testId();
                // Low-signal abbreviations/prose are counted separately, not called corrupt boundaries.
                if (candidate.accepted() || candidate.catalogNumber() != null || candidate.heading() != null) {
                    diagnostics.add(Map.of("candidate", candidate, "accepted", candidate.accepted(),
                            "containingTestId", owner, "sourceDocument", source));
                }
            }
            JSON.writeValue(output.resolve(source + "-candidates.json").toFile(), diagnostics);
            for (var block : blocks) {
                String normalized = block.testName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                if (source == MayoSourceDocument.STANDARD) standardNames.put(block.testId(), normalized);
                else if (standardNames.containsKey(block.testId()) && !standardNames.get(block.testId()).equals(normalized)) {
                    divergences.add(Map.of("testId", block.testId(), "standardNormalized", standardNames.get(block.testId()),
                            "interpretiveName", block.testName()));
                }
            }
            var sectioned = new MayoSectionDetector().detectSections(blocks, source);
            String version = source == MayoSourceDocument.STANDARD ? "2026-09-04-0055-CDT" : "2026-09-04-0052-CDT";
            var chunks = new MayoKnowledgeChunker().chunk(sectioned, source, version);
            all.addAll(chunks);
            JSON.writeValue(output.resolve(source + "-blocks.json").toFile(), blocks);
            var summary = new LinkedHashMap<String, Object>();
            summary.put("sourceDocument", source);
            summary.put("pdfSha256", digest);
            summary.put("pages", pages.size());
            summary.put("tests", blocks.size());
            summary.put("chunks", chunks.size());
            summary.put("independentContentOrderHeaders", inventory.size());
            summary.put("contentOrderIdentityWarnings", inventory.stream().filter(c -> !Boolean.TRUE.equals(c.get("matched"))).count());
            summary.put("contentOrderTitleWarnings", inventory.stream().filter(c -> !Boolean.TRUE.equals(c.get("titleMatched"))).count());
            Set<String> inventoried = new HashSet<>();
            inventory.forEach(c -> inventoried.add(c.get("testId") + ":" + c.get("catalogNumber")));
            summary.put("acceptedOutsideContentOrderInventory", candidates.stream().filter(c -> c.accepted()
                    && !inventoried.contains(c.testId() + ":" + c.catalogNumber())).toList());
            summary.put("duplicateTestIds", blocks.size() - blocks.stream().map(MayoTestBlock::testId).distinct().count());
            var findings = validate(chunks);
            summary.put("invariantErrors", findings.stream().filter(f -> !f.contains("WARNING")).toList());
            summary.put("invariantWarnings", findings.stream().filter(f -> f.contains("WARNING")).toList());
            summary.put("recoveredFooterIdentities", footerFindings.stream().filter(f -> f.get("status").equals("IDENTITY_RECOVERED")).count());
            summary.put("unresolvedFooterWarnings", footerFindings.stream().filter(f -> f.get("status").equals("UNRESOLVED_FOOTER_WARNING")).count());
            summary.put("rejectedCodeLikeCandidates", candidates.stream().filter(c -> !c.accepted()).count());
            summary.put("boundaryWarnings", candidates.stream().filter(c -> !c.accepted()
                    && (c.catalogNumber() != null || c.heading() != null)).count());
            var flattened = blocks.stream().flatMap(b -> b.lines().stream()).toList();
            var lines = MayoTestBoundaryDetector.toLines(cleaned);
            int first = candidates.stream().filter(MayoTestBoundaryDetector.HeaderCandidate::accepted)
                    .mapToInt(MayoTestBoundaryDetector.HeaderCandidate::startLineIndex).findFirst().orElse(lines.size());
            summary.put("lineOwnershipPass", flattened.equals(lines.subList(first, lines.size())));
            summary.put("preambleLines", first);
            summary.put("monotonicPages", java.util.stream.IntStream.range(1, flattened.size())
                    .allMatch(i -> flattened.get(i).pageNumber() >= flattened.get(i - 1).pageNumber()));
            summary.put("sectionLineOwnershipPass", java.util.stream.IntStream.range(0, blocks.size()).allMatch(i ->
                    sectioned.get(i).sections().stream().flatMap(s -> s.lines().stream()).toList().equals(blocks.get(i).lines())));
            var orphanCatalogs = orphanCatalogs(lines, candidates, source);
            JSON.writeValue(output.resolve(source + "-orphan-catalog-warnings.json").toFile(), orphanCatalogs);
            summary.put("orphanCatalogWarnings", orphanCatalogs.size());
            summaries.add(summary);
            System.out.println(source + ": pages=" + pages.size() + ", tests=" + blocks.size() + ", chunks=" + chunks.size()
                    + ", boundaryWarnings=" + summary.get("boundaryWarnings") + ", invariantFindings=" + validate(chunks).size());
        }
        JSON.writeValue(output.resolve("expected-chunks.json").toFile(), all);
        JSON.writerWithDefaultPrettyPrinter().writeValue(output.resolve("summary.json").toFile(), summaries);
        JSON.writerWithDefaultPrettyPrinter().writeValue(output.resolve("cross-document-name-warnings.json").toFile(), divergences);
        Path baseline = Path.of("target", "mayo-audit-baseline", "expected-chunks.json");
        if (!args[0].equals("baseline") && Files.exists(baseline)) {
            compare(output, Arrays.asList(JSON.readValue(baseline.toFile(), MayoKnowledgeChunk[].class)), all);
        }
        System.out.println("Total local chunks: " + all.size() + "; duplicate IDs: "
                + (all.size() - all.stream().map(MayoKnowledgeChunk::chunkId).distinct().count()));
        if (validate(all).stream().anyMatch(f -> !f.contains("WARNING")) || summaries.stream().anyMatch(s ->
                !Boolean.TRUE.equals(s.get("lineOwnershipPass")) || !Boolean.TRUE.equals(s.get("sectionLineOwnershipPass"))
                || !Boolean.TRUE.equals(s.get("monotonicPages")))) {
            throw new IllegalStateException("Corpus invariant failure; inspect target audit reports.");
        }
    }

    static List<String> validate(List<MayoKnowledgeChunk> chunks) {
        Set<String> ids = new HashSet<>();
        Set<List<Object>> tuples = new HashSet<>();
        List<String> errors = new ArrayList<>();
        for (var c : chunks) {
            if (!ids.add(c.chunkId())) errors.add("DUPLICATE_ID:" + c.chunkId());
            if (c.source() == null || c.sourceDocument() == null || c.sourceVersion() == null || c.sourceVersion().isBlank()
                    || c.testId() == null || c.testId().isBlank() || c.testName() == null || c.testName().isBlank() || c.section() == null || c.section().isBlank()
                    || c.text() == null || c.text().isBlank() || c.pageStart() < 1 || c.pageEnd() < c.pageStart()
                    || c.chunkPart() < 1) { errors.add("INVALID_METADATA:" + c.chunkId()); continue; }
            String normalized = c.text().replace("\r\n", "\n").replace('\r', '\n')
                    .replaceAll("[\\t\\x0B\\f ]{2,}", " ").strip();
            if (!MayoHashing.sha256(normalized).equals(c.contentHash())) errors.add("HASH_MISMATCH:" + c.chunkId());
            // Chunk IDs also include section occurrence; identical visible tuples are diagnostic, not proof of corruption.
            var tuple = Arrays.<Object>asList(c.sourceDocument(), c.sourceVersion(), c.testId(), c.section(),
                    c.chunkPart(), c.pageStart(), c.pageEnd(), c.contentHash());
            if (!tuples.add(tuple)) errors.add("DUPLICATE_VISIBLE_TUPLE_WARNING:" + c.chunkId());
        }
        return List.copyOf(errors);
    }

    /** Independent cross-check using PDF content order, not positional extraction or the production recognizer. */
    private static List<Map<String, Object>> contentOrderInventory(Path pdf, String digest,
            List<MayoTestBoundaryDetector.HeaderCandidate> accepted, MayoSourceDocument source) throws Exception {
        Path cache = Path.of("target", "mayo-content-order-" + digest + ".json");
        List<MayoPage> rawPages = new ArrayList<>();
        if (Files.exists(cache)) rawPages = Arrays.asList(JSON.readValue(cache.toFile(), MayoPage[].class));
        else {
            try (var document = org.apache.pdfbox.Loader.loadPDF(pdf.toFile())) {
                var stripper = new org.apache.pdfbox.text.PDFTextStripper();
                stripper.setSortByPosition(false);
                for (int page = 1; page <= document.getNumberOfPages(); page++) {
                    stripper.setStartPage(page); stripper.setEndPage(page);
                    rawPages.add(new MayoPage(page, stripper.getText(document)));
                }
            }
            JSON.writeValue(cache.toFile(), rawPages);
        }
        var lines = MayoTestBoundaryDetector.toLines(rawPages).stream()
                .map(l -> new MayoTextLine(l.text().replaceFirst("Current as of .*?mayocliniclabs\\.com\\s+Page\\s+\\d{1,5}", "").strip(), l.pageNumber()))
                .filter(l -> !l.text().isBlank()).toList();
        Map<String, String> identities = new HashMap<>();
        accepted.stream().filter(MayoTestBoundaryDetector.HeaderCandidate::accepted)
                .forEach(c -> identities.put(c.testId() + ":" + c.catalogNumber(), c.testName()));
        List<Map<String, Object>> inventory = new ArrayList<>();
        for (int i = 0; i + 2 < lines.size(); i++) {
            String id = lines.get(i).text(), catalog = lines.get(i + 1).text();
            if (!id.matches("[A-Z0-9][A-Z0-9_/-]{1,9}") || !id.matches(".*[A-Z].*") || !catalog.matches("\\d{2,8}")) continue;
            List<String> name = new ArrayList<>();
            for (int j = i + 2; j < Math.min(lines.size(), i + 8); j++) {
                String line = lines.get(j).text();
                if (line.matches("(?i)(Specimen Requirements|Clinical Information|Reference Values|Transport Temperature|Useful For|Interpretation|Clinical References|CPT Code Information):.*")) {
                    if (!name.isEmpty()) inventory.add(Map.of("sourceDocument", source, "page", lines.get(i).pageNumber(),
                            "testId", id, "catalogNumber", catalog, "nameLines", name,
                            "matched", identities.containsKey(id + ":" + catalog),
                            "titleMatched", normalizeTitle(String.join(" ", name)).equals(normalizeTitle(identities.get(id + ":" + catalog))), "reason", "INDEPENDENT_CONTENT_ORDER_CANDIDATE"));
                    break;
                }
                if (line.matches("[A-Z0-9][A-Z0-9_/-]{1,9}") && j + 1 < lines.size()
                        && lines.get(j + 1).text().matches("\\d{2,8}")) break;
                if (line.startsWith("Specimen Minimum Volume:")) continue;
                if (line.endsWith(":")) break;
                name.add(line.substring(0, Math.min(240, line.length())));
            }
        }
        return inventory;
    }

    private static String normalizeTitle(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** Independent numeric/heading scan catches probable headers outside the recognizer's ID grammar. */
    private static List<Map<String, Object>> orphanCatalogs(List<MayoTextLine> lines,
            List<MayoTestBoundaryDetector.HeaderCandidate> candidates, MayoSourceDocument source) {
        boolean[] identity = new boolean[lines.size()];
        var accepted = candidates.stream().filter(MayoTestBoundaryDetector.HeaderCandidate::accepted).toList();
        for (var c : accepted) Arrays.fill(identity, c.startLineIndex(), c.endLineIndex() + 1, true);
        List<Map<String, Object>> warnings = new ArrayList<>();
        String owner = "PREAMBLE";
        int next = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (next < accepted.size() && accepted.get(next).startLineIndex() == i) owner = accepted.get(next++).testId();
            if (identity[i]) continue;
            var number = java.util.regex.Pattern.compile("^(\\d{2,8})(?:\\s+(.*))?$").matcher(lines.get(i).text());
            if (!number.matches()) continue;
            String tail = number.group(2) == null ? "" : number.group(2);
            boolean crossesAcceptedIdentity = false;
            StringBuilder following = new StringBuilder(tail);
            for (int j = i + 1; j < Math.min(lines.size(), i + 5); j++) {
                if (identity[j]) { crossesAcceptedIdentity = true; break; }
                following.append('\n').append(lines.get(j).text());
            }
            if (crossesAcceptedIdentity) continue;
            String nearby = following.toString();
            if (!nearby.matches("(?is).*(?:Clinical Information|Reference Values|Specimen Requirements|Transport Temperature):.*")) continue;
            warnings.add(Map.of("sourceDocument", source, "page", lines.get(i).pageNumber(), "lineIndex", i,
                    "containingTestId", owner, "reason", "UNOWNED_CATALOG_NEAR_HEADING_WARNING",
                    "rawLines", lines.subList(Math.max(0, i - 2), Math.min(lines.size(), i + 3)).stream()
                            .map(l -> l.text().substring(0, Math.min(240, l.text().length()))).toList()));
        }
        return warnings;
    }

    /** Local snapshot reconciliation only. It cannot read, write, or validate Firestore/vector contents. */
    static void compare(Path output, List<MayoKnowledgeChunk> before, List<MayoKnowledgeChunk> after) throws Exception {
        Map<String, MayoKnowledgeChunk> old = new TreeMap<>(), current = new TreeMap<>();
        before.forEach(c -> old.put(c.chunkId(), c));
        after.forEach(c -> current.put(c.chunkId(), c));
        var formatter = new com.repocare.backend.ai.embedding.MayoEmbeddingInputFormatter();
        Set<String> inputs = new HashSet<>(), texts = new HashSet<>();
        before.forEach(c -> { inputs.add(c.sourceDocument() + ":" + MayoHashing.sha256(formatter.formatDocument(c)));
            texts.add(c.sourceDocument() + ":" + c.contentHash()); });
        List<Map<String, Object>> changes = new ArrayList<>();
        Set<String> affectedTests = new TreeSet<>(), affectedPages = new TreeSet<>();
        int unchanged = 0, conflicts = 0, sameIdChangedInput = 0, newIds = 0, staleIds = 0, reusableInput = 0, changedInputSameText = 0;
        for (var c : after) {
            if (old.containsKey(c.chunkId())) {
                if (c.equals(old.get(c.chunkId()))) unchanged++;
                else {
                    conflicts++;
                    var previous = old.get(c.chunkId());
                    boolean inputChanged = !formatter.formatDocument(previous).equals(formatter.formatDocument(c));
                    if (inputChanged) sameIdChangedInput++;
                    changes.add(Map.of("kind", "SAME_ID_METADATA_CHANGED", "chunkId", c.chunkId(),
                            "sourceDocument", c.sourceDocument(), "testId", c.testId(),
                            "oldTestName", previous.testName(), "newTestName", c.testName(),
                            "embeddingInputChanged", inputChanged));
                    affectedTests.add(c.sourceDocument() + ":" + c.testId());
                    for (var version : List.of(previous, c))
                        for (int p = version.pageStart(); p <= version.pageEnd(); p++)
                            affectedPages.add(c.sourceDocument() + ":" + p);
                }
                continue;
            }
            newIds++;
            String inputHash = MayoHashing.sha256(formatter.formatDocument(c));
            boolean sameInput = inputs.contains(c.sourceDocument() + ":" + inputHash);
            boolean sameText = texts.contains(c.sourceDocument() + ":" + c.contentHash());
            if (sameInput) reusableInput++;
            if (sameText && !sameInput) changedInputSameText++;
            changes.add(Map.of("kind", "NEW_EXPECTED", "chunkId", c.chunkId(), "sourceDocument", c.sourceDocument(),
                    "testId", c.testId(), "contentHash", c.contentHash(), "embeddingInputHash", inputHash,
                    "oldInputMatch", sameInput, "oldTextMatch", sameText));
            affectedTests.add(c.sourceDocument() + ":" + c.testId());
            for (int p = c.pageStart(); p <= c.pageEnd(); p++) affectedPages.add(c.sourceDocument() + ":" + p);
        }
        for (var c : before) if (!current.containsKey(c.chunkId())) {
            staleIds++;
            changes.add(Map.of("kind", "OLD_NO_LONGER_EXPECTED", "chunkId", c.chunkId(), "sourceDocument", c.sourceDocument(), "testId", c.testId()));
            affectedTests.add(c.sourceDocument() + ":" + c.testId());
            for (int p = c.pageStart(); p <= c.pageEnd(); p++) affectedPages.add(c.sourceDocument() + ":" + p);
        }
        var summary = new LinkedHashMap<String, Object>();
        summary.put("comparison", "LOCAL_RECONSTRUCTION_NOT_LIVE_FIRESTORE_VERIFICATION");
        summary.put("baselineChunks", before.size()); summary.put("correctedChunks", after.size());
        summary.put("unchangedIdsAndMetadata", unchanged); summary.put("sameIdMetadataChanges", conflicts);
        summary.put("sameIdEmbeddingInputChanges", sameIdChangedInput);
        summary.put("retainedChunkIds", unchanged + conflicts);
        summary.put("newExpectedIds", newIds); summary.put("oldIdsNoLongerExpected", staleIds);
        summary.put("newIdsWithSamePreparedInput", reusableInput);
        summary.put("newIdsWithSameTextButDifferentPreparedInput", changedInputSameText);
        summary.put("newIdsWithoutOldPreparedInput", newIds - reusableInput);
        summary.put("reuseCaveat", "Input-match candidates only. Model, dimensions, embedding task/configuration and actual stored vectors still require verification. ContentHash alone is insufficient.");
        summary.put("affectedTests", affectedTests); summary.put("affectedPages", affectedPages);
        JSON.writerWithDefaultPrettyPrinter().writeValue(output.resolve("baseline-comparison.json").toFile(), summary);
        JSON.writeValue(output.resolve("local-reconciliation-manifest.json").toFile(), changes);
    }
}
