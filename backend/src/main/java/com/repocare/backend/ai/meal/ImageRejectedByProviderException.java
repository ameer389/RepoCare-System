package com.repocare.backend.ai.meal;

import com.repocare.backend.ai.AiProviderException;

/**
 * The vision provider rejected the image itself (HTTP 400 naming the image: unreadable, too large, too many pixels).
 * The client's input is at fault, so Meal Analysis answers 400 instead of the AI 500 (MA-3, MA-4). The provider's
 * error text is never kept.
 */
public final class ImageRejectedByProviderException extends AiProviderException {

    public ImageRejectedByProviderException() {
        super(Reason.INVALID_REQUEST, "The vision provider rejected the image.");
    }
}
