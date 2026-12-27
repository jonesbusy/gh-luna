package io.github.jonesbusy.ghluna.git;

import java.util.Map;

/** For the tests of other packages: git away from the user's configuration and trusted folders. */
public final class IsolatedGit {

    private IsolatedGit() {}

    public static Git with(Map<String, String> environment) {
        return new Git("git", environment);
    }
}
