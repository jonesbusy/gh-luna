package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitBranch;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The branch picker's filter: plain words in the name, then remote:, is:gone and is:local, each one negated with -. */
class BranchesTest {

    private static final GitBranch SOLO = GitBranch.local("solo");
    private static final GitBranch GONE_FIX = new GitBranch("fix/gone", true, List.of(), true);
    private static final GitBranch GONE_FEATURE = new GitBranch("feature/gone", true, List.of(), true);
    private static final GitBranch FORKED = new GitBranch("fix/forked", true, List.of("origin"), false);
    private static final GitBranch BOTH = new GitBranch("main", true, List.of("origin", "upstream"), false);
    private static final GitBranch REMOTE_ONLY = new GitBranch("renovate/maven", false, List.of("upstream"), false);

    private static RepoPopup.Branches picker(String filter) {
        return RepoPopup.Branches.loading(1, "main")
                .withBranches(List.of(SOLO, GONE_FIX, GONE_FEATURE, FORKED, BOTH, REMOTE_ONLY))
                .withFilter(filter);
    }

    private static List<String> shown(String filter) {
        return picker(filter).shown().stream().map(GitBranch::name).toList();
    }

    @Test
    void aPlainWordStillMatchesTheNameIgnoringCase() {
        assertEquals(List.of("fix/gone", "fix/forked"), shown("FIX"));
        assertEquals(6, shown("").size());
    }

    @Test
    void remoteKeepsTheBranchesThatRemoteHas() {
        assertEquals(List.of("main", "renovate/maven"), shown("remote:upstream"));
        assertEquals(List.of("main", "renovate/maven"), shown("remote:UPSTREAM"));
        assertEquals(List.of(), shown("remote:up"), "a remote is matched by its whole name");
    }

    @Test
    void notOnARemoteIncludesTheBranchesThatAreOnlyHere() {
        assertEquals(List.of("solo", "fix/gone", "feature/gone", "fix/forked"), shown("-remote:upstream"));
        assertEquals(List.of("fix/forked"), shown("remote:origin -remote:upstream"));
        assertEquals(List.of("solo", "fix/gone", "feature/gone", "fix/forked"), shown("-remote:upstream is:local"));
    }

    @Test
    void goneAndLocalReadTheBranchsPlace() {
        assertEquals(List.of("fix/gone", "feature/gone"), shown("is:gone"));
        assertEquals(List.of("fix/gone"), shown("is:gone fix"));
        assertEquals(List.of("renovate/maven"), shown("-is:local"));
        assertEquals(List.of("solo", "fix/gone", "feature/gone", "fix/forked", "main"), shown("is:local"));
    }

    @Test
    void anUnknownKeyIsMatchedAsText() {
        assertEquals(List.of(), shown("is:draft"));
        assertEquals(6, shown("fix:").size(), "a key with no value yet is left out");
    }

    @Test
    void noNewBranchIsOfferedForAQualifierOrAnExclusion() {
        assertEquals(Optional.of("topic"), picker("topic").newName());
        assertEquals(Optional.empty(), picker("is:gone").newName());
        assertEquals(Optional.empty(), picker("remote:origin").newName());
        assertEquals(Optional.empty(), picker("a:b").newName());
        assertEquals(Optional.empty(), picker("-solo").newName());
    }

    @Test
    void spaceStartsAWordOnlyAfterAQualifier() {
        assertTrue(picker("is:gone").afterQualifier());
        assertTrue(picker("fix -remote:origin").afterQualifier());
        assertFalse(picker("fix").afterQualifier());
        assertFalse(picker("is:").afterQualifier());
        assertFalse(picker("is:gone ").afterQualifier());
    }

    @Test
    void theQualifiersNameEveryRemoteOfTheList() {
        assertEquals(
                List.of(
                        "is:gone",
                        "is:local",
                        "pr:merged",
                        "pr:open",
                        "pr:closed",
                        "pr:none",
                        "remote:origin",
                        "remote:upstream"),
                picker("").qualifiers());
        assertEquals("remote:", FilterQuery.complete("rem", picker("").qualifiers()));
        assertEquals(
                "remote:upstream ", FilterQuery.complete("remote:u", picker("").qualifiers()));
    }

    @Test
    void markAllAddsTheShownBranchesToTheMarksThenTakesThemOff() {
        RepoPopup.Branches marked = picker("is:gone").markedAll(branch -> true);
        assertEquals(List.of("fix/gone", "feature/gone"), marked.marked());

        RepoPopup.Branches more = marked.withFilter("-is:local").markedAll(branch -> true);
        assertEquals(List.of("fix/gone", "feature/gone", "renovate/maven"), more.marked(), "earlier marks stay");

        RepoPopup.Branches fewer = more.withFilter("gone").markedAll(branch -> true);
        assertEquals(List.of("renovate/maven"), fewer.marked(), "all shown marked: Ctrl+A unmarks them");
    }

    @Test
    void markAllLeavesOutWhatCannotBeMarked() {
        RepoPopup.Branches marked =
                picker("").markedAll(branch -> !branch.name().equals("main"));
        assertEquals(5, marked.marked().size());
        assertFalse(marked.marked().contains("main"));

        RepoPopup.Branches none =
                picker("main").markedAll(branch -> !branch.name().equals("main"));
        assertEquals(List.of(), none.marked());
    }
}
