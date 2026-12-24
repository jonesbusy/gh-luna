package io.github.jonesbusy.ghluna.tui;

/** The changes the inbox makes on a thread, each only after the user confirmed it. */
public enum InboxOperation {
    READ("Marking read", "marked read"),
    DONE("Marking done", "marked done"),
    UNSUBSCRIBE("Unsubscribing from", "unsubscribed from");

    private final String progressive;
    private final String pastTense;

    InboxOperation(String progressive, String pastTense) {
        this.progressive = progressive;
        this.pastTense = pastTense;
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
