package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoInfo;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** The tabs of a repository screen, in the order Tab moves through them. */
public enum Section {
    OVERVIEW("Overview", "Overview"),
    PULLS("Pull requests", "Pulls"),
    ISSUES("Issues", "Issues"),
    ACTIONS("Actions", "Actions"),
    RELEASES("Releases", "Releases"),
    /** The agents screen's runs, those of this repository only. */
    AGENTS("Agents", "Agents"),
    /** Only where GitHub said that discussions are enabled ({@link #shown}). */
    DISCUSSIONS("Discussions", "Discuss");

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

    /** The tabs of a repository GitHub says {@code info} about: unknown counts as no discussions. */
    static List<Section> shown(Optional<RepoInfo> info) {
        return shown(info.orElse(null) instanceof RepoInfo.Details details && details.discussions());
    }

    static List<Section> shown(boolean discussions) {
        return Arrays.stream(values())
                .filter(section -> section != DISCUSSIONS || discussions)
                .toList();
    }

    /** The tab after this one among the {@code shown} ones, the first after the last. */
    public Section next(List<Section> shown) {
        return shown.get((shown.indexOf(this) + 1) % shown.size());
    }

    public Section previous(List<Section> shown) {
        return shown.get(Math.floorMod(shown.indexOf(this) - 1, shown.size()));
    }
}
