package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Release;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The orders {@code S} offers on the releases tab, the default first. Ties keep the newest release first. */
public enum ReleaseSort {
    NEWEST("Newest first", Comparator.comparing(Release::publishedAt).reversed()),
    OLDEST("Oldest first", Comparator.comparing(Release::publishedAt)),
    TAG("Tag", Comparator.comparing(release -> release.tag().toLowerCase(Locale.ROOT))),
    DOWNLOADS("Most downloaded", Comparator.comparing(Release::downloadCount).reversed());

    private final String label;
    private final Comparator<Release> order;

    ReleaseSort(String label, Comparator<Release> order) {
        this.label = label;
        this.order = order;
    }

    public String label() {
        return label;
    }

    List<Release> sorted(List<Release> releases) {
        Comparator<Release> newest = Comparator.comparing(Release::publishedAt).reversed();
        return releases.stream().sorted(order.thenComparing(newest)).toList();
    }
}
