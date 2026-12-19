package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReadmesTest {

    @Test
    void githubLooksInDotGitHubThenAtTheRootThenInDocs() {
        assertEquals(
                Optional.of(".github/README.md"),
                Readmes.choose(List.of("README.md", "docs/README.md", ".github/README.md")));
        assertEquals(Optional.of("README.md"), Readmes.choose(List.of("docs/README.md", "README.md")));
        assertEquals(Optional.of("docs/README.md"), Readmes.choose(List.of("docs/README.md", "pom.xml")));
    }

    @Test
    void anyExtensionInAnyCaseMatchesAndMarkdownComesFirst() {
        assertEquals(Optional.of("readme"), Readmes.choose(List.of("readme", "pom.xml")));
        assertEquals(Optional.of("ReadMe.rst"), Readmes.choose(List.of("ReadMe.rst")));
        assertEquals(Optional.of("README.markdown"), Readmes.choose(List.of("README.txt", "README.markdown")));
    }

    @Test
    void noReadmeInASubfolderOrUnderAnotherName() {
        assertEquals(
                Optional.empty(),
                Readmes.choose(List.of("src/README.md", "docs/guide/README.md", "READMEFIRST.md", "a-readme.md")));
    }

    @Test
    void onlyMarkdownIsLaidOut() {
        assertTrue(Readmes.markdown("README.md"));
        assertTrue(Readmes.markdown("docs/Readme.MARKDOWN"));
        assertFalse(Readmes.markdown("README"));
        assertFalse(Readmes.markdown("README.txt"));
        assertFalse(Readmes.markdown("docs.md/README"));
    }
}
