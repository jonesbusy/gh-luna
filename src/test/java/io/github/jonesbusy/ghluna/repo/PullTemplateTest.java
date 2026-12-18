package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PullTemplateTest {

    @TempDir
    Path clone;

    @Test
    void theTemplateUnderGitHubComesFirst() throws Exception {
        Files.createDirectories(clone.resolve(".github"));
        Files.createDirectories(clone.resolve("docs"));
        Files.writeString(clone.resolve("docs/pull_request_template.md"), "docs\n");
        Files.writeString(clone.resolve(".github/PULL_REQUEST_TEMPLATE.md"), "## Problem\n");
        assertEquals(Optional.of("## Problem\n"), PullTemplate.read(clone));
    }

    @Test
    void noTemplateOrABlankOneIsNone() throws Exception {
        assertEquals(Optional.empty(), PullTemplate.read(clone));
        Files.writeString(clone.resolve("pull_request_template.md"), "  \n");
        assertEquals(Optional.empty(), PullTemplate.read(clone));
    }
}
