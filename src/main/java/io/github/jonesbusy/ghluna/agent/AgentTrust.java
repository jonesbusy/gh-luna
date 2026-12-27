package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.TrustedFolders;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.process.WholeFile;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The folders the user lets coding agents run in. Every clone is asked about once, a plain one too, and again when a
 * file that can make an agent run something is added, changed or removed, or when the folder holds another repository.
 * Apart from {@link TrustedFolders}: running git in a folder is not running an agent there. The list lives in the
 * user's configuration folder, so a repository cannot trust itself.
 */
@Singleton
public class AgentTrust {

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * What a folder holds for agents, as the user is shown it.
     *
     * @param folder its real path
     * @param repository the GitHub repository it is a clone of
     * @param known whether it was trusted before, with other files or another repository
     * @param changed the runnable files that were added, changed or removed since, when it is known
     * @param trusted whether agents may run in it now
     */
    public record Inspection(
            Path folder,
            Optional<String> repository,
            AgentFiles files,
            boolean known,
            List<String> changed,
            boolean trusted) {

        public Inspection {
            changed = List.copyOf(changed);
        }
    }

    /** A trusted folder as it was then. */
    private record Entry(String repository, Map<String, String> files) {}

    /** The parts of {@link Git} this needs. */
    interface Clone {

        /** What the folder's own git configuration can run, empty when git may run there. */
        List<String> untrusted(Path folder) throws IOException;

        List<GitHubRemotes.Remote> remotes(Path folder) throws IOException;
    }

    private final Clone clone;
    private final Path file;

    /** Trusted in this run: it stays so when the file cannot be written. */
    private final Map<Path, Entry> session = new ConcurrentHashMap<>();

    @Inject
    public AgentTrust(Git git) {
        this(
                git,
                TrustedFolders.configFolder(
                                System::getenv, System.getProperty("os.name"), Path.of(System.getProperty("user.home")))
                        .resolve("trusted-agents"));
    }

    AgentTrust(Git git, Path file) {
        this(
                new Clone() {
                    @Override
                    public List<String> untrusted(Path folder) throws IOException {
                        return git.untrusted(folder);
                    }

                    @Override
                    public List<GitHubRemotes.Remote> remotes(Path folder) throws IOException {
                        return git.remotes(folder).stream()
                                .map(remote -> new GitHubRemotes.Remote(remote.name(), remote.url()))
                                .toList();
                    }
                },
                file);
    }

    AgentTrust(Clone clone, Path file) {
        this.clone = clone;
        this.file = file;
    }

    /**
     * Reads what {@code folder} holds now. Blocking.
     *
     * @throws UntrustedFolderException when git itself may not run there: that is asked first
     * @throws IOException when the folder is not the root of a clone or a worktree, or cannot be checked
     */
    public Inspection inspect(Path folder) throws IOException {
        Path real = folder.toRealPath();
        // An agent reads the settings of the root, whatever the folder it starts in
        if (!Files.exists(real.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Agents run only at the root of a clone or a worktree");
        }
        List<String> refused = clone.untrusted(real);
        if (!refused.isEmpty()) {
            throw new UntrustedFolderException(real, refused);
        }
        Optional<String> repository = GitHubRemotes.choose(clone.remotes(real))
                .map(match -> match.repo().owner() + "/" + match.repo().name());
        AgentFiles files = AgentFiles.read(real);
        Optional<Entry> before = Optional.ofNullable(session.get(real)).or(() -> saved(real));
        List<String> changed =
                before.map(entry -> changed(entry.files(), files.runnable())).orElse(List.of());
        boolean trusted = before.isPresent()
                && changed.isEmpty()
                && before.get().repository().equals(key(repository));
        return new Inspection(real, repository, files, before.isPresent(), changed, trusted);
    }

    /**
     * Lets agents run in the folder from now on, as long as it stays as {@code seen}: what the user was shown, not what
     * it holds by now.
     *
     * @throws IOException when the answer cannot be kept: it still counts for this run
     */
    public synchronized void trust(Inspection seen) throws IOException {
        Entry entry = new Entry(key(seen.repository()), seen.files().runnable());
        session.put(seen.folder(), entry);
        // A list that cannot be read is left as it is: written over, every other folder in it would be asked about
        // again
        List<String> lines = new ArrayList<>(readLines().stream()
                .filter(line -> !folderOf(line).equals(Optional.of(seen.folder().toString())))
                .toList());
        ObjectNode line = JSON.createObjectNode();
        line.put("folder", seen.folder().toString());
        line.put("repository", entry.repository());
        ObjectNode files = line.putObject("files");
        entry.files().forEach(files::put);
        lines.add(JSON.writeValueAsString(line));
        Files.createDirectories(file.toAbsolutePath().getParent());
        WholeFile.write(file, ".trusted", (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Trusts {@code worktree} as the user trusted {@code source}, the clone it was made from, when it brings nothing
     * new: each file that can make an agent run something is there, unchanged, in the clone they trusted.
     *
     * @return the worktree, trusted, or as {@code worktree} was when it must be asked about
     */
    Inspection inherit(Path source, Inspection worktree) throws IOException {
        Inspection from = inspect(source);
        if (worktree.trusted()
                || !from.trusted()
                || !key(from.repository()).equals(key(worktree.repository()))
                || !from.files()
                        .runnable()
                        .entrySet()
                        .containsAll(worktree.files().runnable().entrySet())) {
            return worktree;
        }
        try {
            trust(worktree);
        } catch (IOException unsaved) {
            // It still counts for this run
        }
        return inspect(worktree.folder());
    }

    /**
     * Passes only when agents may run in {@code folder} as it is at this moment.
     *
     * @throws UntrustedForAgentsException when the user must trust it first, or again
     * @throws UntrustedFolderException when git itself may not run there
     * @throws IOException when it cannot be checked, with a message for the user
     */
    void require(Path folder) throws IOException {
        Inspection now = inspect(folder);
        if (now.trusted()) {
            return;
        }
        if (!now.known()) {
            throw new UntrustedForAgentsException(now, "Agents may not run in this folder: trust it first");
        }
        throw new UntrustedForAgentsException(
                now,
                now.changed().isEmpty()
                        ? "This folder now holds another repository: trust it again before an agent runs in it"
                        : "Agent files changed since you trusted this folder: "
                                + Transcript.oneLine(String.join(", ", now.changed())));
    }

    private static String key(Optional<String> repository) {
        return repository.orElse("").toLowerCase(Locale.ROOT);
    }

    private static List<String> changed(Map<String, String> before, Map<String, String> now) {
        TreeSet<String> names = new TreeSet<>(before.keySet());
        names.addAll(now.keySet());
        names.removeIf(name -> before.containsKey(name) && before.get(name).equals(now.get(name)));
        return List.copyOf(names);
    }

    private Optional<Entry> saved(Path folder) {
        Optional<Entry> found = Optional.empty();
        for (String line : lines()) {
            JsonNode entry = parse(line);
            if (folder.toString().equals(entry.path("folder").asText())
                    && entry.path("files").isObject()) {
                Map<String, String> files = new TreeMap<>();
                entry.path("files")
                        .properties()
                        .forEach(
                                file -> files.put(file.getKey(), file.getValue().asText()));
                found = Optional.of(new Entry(entry.path("repository").asText(), files));
            }
        }
        return found;
    }

    private static Optional<String> folderOf(String line) {
        return Optional.ofNullable(parse(line).path("folder").textValue());
    }

    /** A line someone broke trusts nothing. */
    private static JsonNode parse(String line) {
        try {
            JsonNode node = JSON.readTree(line);
            return node == null ? JSON.createObjectNode() : node;
        } catch (JsonProcessingException broken) {
            return JSON.createObjectNode();
        }
    }

    /** The list as it is trusted from: one that cannot be read trusts nothing. */
    private List<String> lines() {
        try {
            return readLines();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    private List<String> readLines() throws IOException {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .filter(line -> !line.isBlank())
                    .toList();
        } catch (IOException unreadable) {
            // The system's message is the path alone, or a byte count
            throw new IOException("the list of trusted folders could not be read: " + file, unreadable);
        }
    }
}
