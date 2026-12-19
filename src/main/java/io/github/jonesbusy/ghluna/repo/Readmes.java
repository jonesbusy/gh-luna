package io.github.jonesbusy.ghluna.repo;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Picks the README of a clone among its files, as GitHub picks the one it shows on the repository's page. */
public final class Readmes {

    /** Folders GitHub looks in, in its order: the first that holds a README wins. */
    private static final List<String> FOLDERS = List.of(".github/", "", "docs/");

    private static final Set<String> MARKDOWN = Set.of("md", "markdown", "mdown", "mkdn", "mkd", "mdwn");

    private Readmes() {}

    /**
     * The README among {@code paths}: a file named {@code README}, with any extension and in any case, in {@code
     * .github/}, then at the root, then in {@code docs/}. In one folder a Markdown file comes first, then by name.
     */
    public static Optional<String> choose(Collection<String> paths) {
        for (String folder : FOLDERS) {
            Optional<String> found = paths.stream()
                    .filter(path -> path.startsWith(folder) && isReadme(path.substring(folder.length())))
                    .min(Comparator.comparing((String path) -> !markdown(path))
                            .thenComparing(Comparator.naturalOrder()));
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** Whether {@code path} is laid out from Markdown rather than shown as plain text. */
    public static boolean markdown(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 && MARKDOWN.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private static boolean isReadme(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return !lower.contains("/") && (lower.equals("readme") || lower.startsWith("readme."));
    }
}
