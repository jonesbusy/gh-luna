package io.github.jonesbusy.ghluna.github;

/** Why an issue is closed, as GitHub records it in {@code state_reason}. */
public enum CloseReason {
    COMPLETED("completed"),
    NOT_PLANNED("not_planned");

    private final String apiValue;

    CloseReason(String apiValue) {
        this.apiValue = apiValue;
    }

    /** The value GitHub's API takes and returns. */
    public String apiValue() {
        return apiValue;
    }
}
