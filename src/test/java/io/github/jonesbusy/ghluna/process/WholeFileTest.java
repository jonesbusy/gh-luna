package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WholeFileTest {

    @TempDir
    Path folder;

    @Test
    void theFileIsReplacedAndNothingIsLeftBesideIt() throws IOException {
        Path target = folder.resolve("saved");
        WholeFile.write(target, ".saved", "one".getBytes());
        WholeFile.write(target, ".saved", "two".getBytes());

        assertEquals("two", Files.readString(target));
        try (var files = Files.list(folder)) {
            assertEquals(List.of(target), files.toList());
        }
    }
}
