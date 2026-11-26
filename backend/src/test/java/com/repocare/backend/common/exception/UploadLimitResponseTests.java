package com.repocare.backend.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** MA-8: a meal upload over the multipart limit gets the same 413 body as one over the 5 MiB image limit. */
class UploadLimitResponseTests {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void mealUploadOverTheMultipartLimitUsesTheMealImageBody() {
        var response = handler.handlePayloadTooLarge(new MaxUploadSizeExceededException(6L * 1024 * 1024),
                new MockHttpServletRequest("POST", "/api/v1/meals/analyze"));

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getBody().message()).isEqualTo("Validation failed.");
        assertThat(response.getBody().errors()).singleElement().satisfies(error -> {
            assertThat(error.field()).isEqualTo("image");
            assertThat(error.message()).isEqualTo("Meal image exceeds 5 MiB.");
        });
    }

    @Test
    void otherUploadsKeepTheGeneric413Body() {
        var response = handler.handlePayloadTooLarge(new MaxUploadSizeExceededException(6L * 1024 * 1024),
                new MockHttpServletRequest("POST", "/api/v1/reports"));

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getBody().message()).isEqualTo("Uploaded file exceeds the maximum allowed size.");
        assertThat(response.getBody().errors()).isNull();
    }
}
