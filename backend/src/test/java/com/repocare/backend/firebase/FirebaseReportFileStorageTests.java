package com.repocare.backend.firebase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Bucket;
import com.google.cloud.storage.Storage;
import com.repocare.backend.report.OriginalReportFile;
import com.repocare.backend.report.ReportFileNotFoundException;
import com.repocare.backend.report.ReportFileStorageException;
import com.repocare.backend.report.StoredReportFile;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirebaseReportFileStorageTests {

    private final Bucket bucket = mock(Bucket.class);
    private final Storage storage = mock(Storage.class);
    private final FirebaseReportFileStorage reportFileStorage = new FirebaseReportFileStorage(bucket);

    @Test
    void storeOriginalUsesLockedStoragePathAndPreservesMetadata() {
        when(bucket.getName()).thenReturn("bucket-name");
        when(bucket.getStorage()).thenReturn(storage);

        StoredReportFile stored = reportFileStorage.storeOriginal(new OriginalReportFile(
                "uid-123",
                "rep-123",
                "cbc.pdf",
                "application/pdf",
                "pdf".getBytes()));

        ArgumentCaptor<BlobInfo> blobInfoCaptor = ArgumentCaptor.forClass(BlobInfo.class);
        verify(storage).create(blobInfoCaptor.capture(), eq("pdf".getBytes()));
        BlobInfo blobInfo = blobInfoCaptor.getValue();
        assertThat(blobInfo.getName()).isEqualTo("users/uid-123/reports/rep-123/original");
        assertThat(blobInfo.getContentType()).isEqualTo("application/pdf");
        assertThat(blobInfo.getMetadata()).containsEntry("originalFileName", "cbc.pdf");
        assertThat(stored.storagePath()).isEqualTo("users/uid-123/reports/rep-123/original");
        assertThat(stored.fileName()).isEqualTo("cbc.pdf");
    }

    @Test
    void loadOriginalReturnsContentAndMetadata() {
        Blob blob = mock(Blob.class);
        when(bucket.get("users/uid-123/reports/rep-123/original")).thenReturn(blob);
        when(blob.exists()).thenReturn(true);
        when(blob.getMetadata()).thenReturn(java.util.Map.of("originalFileName", "cbc.pdf"));
        when(blob.getContentType()).thenReturn("application/pdf");
        when(blob.getContent()).thenReturn("pdf".getBytes());

        StoredReportFile file = reportFileStorage.loadOriginal("users/uid-123/reports/rep-123/original");

        assertThat(file.fileName()).isEqualTo("cbc.pdf");
        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(file.content()).containsExactly("pdf".getBytes());
    }

    @Test
    void missingObjectIsNotFoundForLoadAndSafeForDelete() {
        when(bucket.get("missing")).thenReturn(null);

        assertThatThrownBy(() -> reportFileStorage.loadOriginal("missing"))
                .isInstanceOf(ReportFileNotFoundException.class);

        reportFileStorage.deleteOriginal("missing");

        verify(bucket, times(2)).get("missing");
    }

    @Test
    void failedDeleteIsReportedAsStorageFailure() {
        Blob blob = mock(Blob.class);
        when(bucket.get("users/uid-123/reports/rep-123/original")).thenReturn(blob);
        when(blob.exists()).thenReturn(true);
        when(blob.delete()).thenReturn(false);

        assertThatThrownBy(() -> reportFileStorage.deleteOriginal("users/uid-123/reports/rep-123/original"))
                .isInstanceOf(ReportFileStorageException.class);
    }
}
