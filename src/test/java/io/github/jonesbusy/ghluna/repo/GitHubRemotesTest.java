package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GitHubRemotesTest {

    private static final RepoRef GH_LUNA = new RepoRef("jonesbusy", "gh-luna");

    @ParameterizedTest
    @ValueSource(
            strings = {
                "git@github.com:jonesbusy/gh-luna.git",
                "git@github.com:jonesbusy/gh-luna",
                "ssh://git@github.com/jonesbusy/gh-luna.git",
                "ssh://git@github.com:22/jonesbusy/gh-luna",
                "https://github.com/jonesbusy/gh-luna",
                "https://github.com/jonesbusy/gh-luna.git",
                "https://user@github.com/jonesbusy/gh-luna/",
                "git://github.com/jonesbusy/gh-luna.git",
                "  https://GitHub.com/jonesbusy/gh-luna  "
            })
    void readsGitHubUrls(String url) {
        assertEquals(Optional.of(GH_LUNA), GitHubRemotes.fromUrl(url));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "git@gitlab.com:jonesbusy/gh-luna.git",
                "https://example.com/jonesbusy/gh-luna",
                "git@github.com:jonesbusy",
                "git@github.com:jonesbusy/gh-luna/extra",
                "git@github.com:jonesbusy/gh luna.git",
                "/local/path/to/repo",
                ""
            })
    void rejectsEverythingElse(String url) {
        assertEquals(Optional.empty(), GitHubRemotes.fromUrl(url));
    }

    @Test
    void nullIsNotARepository() {
        assertEquals(Optional.empty(), GitHubRemotes.fromUrl(null));
    }

    @Test
    void originWinsOverUpstreamForForks() {
        List<Remote> remotes = List.of(
                new Remote("upstream", "git@github.com:them/project.git"),
                new Remote("origin", "git@github.com:me/fork.git"));
        assertEquals(
                new RepoRef("me", "fork"),
                GitHubRemotes.choose(remotes).orElseThrow().repo());
    }

    @Test
    void everyGitHubRemoteIsKeptInTheOrderOfChoice() {
        List<Remote> remotes = List.of(
                new Remote("colleague", "git@github.com:colleague/project.git"),
                new Remote("github", "git@github.com:me/fork.git"),
                new Remote("mirror", "git@gitlab.com:me/project.git"),
                new Remote("origin", "git@github.com:me/fork.git"),
                new Remote("upstream", "git@github.com:them/project.git"));
        assertEquals(
                List.of("origin", "upstream", "github", "colleague"),
                GitHubRemotes.all(remotes).stream()
                        .map(match -> match.remote().name())
                        .toList());
        assertEquals(
                List.of(new RepoRef("me", "fork"), new RepoRef("them", "project"), new RepoRef("colleague", "project")),
                GitHubRemotes.repos(remotes));
    }

    @Test
    void theRemoteForARepositoryIsOriginWhenTwoNameIt() {
        List<Remote> remotes = List.of(
                new Remote("github", "git@github.com:me/fork.git"),
                new Remote("origin", "https://github.com/me/fork"),
                new Remote("upstream", "git@github.com:them/project.git"));
        assertEquals(Optional.of("origin"), GitHubRemotes.remoteFor(remotes, new RepoRef("me", "fork")));
        assertEquals(Optional.of("upstream"), GitHubRemotes.remoteFor(remotes, new RepoRef("them", "project")));
        assertEquals(Optional.empty(), GitHubRemotes.remoteFor(remotes, new RepoRef("other", "project")));
    }

    @Test
    void originIsUsedWhenThereIsNoPreferredRemote() {
        List<Remote> remotes = List.of(new Remote("origin", "git@github.com:me/repo.git"));
        assertEquals(
                "origin", GitHubRemotes.choose(remotes).orElseThrow().remote().name());
    }

    @Test
    void skipsRemotesThatAreNotGitHubAndKeepsThePreferenceOrder() {
        // upstream is not GitHub, so origin (preferred) wins over the other GitHub remote
        List<Remote> remotes = List.of(
                new Remote("upstream", "git@gitlab.com:them/project.git"),
                new Remote("mirror", "https://github.com/me/mirror"),
                new Remote("origin", "git@github.com:me/fork.git"));
        assertEquals(
                new RepoRef("me", "fork"),
                GitHubRemotes.choose(remotes).orElseThrow().repo());

        // With no preferred GitHub remote, the first other GitHub remote is used
        List<Remote> others = List.of(
                new Remote("upstream", "git@gitlab.com:them/project.git"),
                new Remote("mirror", "https://github.com/me/mirror"));
        assertEquals(
                new RepoRef("me", "mirror"),
                GitHubRemotes.choose(others).orElseThrow().repo());
    }

    @Test
    void noGitHubRemoteMeansNoMatch() {
        assertFalse(GitHubRemotes.choose(List.of(new Remote("origin", "/srv/git/repo.git")))
                .isPresent());
        assertTrue(GitHubRemotes.choose(List.of()).isEmpty());
    }
}
