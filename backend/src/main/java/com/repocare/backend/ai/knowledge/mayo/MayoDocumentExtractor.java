package com.repocare.backend.ai.knowledge.mayo;

import java.nio.file.Path;
import java.util.List;

public interface MayoDocumentExtractor {

    List<MayoPage> extract(Path pdfPath);
}
