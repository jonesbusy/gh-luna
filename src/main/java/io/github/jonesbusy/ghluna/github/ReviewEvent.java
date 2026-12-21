package io.github.jonesbusy.ghluna.github;

/** What a submitted review says of the pull request, as GitHub's "Review changes" form offers it. */
public enum ReviewEvent {
    COMMENT("comment"),
    APPROVE("approve"),
    REQUEST_CHANGES("request changes");

    private final String words;

    ReviewEvent(String words) {
        this.words = words;
    }

    /** The event in words, for the popup and its confirmation. */
    public String words() {
        return words;
    }

    /** The next event, Tab's choice in the review popup. */
    public ReviewEvent next() {
        return values()[(ordinal() + 1) % values().length];
    }
}
