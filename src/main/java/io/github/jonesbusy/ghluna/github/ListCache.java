package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Saved copies of the lists GitHub answered, one file per request, so a list shows at once and survives a failed
 * refresh. Files sit in the user's cache folder, in a folder named after a hash of the token, so each account reads
 * only its own lists. The token itself is never written. The cache is an optimisation: when it cannot be read or
 * written, the list is simply fetched again.
 */
@Singleton
public class ListCache {

    static final int VERSION = 1;
    private static final String APP = "gh-luna";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString("rwx------");

    /**
     * What GitHub last said about a request: its ETag, when it last confirmed the answer (when the request that
     * confirmed it started), and the response body.
     */
    record Entry(Optional<String> etag, Instant confirmedAt, JsonNode body) {}

    private final Path root;

    @Inject
    public ListCache() {
        this(defaultRoot(System::getenv, System.getProperty("os.name"), Path.of(System.getProperty("user.home"))));
    }

    ListCache(Path root) {
        this.root = root;
    }

    /** The saved answer for this account and request, or empty when there is none or the file is not readable. */
    Optional<Entry> read(Token token, String request) {
        Path file = file(token, request);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            JsonNode node = JSON.readTree(Files.readAllBytes(file));
            JsonNode body = node.get("body");
            if (node.path("version").asInt(-1) != VERSION || body == null || body.isNull()) {
                return Optional.empty();
            }
            JsonNode etag = node.get("etag");
            Optional<String> value = etag == null || etag.isNull() ? Optional.empty() : Optional.of(etag.asText());
            return Optional.of(
                    new Entry(value, Instant.parse(node.path("confirmedAt").asText()), body));
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /**
     * Replaces the saved answer, unless the saved one was confirmed later: a slow read that finishes after a newer one
     * never puts its older answer back. A failure to write is ignored: the next open fetches again.
     */
    synchronized void write(Token token, String request, Entry entry) {
        Optional<Entry> saved = read(token, request);
        if (saved.isPresent() && saved.get().confirmedAt().isAfter(entry.confirmedAt())) {
            return;
        }
        ObjectNode node = JSON.createObjectNode();
        node.put("version", VERSION);
        node.put("etag", entry.etag().orElse(null));
        node.put("confirmedAt", entry.confirmedAt().toString());
        node.set("body", entry.body());
        Path file = file(token, request);
        try {
            Path folder = file.getParent();
            Files.createDirectories(folder);
            restrict(folder);
            // Written beside the target and moved over it, so a reader never sees half a file
            Path temp = Files.createTempFile(folder, "list-", ".tmp");
            try {
                Files.write(temp, JSON.writeValueAsBytes(node));
                move(temp, file);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException | RuntimeException unwritable) {
            // Defensive: a full disk or a read-only home must not turn a working list into an error
        }
    }

    Path file(Token token, String request) {
        return root.resolve(partition(token)).resolve(hash(request) + ".json");
    }

    /** The account folder: a hash of the token, so the token itself never reaches the disk. */
    static String partition(Token token) {
        return hash(token.value()).substring(0, 16);
    }

    static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Every Java runtime provides SHA-256", impossible);
        }
    }

    /** Owner-only where the file system has permissions (Linux, macOS). Windows uses the user's own profile. */
    private static void restrict(Path folder) throws IOException {
        if (folder.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(folder, OWNER_ONLY);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException notAtomic) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * The per-user cache folder: {@code $XDG_CACHE_HOME} or {@code ~/.cache} on Linux, {@code ~/Library/Caches} on
     * macOS, {@code %LOCALAPPDATA%} on Windows.
     */
    static Path defaultRoot(Function<String, String> environment, String osName, Path home) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String local = environment.apply("LOCALAPPDATA");
            Path base = blank(local) ? home.resolve("AppData").resolve("Local") : Path.of(local);
            return base.resolve(APP).resolve("cache");
        }
        if (os.contains("mac")) {
            return home.resolve("Library").resolve("Caches").resolve(APP);
        }
        // The XDG base directory spec says a relative XDG_CACHE_HOME must be ignored
        String xdg = environment.apply("XDG_CACHE_HOME");
        Path base = blank(xdg) || !Path.of(xdg).isAbsolute() ? home.resolve(".cache") : Path.of(xdg);
        return base.resolve(APP);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
