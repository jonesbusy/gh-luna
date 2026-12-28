package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HiddenSessionsFileTest {

    private static final Instant AT = Instant.parse("2026-12-15T11:53:28.5Z");

    @TempDir
    Path folder;

    @Test
    void whatIsSavedIsReadAgainWithoutTheBrokenLines() throws IOException {
        Path path = folder.resolve("config/hidden-sessions");
        HiddenSessionsFile file = new HiddenSessionsFile(path);
        assertEquals(Map.of(), file.read());
        Map<String, Instant> hidden = Map.of("TASK:a", AT, "REVIEW:12", AT.plusSeconds(1));

        file.write(hidden);
        Files.writeString(path, Files.readString(path) + "yesterday TASK:b\nbroken\n");

        assertEquals(hidden, file.read());
    }

    @Test
    void onlyTheNewestAreKept() throws IOException {
        HiddenSessionsFile file = new HiddenSessionsFile(folder.resolve("hidden-sessions"));
        Map<String, Instant> many = new HashMap<>();
        for (int at = 0; at <= HiddenSessionsFile.MAX; at++) {
            many.put("TASK:" + at, AT.plusSeconds(at));
        }

        file.write(many);

        many.remove("TASK:0");
        assertEquals(many, file.read());
    }
}
