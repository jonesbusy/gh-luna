package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * One file a pull request changes, as GitHub lists it. {@code patch} is the unified diff of the file, empty when GitHub
 * leaves it out: a binary file, or one too large to show.
 *
 * @param previousPath the path before a rename, empty otherwise
 * @param status GitHub's word for the change: added, removed, modified, renamed, copied, changed or unchanged
 */
public record FileDiff(
        String path, String previousPath, String status, int additions, int deletions, Optional<String> patch) {}
