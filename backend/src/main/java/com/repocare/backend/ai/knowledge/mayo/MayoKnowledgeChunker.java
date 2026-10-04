package com.repocare.backend.ai.knowledge.mayo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MayoKnowledgeChunker {

    private final int maxWords;
    private final int overlapWords;

    public MayoKnowledgeChunker() {
        this(MayoIngestionDefaults.MAX_WORDS, MayoIngestionDefaults.OVERLAP_WORDS);
    }

    MayoKnowledgeChunker(int maxWords, int overlapWords) {
        if (maxWords < 1) {
            throw new IllegalArgumentException("maxWords must be positive.");
        }
        if (overlapWords < 0 || overlapWords >= maxWords) {
            throw new IllegalArgumentException("overlapWords must be non-negative and smaller than maxWords.");
        }
        this.maxWords = maxWords;
        this.overlapWords = overlapWords;
    }

    public List<MayoKnowledgeChunk> chunk(
            List<MayoTestBlock> testBlocks,
            MayoSourceDocument sourceDocument,
            String sourceVersion
    ) {
        List<MayoKnowledgeChunk> chunks = new ArrayList<>();
        for (MayoTestBlock testBlock : emptyIfNull(testBlocks)) {
            int sectionOccurrence = 0;
            for (MayoSection section : testBlock.sections()) {
                sectionOccurrence++;
                List<ChunkDraft> drafts = splitSection(section);
                for (int i = 0; i < drafts.size(); i++) {
                    ChunkDraft draft = drafts.get(i);
                    int chunkPart = i + 1;
                    String normalizedText = normalizeChunkText(draft.text());
                    String contentHash = MayoHashing.sha256(normalizedText);
                    String chunkId = chunkId(
                            sourceVersion,
                            sourceDocument,
                            testBlock,
                            section.section(),
                            sectionOccurrence,
                            chunkPart,
                            draft.pageStart(),
                            draft.pageEnd(),
                            contentHash);
                    chunks.add(new MayoKnowledgeChunk(
                            chunkId,
                            MayoKnowledgeSource.SOURCE,
                            sourceDocument,
                            sourceVersion,
                            testBlock.testId(),
                            testBlock.testName(),
                            section.section(),
                            chunkPart,
                            draft.pageStart(),
                            draft.pageEnd(),
                            null,
                            null,
                            normalizedText,
                            contentHash));
                }
            }
        }
        return List.copyOf(chunks);
    }

    private List<ChunkDraft> splitSection(MayoSection section) {
        if (wordCount(section.text()) <= maxWords) {
            return List.of(toDraft(section.lines().stream()
                    .filter(line -> !line.text().isBlank())
                    .map(line -> new TextUnit(line.text(), line.pageNumber()))
                    .toList()));
        }

        List<TextUnit> units = textUnits(section);
        if (units.isEmpty()) {
            return List.of();
        }

        List<ChunkDraft> drafts = new ArrayList<>();
        List<TextUnit> current = new ArrayList<>();
        int currentWords = 0;

        for (TextUnit unit : units) {
            int unitWords = wordCount(unit.text());
            if (!current.isEmpty() && currentWords + unitWords > maxWords) {
                drafts.add(toDraft(current));
                current = overlapFrom(current);
                currentWords = wordCount(current);
            }
            current.add(unit);
            currentWords += unitWords;
        }

        if (!current.isEmpty()) {
            drafts.add(toDraft(current));
        }
        return List.copyOf(drafts);
    }

    private List<TextUnit> textUnits(MayoSection section) {
        List<TextUnit> units = new ArrayList<>();
        for (MayoTextLine line : section.lines()) {
            String text = line.text().strip();
            if (text.isBlank()) {
                continue;
            }
            if (wordCount(text) <= maxTextUnitWords()) {
                units.add(new TextUnit(text, line.pageNumber()));
                continue;
            }
            units.addAll(splitOversizedLine(text, line.pageNumber()));
        }
        return units;
    }

    private List<TextUnit> splitOversizedLine(String text, int pageNumber) {
        List<TextUnit> units = new ArrayList<>();
        for (String sentence : text.split("(?<=[.!?])\\s+")) {
            String cleaned = sentence.strip();
            if (cleaned.isBlank()) {
                continue;
            }
            if (wordCount(cleaned) <= maxTextUnitWords()) {
                units.add(new TextUnit(cleaned, pageNumber));
            } else {
                units.addAll(splitWords(cleaned, pageNumber));
            }
        }
        return units;
    }

    private List<TextUnit> splitWords(String text, int pageNumber) {
        List<String> words = words(text);
        List<TextUnit> units = new ArrayList<>();
        int maxUnitWords = maxTextUnitWords();
        for (int start = 0; start < words.size(); start += maxUnitWords) {
            int end = Math.min(start + maxUnitWords, words.size());
            units.add(new TextUnit(String.join(" ", words.subList(start, end)), pageNumber));
        }
        return units;
    }

    private int maxTextUnitWords() {
        return overlapWords == 0 ? maxWords : maxWords - overlapWords;
    }

    private List<TextUnit> overlapFrom(List<TextUnit> previous) {
        if (overlapWords == 0) {
            return new ArrayList<>();
        }
        List<TextUnit> overlap = new ArrayList<>();
        int words = 0;
        for (int i = previous.size() - 1; i >= 0; i--) {
            TextUnit unit = previous.get(i);
            int unitWords = wordCount(unit.text());
            if (!overlap.isEmpty() && words + unitWords > overlapWords) {
                break;
            }
            if (unitWords > overlapWords) {
                overlap.add(0, tailWords(unit, overlapWords));
                break;
            }
            overlap.add(0, unit);
            words += unitWords;
        }
        if (wordCount(overlap) == wordCount(previous)) {
            return new ArrayList<>();
        }
        return overlap;
    }

    private TextUnit tailWords(TextUnit unit, int maxTailWords) {
        List<String> words = words(unit.text());
        int start = Math.max(0, words.size() - maxTailWords);
        return new TextUnit(String.join(" ", words.subList(start, words.size())), unit.pageNumber());
    }

    private ChunkDraft toDraft(List<TextUnit> units) {
        String text = units.stream()
                .map(TextUnit::text)
                .reduce((first, second) -> first + "\n" + second)
                .orElse("");
        int pageStart = units.stream()
                .map(TextUnit::pageNumber)
                .min(Comparator.naturalOrder())
                .orElseThrow();
        int pageEnd = units.stream()
                .map(TextUnit::pageNumber)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        return new ChunkDraft(text, pageStart, pageEnd);
    }

    private String normalizeChunkText(String text) {
        return text.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\t\\x0B\\f ]{2,}", " ")
                .strip();
    }

    private String chunkId(
            String sourceVersion,
            MayoSourceDocument sourceDocument,
            MayoTestBlock testBlock,
            String section,
            int sectionOccurrence,
            int chunkPart,
            int pageStart,
            int pageEnd,
            String contentHash
    ) {
        String testIdentity = testBlock.testId() == null ? testBlock.testName() : testBlock.testId();
        String identity = sourceVersion + "\n"
                + sourceDocument.name() + "\n"
                + testIdentity + "\n"
                + section + "\n"
                + sectionOccurrence + "\n"
                + chunkPart + "\n"
                + pageStart + "\n"
                + pageEnd + "\n"
                + contentHash;
        return "mayo_" + MayoHashing.sha256(identity);
    }

    private int wordCount(List<TextUnit> units) {
        return units.stream().mapToInt(unit -> wordCount(unit.text())).sum();
    }

    private int wordCount(String text) {
        return words(text).size();
    }

    private List<String> words(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(text.strip().split("\\s+"));
    }

    private <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record TextUnit(String text, int pageNumber) {
    }

    private record ChunkDraft(String text, int pageStart, int pageEnd) {
    }
}
