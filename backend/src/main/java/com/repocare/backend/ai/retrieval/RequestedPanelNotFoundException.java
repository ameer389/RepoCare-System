package com.repocare.backend.ai.retrieval;

/** A latest-report question named a panel that none of the user's recent COMPLETED reports contains. */
public final class RequestedPanelNotFoundException extends RuntimeException {
    private final String panel;

    public RequestedPanelNotFoundException(String panel) {
        super("Requested panel not found in recent reports.", null, false, false);
        this.panel = panel;
    }

    /** CBC, LIPID_PROFILE, KFT, LFT or BLOOD_GLUCOSE. */
    public String panel() { return panel; }
}
