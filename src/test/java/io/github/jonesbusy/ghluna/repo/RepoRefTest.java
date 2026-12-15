package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RepoRefTest {

    @Test
    void parsesOwnerAndName() {
        assertEquals(Optional.of(new RepoRef("octocat", "gh-luna")), RepoRef.parse(" octocat/gh-luna "));
    }

    @Test
    void refusesWhatIsNotARepository() {
        for (String text : new String[] {"octocat", "a/b/c", "a/", "/b", "a b/c", "a/..", "a/.", "../b", "-x/b"}) {
            assertTrue(RepoRef.parse(text).isEmpty(), text);
        }
    }

    @Test
    void caseDoesNotMatterAsOnGitHub() {
        RepoRef api = new RepoRef("octocat", "hello");
        RepoRef remote = new RepoRef("Octocat", "Hello");
        assertEquals(api, remote);
        assertEquals(1, Set.of(api).stream().filter(Set.of(remote)::contains).count());
        assertEquals(0, api.compareTo(remote));
    }

    @Test
    void keepsTheCaseItWasGiven() {
        assertEquals("Octocat/Hello", new RepoRef("Octocat", "Hello").fullName());
    }
}
