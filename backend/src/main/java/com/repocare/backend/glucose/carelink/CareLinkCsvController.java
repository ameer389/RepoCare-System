package com.repocare.backend.glucose.carelink;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * {@code POST /api/v1/glucose/imports/carelink-csv} (shared/api-contracts/glucose.md). Registered only when
 * {@code repocare.glucose.carelink-csv.enabled=true}. Requires a Firebase ID token; the data belongs to that user.
 *
 * <p>The upload is read into memory (bounded) and never stored; Spring deletes the servlet's temporary part when the
 * request ends. The file name is used only to check the extension and is never logged or stored.
 */
@RestController
@RequestMapping(CareLinkCsvController.PATH)
@ConditionalOnProperty(prefix = "repocare.glucose.carelink-csv", name = "enabled", havingValue = "true")
public class CareLinkCsvController {

    public static final String PATH = "/api/v1/glucose/imports/carelink-csv";
    static final String ERROR_FIELD = "carelinkCsv";

    /** Content types a phone or browser may send for a .csv file. Anything else is refused. */
    private static final Set<String> CSV_TYPES = Set.of("text/csv", "text/plain", "application/csv",
            "text/comma-separated-values", "application/vnd.ms-excel", "application/octet-stream");

    private final CareLinkCsvImportService service;
    private final CareLinkCsvProperties properties;

    public CareLinkCsvController(CareLinkCsvImportService service, CareLinkCsvProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @PostMapping
    ResponseEntity<ApiResponse<ImportResponse>> importCsv(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(name = "file", required = false) MultipartFile file,
            @RequestParam(name = "timeZone", required = false) String timeZone,
            @RequestParam(name = "confirmTimeZoneChange", required = false) String confirmTimeZoneChange
    ) {
        byte[] bytes = read(file);
        ImportResponse response = service.importExport(principal.uid(), bytes, timeZone,
                "true".equals(confirmTimeZoneChange));
        if ("PARTIAL_FAILURE".equals(response.result())) {
            // Not a success: the counts show what is missing; the same file can be imported again.
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore())
                    .body(new ApiResponse<>(false, Kind.STORAGE_FAILURE.message(), response,
                            List.of(new ApiError(ERROR_FIELD, Kind.STORAGE_FAILURE.name())), Instant.now()));
        }
        String message = "ALREADY_IMPORTED".equals(response.result())
                ? "This export was already imported. Nothing new was added." : "CareLink CSV imported.";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(message, response));
    }

    private byte[] read(MultipartFile file) {
        if (file == null) {
            throw new CareLinkCsvException(Kind.MISSING_FILE);
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.trim().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new CareLinkCsvException(Kind.UNSUPPORTED_FILE_TYPE);
        }
        String type = file.getContentType();
        if (type != null && !type.isBlank()
                && !CSV_TYPES.contains(type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT))) {
            throw new CareLinkCsvException(Kind.UNSUPPORTED_FILE_TYPE);
        }
        if (file.isEmpty()) {
            throw new CareLinkCsvException(Kind.EMPTY_FILE);
        }
        if (file.getSize() > properties.maxFileBytes()) {
            throw new CareLinkCsvException(Kind.FILE_TOO_LARGE);
        }
        try (InputStream in = file.getInputStream()) {
            byte[] bytes = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, properties.maxFileBytes() + 1));
            if (bytes.length > properties.maxFileBytes()) {
                throw new CareLinkCsvException(Kind.FILE_TOO_LARGE);
            }
            return bytes;
        } catch (IOException unreadable) {
            throw new CareLinkCsvException(Kind.MALFORMED_CSV);
        }
    }

    @ExceptionHandler(CareLinkCsvException.class)
    ResponseEntity<ApiResponse<Void>> handle(CareLinkCsvException exception) {
        List<ApiError> errors = new ArrayList<>();
        errors.add(new ApiError(ERROR_FIELD, exception.kind().name()));
        if (exception.previousTimeZone() != null) {
            errors.add(new ApiError("previousTimeZone", exception.previousTimeZone()));
        }
        return ResponseEntity.status(exception.kind().status()).cacheControl(CacheControl.noStore())
                .body(ApiResponse.failure(exception.getMessage(), errors));
    }
}
