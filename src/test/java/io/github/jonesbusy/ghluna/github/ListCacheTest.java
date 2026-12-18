package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ListCacheTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final Token OTHER = new Token("other-fake-token", "GH_TOKEN");
    private static final Function<String, String> NONE = name -> null;
    private static final String REQUEST = "/repos/octocat/gh-luna/pulls?state=open";
    private static final Instant CONFIRMED = Instant.parse("2026-12-14T09:12:00Z");

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path root;

    private ListCache cache() {
        return new ListCache(root);
    }

    private static ListCache.Entry entry() throws IOException {
        return new ListCache.Entry(
                Optional.of("W/\"abc\""), CONFIRMED, JSON.readTree("[{\"number\":42,\"title\":\"Add picker\"}]"));
    }

    @Test
    void aSavedAnswerComesBackWithItsEtagTimeAndBody() throws IOException {
        cache().write(TOKEN, REQUEST, entry());

        ListCache.Entry read = cache().read(TOKEN, REQUEST).orElseThrow();

        assertEquals(Optional.of("W/\"abc\""), read.etag());
        assertEquals(CONFIRMED, read.confirmedAt());
        assertEquals(entry().body(), read.body());
    }

    @Test
    void anOlderAnswerNeverReplacesANewerSavedOne() throws IOException {
        ListCache.Entry newer = new ListCache.Entry(
                Optional.of("W/\"new\""), CONFIRMED.plusSeconds(5), JSON.readTree("[{\"number\":43}]"));
        cache().write(TOKEN, REQUEST, newer);

        cache().write(TOKEN, REQUEST, entry());

        assertEquals(newer, cache().read(TOKEN, REQUEST).orElseThrow());
    }

    @Test
    void aNewerAnswerReplacesTheSavedOne() throws IOException {
        cache().write(TOKEN, REQUEST, entry());
        ListCache.Entry newer = new ListCache.Entry(
                Optional.of("W/\"new\""), CONFIRMED.plusSeconds(5), JSON.readTree("[{\"number\":43}]"));

        cache().write(TOKEN, REQUEST, newer);

        assertEquals(newer, cache().read(TOKEN, REQUEST).orElseThrow());
    }

    @Test
    void anAnswerWithoutAnEtagIsSavedToo() throws IOException {
        ListCache.Entry noTag = new ListCache.Entry(Optional.empty(), CONFIRMED, entry().body());
        cache().write(TOKEN, REQUEST, noTag);

        assertEquals(
                Optional.empty(), cache().read(TOKEN, REQUEST).orElseThrow().etag());
    }

    @Test
    void nothingSavedReadsAsEmpty() {
        assertTrue(cache().read(TOKEN, REQUEST).isEmpty());
    }

    @Test
    void aCorruptFileReadsAsEmptyInsteadOfFailing() throws IOException {
        ListCache cache = cache();
        cache.write(TOKEN, REQUEST, entry());
        Files.writeString(cache.file(TOKEN, REQUEST), "{not json");

        assertTrue(cache.read(TOKEN, REQUEST).isEmpty());
    }

    @Test
    void anotherFormatVersionReadsAsEmpty() throws IOException {
        ListCache cache = cache();
        cache.write(TOKEN, REQUEST, entry());
        Files.writeString(
                cache.file(TOKEN, REQUEST),
                "{\"version\":99,\"confirmedAt\":\"2026-12-14T09:12:00Z\",\"body\":[]}",
                StandardCharsets.UTF_8);

        assertTrue(cache.read(TOKEN, REQUEST).isEmpty());
    }

    @Test
    void eachAccountHasItsOwnSavedLists() throws IOException {
        cache().write(TOKEN, REQUEST, entry());

        assertTrue(cache().read(OTHER, REQUEST).isEmpty());
        assertTrue(cache().read(TOKEN, "/search/issues?q=other").isEmpty());
    }

    @Test
    void theTokenNeverReachesTheDisk() throws IOException {
        cache().write(TOKEN, REQUEST, entry());

        try (Stream<Path> files = Files.walk(root)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                assertFalse(Files.readString(path).contains(TOKEN.value()), "the token must not be saved in " + path);
                assertFalse(path.toString().contains(TOKEN.value()));
            }
        }
    }

    @Test
    void aWriteLeavesOneFileAndNoTemporaryFile() throws IOException {
        ListCache cache = cache();
        cache.write(TOKEN, REQUEST, entry());
        cache.write(TOKEN, REQUEST, entry());

        List<Path> files;
        try (Stream<Path> listed = Files.list(cache.file(TOKEN, REQUEST).getParent())) {
            files = listed.toList();
        }
        assertEquals(1, files.size(), files.toString());
        assertTrue(files.get(0).getFileName().toString().endsWith(".json"));
    }

    @Test
    void theFolderIsOwnerOnlyWhereThePlatformHasPermissions() throws IOException {
        Assumptions.assumeTrue(
                root.getFileSystem().supportedFileAttributeViews().contains("posix"));
        ListCache cache = cache();
        cache.write(TOKEN, REQUEST, entry());

        Path folder = cache.file(TOKEN, REQUEST).getParent();
        assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(folder));
    }

    @Test
    void linuxUsesXdgCacheHomeOrDotCache() {
        Path home = Path.of("home", "dev");
        Path xdg = Path.of("srv", "cache").toAbsolutePath();

        assertEquals(home.resolve(".cache").resolve("gh-luna"), ListCache.defaultRoot(NONE, "Linux", home));
        assertEquals(
                xdg.resolve("gh-luna"),
                ListCache.defaultRoot(Map.of("XDG_CACHE_HOME", xdg.toString())::get, "Linux", home));
        assertEquals(
                home.resolve(".cache").resolve("gh-luna"),
                ListCache.defaultRoot(Map.of("XDG_CACHE_HOME", "relative")::get, "Linux", home),
                "a relative XDG_CACHE_HOME is ignored, as the XDG spec says");
    }

    @Test
    void macOsUsesLibraryCaches() {
        assertEquals(
                Path.of("/Users/dev/Library/Caches/gh-luna"),
                ListCache.defaultRoot(NONE, "Mac OS X", Path.of("/Users/dev")));
    }

    @Test
    void windowsUsesLocalAppData() {
        assertEquals(
                Path.of("C:/Users/dev/AppData/Local/gh-luna/cache").toAbsolutePath(),
                ListCache.defaultRoot(NONE, "Windows 11", Path.of("C:/Users/dev"))
                        .toAbsolutePath());
        assertEquals(
                Path.of("D:/local/gh-luna/cache").toAbsolutePath(),
                ListCache.defaultRoot(Map.of("LOCALAPPDATA", "D:/local")::get, "Windows 11", Path.of("C:/Users/dev"))
                        .toAbsolutePath());
    }
}
