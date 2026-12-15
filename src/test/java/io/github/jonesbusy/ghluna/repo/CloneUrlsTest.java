package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CloneUrlsTest {

    private static final RepoRef REPO = new RepoRef("jonesbusy", "packer-docker-machine");
    private static final String SSH = "git@github.com:jonesbusy/packer-docker-machine.git";
    private static final String HTTPS = "https://github.com/jonesbusy/packer-docker-machine.git";

    @Test
    void theClonesOnDiskWinOverGhsDefault() {
        List<String> known = List.of("git@github.com:a/b.git", "git@github.com:c/d.git", "https://github.com/e/f.git");
        assertEquals(SSH, CloneUrls.forRepo(REPO, Optional.of("https"), known));
    }

    @Test
    void mostlyHttpsClonesGiveHttps() {
        List<String> known =
                List.of("https://github.com/a/b.git", "https://github.com/c/d", "ssh://git@github.com/e/f");
        assertEquals(HTTPS, CloneUrls.forRepo(REPO, Optional.of("ssh"), known));
    }

    @Test
    void withoutClonesGhDecides() {
        assertEquals(SSH, CloneUrls.forRepo(REPO, Optional.of(" SSH\n"), List.of()));
        assertEquals(HTTPS, CloneUrls.forRepo(REPO, Optional.of("https"), List.of()));
    }

    @Test
    void withNothingToGoByItIsHttps() {
        assertEquals(HTTPS, CloneUrls.forRepo(REPO, Optional.empty(), List.of()));
    }

    @Test
    void aMissingLoginGetsAHint() {
        String https = CloneUrls.withHint(
                "fatal: could not read Username for 'https://github.com': terminal prompts disabled");
        assertTrue(https.contains("gh auth setup-git"), https);
        String ssh = CloneUrls.withHint("git@github.com: Permission denied (publickey).");
        assertTrue(ssh.contains("SSH key"), ssh);
        assertEquals("fatal: something else", CloneUrls.withHint("fatal: something else"));
    }
}
