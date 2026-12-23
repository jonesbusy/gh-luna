package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The feed's filter, kept in the configuration folder between runs. */
class FeedFilterFileTest {

    @TempDir
    Path folder;

    @Test
    void aSavedKeywordIsReadBackAndAnEmptyOneRemovesTheFile() throws IOException {
        Path file = folder.resolve("gh-luna").resolve("feed-filter");
        FeedFilterFile saved = new FeedFilterFile(file);
        assertEquals("", saved.read(), "nothing saved yet");

        saved.write("-type:star -type:fork ");
        assertEquals("-type:star -type:fork", new FeedFilterFile(file).read());

        saved.write("");
        assertFalse(Files.exists(file));
        assertEquals("", saved.read());
    }
}
