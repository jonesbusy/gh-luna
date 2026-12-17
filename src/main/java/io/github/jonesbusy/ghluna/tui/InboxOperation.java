package io.github.jonesbusy.ghluna.tui;

/** The changes the inbox makes on a thread, each only after the user confirmed it. */
public enum InboxOperation {
    READ("Mark read", "Marking read", "marked read"),
    DONE("Mark done", "Marking done", "marked done"),
    UNSUBSCRIBE("Unsubscribe", "Unsubscribing from", "unsubscribed from");

    private final String label;
    private final String progressive;
    private final String pastTense;

    InboxOperation(String label, String progressive, String pastTense) {
        this.label = label;
        this.progressive = progressive;
        this.pastTense = pastTense;
    }

    public String label() {
        return label;
    }

    /** How the running change is named: "Marking done 3 notifications …". */
    public String progressive() {
        return progressive;
    }

    /** How a summary names it: "3 of 3 notifications marked done." */
    public String pastTense() {
        return pastTense;
    }
}
