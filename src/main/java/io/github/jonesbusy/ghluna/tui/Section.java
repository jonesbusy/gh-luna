package io.github.jonesbusy.ghluna.tui;

/** The tabs of a repository screen, in the order Tab moves through them. */
public enum Section {
    OVERVIEW("Overview", "Overview"),
    PULLS("Pull requests", "Pulls"),
    ISSUES("Issues", "Issues"),
    ACTIONS("Actions", "Actions"),
    RELEASES("Releases", "Releases");

    private final String label;
    private final String shortLabel;

    Section(String label, String shortLabel) {
        this.label = label;
        this.shortLabel = shortLabel;
    }

    public String label() {
        return label;
    }

    /** The label on a header too narrow for the full ones and the repository's name. */
    public String shortLabel() {
        return shortLabel;
    }

    public Section next() {
        Section[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public Section previous() {
        Section[] all = values();
        return all[(ordinal() + all.length - 1) % all.length];
    }
}
