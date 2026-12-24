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
import java.util.Map;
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

    /** A clone of {@code fork} with its {@code parent} as upstream, at {@code folder}. */
    private static LocalClone forkClone(RepoRef fork, RepoRef parent, String folder) {
        Match origin = new Match(new Remote("origin", "git@github.com:" + fork.fullName() + ".git"), fork);
        Match upstream = new Match(new Remote("upstream", "git@github.com:" + parent.fullName() + ".git"), parent);
        return new LocalClone(fork, Path.of("/work", folder), origin, List.of(origin, upstream));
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
    void aForkCloneIsListedUnderTheForkAndItsParent() {
        RepoRef fork = new RepoRef("octocat", "plugin-modernizer");
        List<Entry> entries = RepoCatalog.build(
                List.of(forkClone(fork, PLUGIN, "plugin-modernizer")),
                Optional.of(fork),
                Optional.of("octocat"),
                List.of(fork, PLUGIN));
        for (RepoRef repo : List.of(fork, PLUGIN)) {
            Entry entry = find(entries, repo);
            assertEquals(RepoCatalog.LOCAL_GROUP, entry.group());
            assertEquals(Optional.of(Path.of("/work/plugin-modernizer")), entry.path());
            assertEquals(Source.BOTH, entry.source());
            assertTrue(entry.current(), "the clone gh-luna runs in, under either name");
        }
    }

    @Test
    void theCloneThatOpensOnARepositoryWinsOverAnotherRemote() {
        // A colleague's fork added to review a pull request names PLUGIN too, from another folder
        RepoRef colleague = new RepoRef("colleague", "plugin-modernizer");
        LocalClone review = forkClone(colleague, PLUGIN, "a-review");
        LocalClone own = local(PLUGIN);
        List<Entry> entries =
                RepoCatalog.build(List.of(review, own), Optional.empty(), Optional.of("octocat"), List.of());
        assertEquals(
                Optional.of(Path.of("/work/plugin-modernizer")),
                find(entries, PLUGIN).path());
        assertEquals(
                Optional.of(Path.of("/work/a-review")), find(entries, colleague).path());
    }

    @Test
    void onlyTheRepositoriesShownListAClone() {
        RepoRef fork = new RepoRef("octocat", "plugin-modernizer");
        List<Entry> entries = RepoCatalog.build(
                List.of(forkClone(fork, PLUGIN, "plugin-modernizer")),
                Optional.empty(),
                Optional.of("octocat"),
                List.of(),
                Map.of(),
                repo -> repo.owner().equals("octocat"));
        assertEquals(List.of(fork), entries.stream().map(Entry::repo).toList());
    }

    @Test
    void aCloneIsGoneOnlyOnceEveryRepositoryItNamesIs() {
        RepoRef fork = new RepoRef("octocat", "plugin-modernizer");
        List<LocalClone> locals = List.of(forkClone(fork, PLUGIN, "plugin-modernizer"));
        Map<RepoRef, RepoFlags> forkGone = Map.of(fork, RepoFlags.NONE.withGone());
        List<Entry> parentExists =
                RepoCatalog.build(locals, Optional.empty(), Optional.of("octocat"), List.of(PLUGIN), forkGone);
        assertTrue(find(parentExists, fork).flags().gone());
        assertFalse(find(parentExists, fork).cloneGone(), "the parent still has the work");
        assertFalse(find(parentExists, PLUGIN).cloneGone());

        Map<RepoRef, RepoFlags> bothGone = Map.of(fork, RepoFlags.NONE.withGone(), PLUGIN, RepoFlags.NONE.withGone());
        List<Entry> allGone = RepoCatalog.build(locals, Optional.empty(), Optional.of("octocat"), List.of(), bothGone);
        assertTrue(find(allGone, fork).cloneGone());
        assertTrue(find(allGone, PLUGIN).cloneGone());
    }
}
