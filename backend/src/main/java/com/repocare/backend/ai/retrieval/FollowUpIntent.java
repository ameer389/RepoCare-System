package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.response.ResponseStyle;
import java.util.List;

/**
 * E4: the optional model reading of a follow-up message the deterministic resolver is not confident about. The model
 * only proposes one of four kinds; the backend validates every field and executes through the existing follow-up routes
 * (FollowUpScopeResolver.rephrase / carry / newBiomarker). The model never sees the assistant text, values, ranges,
 * report names or identifiers, and has no free-text output field.
 */
public final class FollowUpIntent {

    private FollowUpIntent() { }

    /** How the current message relates to the previous turn. */
    public enum Kind { NONE, CARRY, NEW_BIOMARKER, REPHRASE }

    public enum Outcome {
        /** Intent understanding is off: no call was made and the retrieval-level call stays allowed. */
        NOT_ATTEMPTED,
        ACCEPTED,
        /** The call was made but the reading was rejected: the message takes its deterministic (intent OFF) route. */
        REJECTED
    }

    /** Why a reading was rejected; logged as the enum only. */
    public enum Rejection {
        NONE, PROVIDER_TIMEOUT, PROVIDER_BUSY, PROVIDER_ERROR, INVALID_JSON, FIELD_SET_MISMATCH, INVALID_FIELD_TYPE,
        UNKNOWN_FOLLOW_UP_KIND, UNKNOWN_STYLE, STYLE_KIND_MISMATCH, UNKNOWN_BIOMARKER, BIOMARKERS_NOT_ALLOWED,
        BIOMARKER_NOT_IN_MESSAGE, NOTHING_TO_REPHRASE, NO_REUSABLE_SCOPE, SAFETY_PREVIOUS_TURN
    }

    /**
     * The previous turn as the backend validated it; the only previous-turn data the model receives.
     *
     * @param contextType          GENERAL, MEDICAL_REPORT (a report scope) or a projection source type (allowlisted)
     * @param canonicalCodes       lexicon-validated codes, at most four
     * @param purpose              the stored route (allowlisted), or null
     * @param responseStyle        E3 style of the previous turn, or null
     * @param previousAnswerExists whether an assistant answer follows the previous USER message
     * @param safetyCategory       the stored fixed safety or decline category, or null
     */
    public record PreviousTurnSummary(String contextType, List<String> canonicalCodes, String purpose,
            String responseStyle, boolean previousAnswerExists, String safetyCategory) {
        public PreviousTurnSummary { canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes); }
    }

    /**
     * @param question         the current message (minimized by the intent service before it is sent)
     * @param previousQuestion the previous USER message, or null when it must not be forwarded (a typed report name or
     *                         report-insight button text); minimized with the same redaction
     */
    public record Request(String question, String previousQuestion, PreviousTurnSummary previous) { }

    /** The validated reading. Kind, style and codes are set only when outcome is ACCEPTED. */
    public record Result(Outcome outcome, Kind kind, ResponseStyle responseStyle, List<String> canonicalCodes,
            Rejection rejection, long latencyMs) {
        public Result { canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes); }

        public static Result notAttempted() {
            return new Result(Outcome.NOT_ATTEMPTED, null, null, List.of(), Rejection.NONE, 0);
        }

        public static Result rejected(Rejection reason, long latencyMs) {
            return new Result(Outcome.REJECTED, null, null, List.of(), reason, latencyMs);
        }

        public boolean attempted() { return outcome != Outcome.NOT_ATTEMPTED; }

        public boolean accepted() { return outcome == Outcome.ACCEPTED; }
    }
}
