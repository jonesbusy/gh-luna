package io.github.jonesbusy.ghluna.repo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** The pull request template of a clone, read where GitHub looks for one. Read-only. */
public final class PullTemplate {

    /** GitHub's places for a single template, in the order it looks, each in either case. */
    static final List<String> PLACES = List.of(
            ".github/pull_request_template.md",
            ".github/PULL_REQUEST_TEMPLATE.md",
            "pull_request_template.md",
            "PULL_REQUEST_TEMPLATE.md",
            "docs/pull_request_template.md",
            "docs/PULL_REQUEST_TEMPLATE.md");

    private PullTemplate() {}

    /** The first template found, empty when there is none or it cannot be shown as text. */
    public static Optional<String> read(Path clone) {
        for (String place : PLACES) {
            if (Files.isRegularFile(clone.resolve(place), LinkOption.NOFOLLOW_LINKS)) {
                try {
                    String text = CloneFiles.read(clone, place);
                    if (!text.isBlank()) {
                        return Optional.of(text);
                    }
                } catch (IOException unreadable) {
                    // A template that cannot be shown is no template: the description starts empty
                }
            }
        }
        return Optional.empty();
    }
}
