package com.repocare.backend.firebase;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Bucket;
import com.google.cloud.storage.StorageException;
import com.repocare.backend.report.OriginalReportFile;
import com.repocare.backend.report.ReportFileNotFoundException;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.report.ReportFileStorageException;
import com.repocare.backend.report.StoredReportFile;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class FirebaseReportFileStorage implements ReportFileStorage {

    private static final String ORIGINAL_FILE_NAME_METADATA = "originalFileName";

    private final Bucket bucket;

    public FirebaseReportFileStorage(Bucket bucket) {
        this.bucket = bucket;
    }

    @Override
    public StoredReportFile storeOriginal(OriginalReportFile file) {
        String storagePath = storagePath(file.uid(), file.reportId());
        try {
            BlobInfo blobInfo = BlobInfo.newBuilder(bucket.getName(), storagePath)
                    .setContentType(file.contentType())
                    .setMetadata(Map.of(ORIGINAL_FILE_NAME_METADATA, file.fileName()))
                    .build();
            bucket.getStorage().create(blobInfo, file.content());
            return new StoredReportFile(storagePath, file.fileName(), file.contentType(), file.content());
        } catch (StorageException exception) {
            throw new ReportFileStorageException("Failed to store original medical report file.", exception);
        }
    }

    @Override
    public StoredReportFile loadOriginal(String storagePath) {
        try {
            Blob blob = bucket.get(storagePath);
            if (blob == null || !blob.exists()) {
                throw new ReportFileNotFoundException();
            }
            String fileName = blob.getMetadata() == null ? null : blob.getMetadata().get(ORIGINAL_FILE_NAME_METADATA);
            return new StoredReportFile(storagePath, fileName, blob.getContentType(), blob.getContent());
        } catch (ReportFileNotFoundException exception) {
            throw exception;
        } catch (StorageException exception) {
            throw new ReportFileStorageException("Failed to load original medical report file.", exception);
        }
    }

    @Override
    public void deleteOriginal(String storagePath) {
        try {
            Blob blob = bucket.get(storagePath);
            if (blob == null || !blob.exists()) {
                return;
            }
            if (!blob.delete()) {
                throw new ReportFileStorageException("Failed to delete original medical report file.");
            }
        } catch (StorageException exception) {
            throw new ReportFileStorageException("Failed to delete original medical report file.", exception);
        }
    }

    private String storagePath(String uid, String reportId) {
        return "users/%s/reports/%s/original".formatted(uid, reportId);
    }
}
