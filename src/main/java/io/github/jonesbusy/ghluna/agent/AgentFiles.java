package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The files of a repository that a coding agent reads by itself.
 *
 * @param runnable those that can make it run something, each by its path in the repository with a digest: hooks, MCP
 *     servers, plugins, extensions, commands, skills and permissions
 * @param instructions those that only tell it what to do
 */
public record AgentFiles(Map<String, String> runnable, List<String> instructions) {

    static final int MAX_FILES = 5_000;
    static final long MAX_BYTES = 64L * 1024 * 1024;

    private static final List<String> RUNNABLE = List.of(
            ".claude",
            ".codex",
            ".github/copilot",
            ".github/hooks",
            ".github/skills",
            ".github/agents",
            ".github/extensions",
            ".github/lsp.json",
            ".github/mcp.json",
            ".opencode",
            ".pi",
            ".agents",
            ".mcp.json",
            "opencode.json",
            "opencode.jsonc");

    private static final List<String> INSTRUCTIONS =
            List.of("AGENTS.md", "CLAUDE.md", "CLAUDE.local.md", ".github/copilot-instructions.md");

    public AgentFiles {
        runnable = Collections.unmodifiableMap(new TreeMap<>(runnable));
        instructions = List.copyOf(instructions);
    }

    /**
     * Reads the files of {@code folder}, the root of a clone. A link is followed: what it leads to counts, wherever it
     * is. A script elsewhere in the repository that a hook calls is not covered, only the hook is.
     *
     * @throws IOException when there are too many to check: what was not checked cannot be trusted
     */
    static AgentFiles read(Path folder) throws IOException {
        return read(folder, MAX_FILES, MAX_BYTES);
    }

    static AgentFiles read(Path folder, int maxFiles, long maxBytes) throws IOException {
        Reader reader = new Reader(folder, maxFiles, maxBytes);
        for (String name : RUNNABLE) {
            Path start = folder.resolve(name);
            if (Files.exists(start, LinkOption.NOFOLLOW_LINKS)) {
                Files.walkFileTree(start, Set.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, reader);
            }
        }
        List<String> instructions = new ArrayList<>(INSTRUCTIONS.stream()
                .filter(name -> Files.exists(folder.resolve(name), LinkOption.NOFOLLOW_LINKS))
                .toList());
        instructions.addAll(reader.instructions);
        return new AgentFiles(reader.runnable, instructions);
    }

    private static final class Reader extends SimpleFileVisitor<Path> {

        private final Path folder;
        private final int maxFiles;
        private long bytesLeft;
        private int visited;
        private final Map<String, String> runnable = new TreeMap<>();
        private final List<String> instructions = new ArrayList<>();

        Reader(Path folder, int maxFiles, long maxBytes) {
            this.folder = folder;
            this.maxFiles = maxFiles;
            this.bytesLeft = maxBytes;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
            count();
            String name = name(directory);
            // Packages an agent installs for its plugins, and whole worktrees: each is asked about on its own
            if (name.equals(".claude/worktrees") || name.endsWith("/node_modules")) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            if (Files.isSymbolicLink(directory)) {
                runnable.put(name, digest(directory, false));
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            count();
            String name = name(file);
            if (name.equals(".claude/CLAUDE.md") || name.startsWith(".claude/rules/")) {
                instructions.add(name);
            } else {
                runnable.put(name, digest(file, attributes.isRegularFile()));
            }
            return FileVisitResult.CONTINUE;
        }

        /** Unreadable, or a link that loops: it still counts, with a content that is not known. */
        @Override
        public FileVisitResult visitFileFailed(Path file, IOException failure) throws IOException {
            count();
            runnable.put(name(file), "unreadable");
            return FileVisitResult.CONTINUE;
        }

        private void count() throws IOException {
            if (++visited > maxFiles) {
                throw tooMany();
            }
        }

        private static IOException tooMany() {
            return new IOException("Too many agent files to check in this folder: no agent runs in it");
        }

        private String name(Path file) {
            return folder.relativize(file).toString().replace('\\', '/');
        }

        /** Of the content, and of where a link leads. A device or a pipe is never opened: reading it may not end. */
        private String digest(Path file, boolean readable) throws IOException {
            MessageDigest digest = sha256();
            if (Files.isSymbolicLink(file)) {
                digest.update(("link " + Files.readSymbolicLink(file) + "\0").getBytes(StandardCharsets.UTF_8));
            }
            if (!readable) {
                digest.update("not a file".getBytes(StandardCharsets.UTF_8));
                return HexFormat.of().formatHex(digest.digest());
            }
            byte[] buffer = new byte[64 * 1024];
            InputStream in;
            try {
                in = Files.newInputStream(file);
            } catch (IOException unreadable) {
                return "unreadable";
            }
            try (in) {
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    bytesLeft -= read;
                    if (bytesLeft < 0) {
                        throw tooMany();
                    }
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", missing);
        }
    }
}
