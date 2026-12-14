package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Source;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RepoCatalogTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");
    private static final RepoRef PLUGIN = new RepoRef("jenkins-infra", "plugin-modernizer");
    private static final RepoRef BOT = new RepoRef("acme", "bot");

    private static LocalClone local(RepoRef repo) {
        Remote remote = new Remote("origin", "git@github.com:" + repo.fullName() + ".git");
        return new LocalClone(repo, Path.of("/work", repo.name()), new Match(remote, repo));
    }

    private static Entry find(List<Entry> entries, RepoRef repo) {
        return entries.stream()
                .filter(entry -> entry.repo().equals(repo))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void mergesLocalAndRemoteIntoOneRowWithBothSources() {
        List<Entry> entries = RepoCatalog.build(
                List.of(local(GH_LUNA)), Optional.empty(), Optional.of("octocat"), List.of(GH_LUNA, DOTFILES));
        assertEquals(2, entries.size());
        assertEquals(Source.BOTH, find(entries, GH_LUNA).source());
        assertEquals(Source.API, find(entries, DOTFILES).source());
        assertEquals(
                Optional.of(Path.of("/work/gh-luna")), find(entries, GH_LUNA).path());
        assertEquals(Optional.empty(), find(entries, DOTFILES).path());
    }

    @Test
    void localOnlyCloneIsMarkedLocal() {
        List<Entry> entries = RepoCatalog.build(List.of(local(BOT)), Optional.empty(), Optional.empty(), List.of());
        assertEquals(Source.LOCAL, entries.get(0).source());
    }

    @Test
    void aClonedRepositoryAppearsOnceAtTheTop() {
        List<Entry> entries = RepoCatalog.build(
                List.of(local(GH_LUNA)), Optional.empty(), Optional.of("octocat"), List.of(GH_LUNA, DOTFILES));
        assertEquals(GH_LUNA, entries.get(0).repo());
        assertEquals(RepoCatalog.LOCAL_GROUP, entries.get(0).group());
        assertEquals(2, entries.size());
        assertEquals(RepoCatalog.PERSONAL, entries.get(1).group());
    }

    @Test
    void groupsClonesFirstThenPersonalThenOwnersWhenLoginIsKnown() {
        List<Entry> entries = RepoCatalog.build(
                List.of(local(BOT)), Optional.empty(), Optional.of("octocat"), List.of(PLUGIN, DOTFILES, GH_LUNA));
        List<String> groups = entries.stream().map(Entry::group).distinct().toList();
        assertEquals(List.of(RepoCatalog.LOCAL_GROUP, RepoCatalog.PERSONAL, "jenkins-infra"), groups);
        assertEquals(
                List.of(DOTFILES, GH_LUNA),
                entries.stream()
                        .filter(e -> e.group().equals("Personal"))
                        .map(Entry::repo)
                        .toList());

        List<Entry> offline = RepoCatalog.build(List.of(local(GH_LUNA)), Optional.empty(), Optional.empty(), List.of());
        assertEquals(RepoCatalog.LOCAL_GROUP, offline.get(0).group());
    }

    @Test
    void ownerMatchIgnoresCase() {
        assertEquals(RepoCatalog.PERSONAL, RepoCatalog.groupOf(new RepoRef("OctoCat", "x"), Optional.of("octocat")));
    }

    @Test
    void marksTheCurrentClone() {
        List<Entry> entries = RepoCatalog.build(
                List.of(local(GH_LUNA), local(DOTFILES)), Optional.of(GH_LUNA), Optional.of("octocat"), List.of());
        assertTrue(find(entries, GH_LUNA).current());
        assertFalse(find(entries, DOTFILES).current());
    }

    @Test
    void sourceLabelsAreShortAndReadable() {
        assertEquals("local", Source.LOCAL.label());
        assertEquals("API", Source.API.label());
        assertEquals("local · API", Source.BOTH.label());
    }
}
