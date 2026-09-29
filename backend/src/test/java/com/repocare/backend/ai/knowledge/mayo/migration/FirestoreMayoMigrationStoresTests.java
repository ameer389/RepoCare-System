package com.repocare.backend.ai.knowledge.mayo.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.api.core.SettableApiFuture;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class FirestoreMayoMigrationStoresTests {

    @Test
    void incompleteFutureTimesOutAndIsCancelled() {
        SettableApiFuture<String> future = SettableApiFuture.create();
        assertThatThrownBy(() -> FirestoreMayoMigrationStores.await(
                future, Duration.ofMillis(10), "TARGET_SCAN_FAILED"))
                .isInstanceOf(MayoBlueGreenMigration.TransientStoreFailure.class)
                .hasMessage("TARGET_SCAN_FAILED_TIMEOUT");
        assertThat(future.isCancelled()).isTrue();
    }

    @Test
    void permanentFutureFailureTerminatesClearly() {
        SettableApiFuture<String> future = SettableApiFuture.create();
        future.setException(new IllegalArgumentException("permanent"));
        assertThatThrownBy(() -> FirestoreMayoMigrationStores.await(
                future, Duration.ofSeconds(1), "TARGET_SCAN_FAILED"))
                .isInstanceOf(MayoBlueGreenMigration.MigrationFailure.class)
                .hasMessage("TARGET_SCAN_FAILED");
    }

    @Test
    void operationDeadlineIsBounded() {
        assertThatThrownBy(() -> FirestoreMayoMigrationStores.target(null, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FirestoreMayoMigrationStores.target(null, Duration.ofMinutes(6)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
