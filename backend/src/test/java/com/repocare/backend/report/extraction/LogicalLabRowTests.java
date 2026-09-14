package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.repocare.backend.report.extraction.LogicalLabRow.AssociationStatus;
import com.repocare.backend.report.extraction.LogicalLabRow.Role;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class LogicalLabRowTests {
    @Test void evidenceIsDeeplyImmutableAndOptionalTextCanBeAbsent() {
        List<String> ids = new ArrayList<>(List.of("source-1"));
        EnumMap<Role, List<String>> evidence = new EnumMap<>(Role.class);
        evidence.put(Role.LABEL, ids);
        LogicalLabRow row = new LogicalLabRow("row-1", 1, "region-1", 1, "Example", "14", null, null, null,
                evidence, AssociationStatus.RELIABLE, List.of());
        ids.clear();
        evidence.clear();
        assertThat(row.sourceIdsByRole().get(Role.LABEL)).containsExactly("source-1");
        assertThat(row.unitText()).isEmpty();
        assertThat(row.referenceText()).isEmpty();
        assertThatThrownBy(() -> row.sourceIdsByRole().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> row.sourceIdsByRole().get(Role.LABEL).clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
