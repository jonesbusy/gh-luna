package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Reads the agent's own record of one conversation, again and again while its tab is open, and says only what changed.
 * A record is text from outside: only its last {@link #MAX_BYTES} are read, and a line written in part is skipped.
 */
public final class RecordReader {

    /** The most of a record read, from its end: the first turns of a longer one are left out. */
    static final int MAX_BYTES = 8 * 1024 * 1024;

    /** How many folders of an agent's records are looked through for one whose folder name is not the expected one. */
    private static final int MAX_FOLDERS = 5000;

    /** Reads OpenCode's record, which only its own command prints. */
    @FunctionalInterface
    interface Export {
        Optional<String> read() throws IOException;
    }

    private final boolean write;
    private final AgentKind kind;
    private final Path folder;
    private final String session;
    private final Function<String, String> environment;
    private final Export export;

    private Optional<Path> file = Optional.empty();
    private Optional<Stamp> stamp = Optional.empty();
    private Optional<Conversation> last = Optional.empty();

    private record Stamp(long size, Instant modified) {}

    RecordReader(AgentKind kind, Path folder, String session, Function<String, String> environment, Export export) {
        this(kind, folder, session, environment, export, false);
    }

    RecordReader(
            AgentKind kind,
            Path folder,
            String session,
            Function<String, String> environment,
            Export export,
            boolean write) {
        this.write = write;
        this.kind = kind;
        this.folder = folder;
        this.session = session;
        this.environment = environment;
        this.export = export;
    }

    /**
     * The conversation as its record holds it now, when it changed since the last call; empty when it did not, or when
     * the agent wrote no record yet.
     */
    public synchronized Optional<Conversation> changed() throws IOException {
        Optional<Conversation> now = kind.exportsRecord() ? exported() : fromFile();
        if (now.isEmpty() || now.equals(last)) {
            return Optional.empty();
        }
        // A file being rewritten or a partial export can briefly have no complete turns.
        if (now.get().turns().isEmpty()
                && now.get().refusal().isEmpty()
                && last.flatMap(Conversation::last).isPresent()) {
            return Optional.empty();
        }
        last = now;
        return now;
    }

    private Optional<Conversation> exported() throws IOException {
        Optional<String> text = export.read();
        return text.map(document -> new OpenCodeRecord().document(document));
    }

    private Optional<Conversation> fromFile() throws IOException {
        if (kind == AgentKind.CODEX || file.isEmpty() || !Files.isRegularFile(file.get(), LinkOption.NOFOLLOW_LINKS)) {
            Optional<Path> found = find();
            if (!found.equals(file)) {
                file = found;
                stamp = Optional.empty();
            }
        }
        if (file.isEmpty()) {
            return Optional.empty();
        }
        BasicFileAttributes attributes =
                Files.readAttributes(file.get(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        Stamp now = new Stamp(attributes.size(), attributes.lastModifiedTime().toInstant());
        if (stamp.equals(Optional.of(now)) && last.isPresent()) {
            return last;
        }
        Tail tail = tail(file.get());
        AgentRecord record = switch (kind) {
            case CLAUDE -> new ClaudeRecord();
            case COPILOT -> new CopilotRecord();
            case CODEX -> new CodexRecord(write);
            case PI, OPENCODE -> new PiRecord();
        };
        String asked = last.flatMap(Conversation::last)
                .map(Conversation.Turn::question)
                .orElse("");
        Conversation read = record.lines(tail.text().lines().toList(), tail.cut(), asked);
        stamp = Optional.of(now);
        return Optional.of(read);
    }

    /** The end of a file, from its first whole line, decoded whatever bytes it holds. */
    record Tail(String text, boolean cut) {}

    static Tail tail(Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long size = channel.size();
            boolean cut = size > MAX_BYTES;
            long start = cut ? size - MAX_BYTES : 0;
            ByteBuffer bytes = ByteBuffer.allocate((int) Math.min(size, MAX_BYTES));
            while (bytes.hasRemaining() && channel.read(bytes, start + bytes.position()) > 0) {
                // read until the buffer is full or the file ends
            }
            bytes.flip();
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE)
                    .decode(bytes)
                    .toString();
            if (cut) {
                int line = text.indexOf('\n');
                text = line < 0 ? "" : text.substring(line + 1);
            }
            return new Tail(text, cut);
        }
    }

    /** Where the agent keeps this conversation: in the folder named after the clone, or in any other of its folders. */
    private Optional<Path> find() throws IOException {
        return switch (kind) {
            case CLAUDE -> {
                Path projects = claudeHome().resolve("projects");
                String name = session + ".jsonl";
                Path expected = projects.resolve(claudeFolder(folder)).resolve(name);
                yield Files.isRegularFile(expected, LinkOption.NOFOLLOW_LINKS)
                        ? Optional.of(expected)
                        : search(projects, name::equals);
            }
            case PI -> {
                Path sessions = piSessions();
                String suffix = "_" + session + ".jsonl";
                Path expected = sessions.resolve(piFolder(folder));
                Optional<Path> found = inside(expected, each -> each.endsWith(suffix));
                yield found.isPresent() ? found : search(sessions, each -> each.endsWith(suffix));
            }
            case COPILOT ->
                Optional.of(copilotHome(environment)
                                .resolve("session-state")
                                .resolve(session)
                                .resolve("events.jsonl"))
                        .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS));
            case CODEX -> codexRollout();
            case OPENCODE -> Optional.empty();
        };
    }

    /**
     * In the folder of the day the thread started, by the clock of that machine: a thread's id begins with its time. A
     * thread taken back to an earlier question goes on in a second file, with an id of its own after the thread's.
     */
    private Optional<Path> codexRollout() throws IOException {
        if (!session.matches("[0-9a-f]{8}-[0-9a-f]{4}-7.*")) {
            return Optional.empty();
        }
        long started = Long.parseLong(session.substring(0, 8) + session.substring(9, 13), 16);
        LocalDate day =
                Instant.ofEpochMilli(started).atZone(ZoneId.systemDefault()).toLocalDate();
        Pattern name = Pattern.compile("rollout-.*-" + Pattern.quote(session) + "(_[0-9a-f-]+)?\\.jsonl");
        Optional<Path> newest = Optional.empty();
        for (LocalDate each : List.of(day.minusDays(1), day, day.plusDays(1))) {
            Path folder = codexHome(environment)
                    .resolve("sessions")
                    .resolve(each.format(DateTimeFormatter.ofPattern("yyyy/MM/dd")));
            for (Path file : all(folder, file -> name.matcher(file).matches())) {
                if (newest.isEmpty()
                        || Files.getLastModifiedTime(file).compareTo(Files.getLastModifiedTime(newest.get())) > 0) {
                    newest = Optional.of(file);
                }
            }
        }
        return newest;
    }

    /** Copilot CLI's folder of settings and records. */
    static Path copilotHome(Function<String, String> environment) {
        return configured(environment, "COPILOT_HOME")
                .orElseGet(() -> home(environment).resolve(".copilot"));
    }

    /** Codex's folder of settings, credentials and records. */
    static Path codexHome(Function<String, String> environment) {
        return configured(environment, "CODEX_HOME")
                .orElseGet(() -> home(environment).resolve(".codex"));
    }

    private Path claudeHome() {
        return configured("CLAUDE_CONFIG_DIR").orElseGet(() -> home().resolve(".claude"));
    }

    private Path piSessions() {
        return configured("PI_CODING_AGENT_SESSION_DIR")
                .orElseGet(() -> configured("PI_CODING_AGENT_DIR")
                        .orElseGet(() -> home().resolve(".pi").resolve("agent"))
                        .resolve("sessions"));
    }

    private Optional<Path> configured(String variable) {
        return configured(environment, variable);
    }

    private static Optional<Path> configured(Function<String, String> environment, String variable) {
        return Optional.ofNullable(environment.apply(variable))
                .filter(value -> !value.isBlank())
                .map(Path::of)
                .filter(Path::isAbsolute);
    }

    private Path home() {
        return home(environment);
    }

    private static Path home(Function<String, String> environment) {
        return Path.of(Objects.requireNonNullElse(environment.apply("HOME"), System.getProperty("user.home")));
    }

    /** Claude Code's folder name for a clone: every character but a letter or a digit becomes {@code -}. */
    static String claudeFolder(Path folder) {
        return folder.toString().replaceAll("[^A-Za-z0-9]", "-");
    }

    /** pi's folder name for a clone: {@code --}, the path without its first {@code /} and each {@code /} a {@code -}. */
    static String piFolder(Path folder) {
        String path = folder.toString().replace('\\', '/').replace(":", "");
        return "--" + path.replaceFirst("^/", "").replace('/', '-') + "--";
    }

    private static Optional<Path> search(Path root, Predicate<String> named) throws IOException {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        Optional<Path> direct = inside(root, named);
        if (direct.isPresent()) {
            return direct;
        }
        int seen = 0;
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(root)) {
            for (Path each : folders) {
                if (++seen > MAX_FOLDERS) {
                    break;
                }
                if (Files.isDirectory(each, LinkOption.NOFOLLOW_LINKS)) {
                    Optional<Path> found = inside(each, named);
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Path> inside(Path folder, Predicate<String> named) throws IOException {
        return all(folder, named).stream().findFirst();
    }

    private static List<Path> all(Path folder, Predicate<String> named) throws IOException {
        List<Path> found = new ArrayList<>();
        if (Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
                for (Path each : files) {
                    if (named.test(each.getFileName().toString())
                            && Files.isRegularFile(each, LinkOption.NOFOLLOW_LINKS)) {
                        found.add(each);
                    }
                }
            }
        }
        return found;
    }
}
