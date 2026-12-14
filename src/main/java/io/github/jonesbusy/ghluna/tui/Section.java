package io.github.jonesbusy.ghluna.tui;

/** The tabs of a repository screen, in the order Tab moves through them. */
public enum Section {
    OVERVIEW("Overview"),
    PULLS("Pull requests"),
    ISSUES("Issues");

    private final String label;

    Section(String label) {
        this.label = label;
    }

    public String label() {
        return label;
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
