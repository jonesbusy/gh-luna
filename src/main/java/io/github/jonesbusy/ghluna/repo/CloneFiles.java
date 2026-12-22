package io.github.jonesbusy.ghluna.repo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Reads a file of a clone for the file viewer, finds the file the editor may open, and checks that a file read from GitHub is text. Nothing here writes. */
public final class CloneFiles {

    /** Larger files are not shown: the viewer keeps the whole text in memory and colours it on screen. */
    public static final long MAX_BYTES = 1024 * 1024;

    private CloneFiles() {}

    /**
     * The text of {@code path} inside {@code clone}. Refused as {@link #contained} refuses it, when it is not a file,
     * when the file is larger than {@link #MAX_BYTES}, or when it is not UTF-8 text.
     */
    public static String read(Path clone, String path) throws IOException {
        Path real = contained(clone, path);
        if (!Files.isRegularFile(real)) {
            throw new IOException(path + " is not a file");
        }
        long size = Files.size(real);
        if (size > MAX_BYTES) {
            throw new IOException(tooLarge(size));
        }
        return text(Files.readAllBytes(real));
    }

    /**
     * The real path of {@code path} inside {@code clone}, links followed, for the editor. Refused as {@link #contained}
     * refuses it, or when it is something other than a file. A missing file that is not a link is allowed: the editor
     * creates it inside the clone.
     */
    public static Path editable(Path clone, String path) throws IOException {
        Path real = contained(clone, path);
        if (Files.exists(real, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(real, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(path + " is not a file");
        }
        return real;
    }

    /**
     * The real path of {@code path} inside {@code clone}, links followed. Refused when it leaves the clone (through
     * {@code ..} or a link of the file or of a folder above it), when a link points to nothing, or when it lands in a
     * {@code .git} folder. A committed link is recreated by git, so its target is the repository's choice.
     */
    public static Path contained(Path clone, String path) throws IOException {
        Path root = clone.toRealPath();
        Path file = root.resolve(path).normalize();
        if (!file.startsWith(root) || file.equals(root)) {
            throw new IOException(path + " is outside the clone");
        }
        Path folder;
        try {
            folder = file.getParent().toRealPath();
        } catch (NoSuchFileException missing) {
            throw new IOException(path + " is not a file", missing);
        }
        Path real;
        if (Files.isSymbolicLink(file)) {
            try {
                real = file.toRealPath();
            } catch (NoSuchFileException dangling) {
                throw new IOException(path + " links to a missing file: " + Files.readSymbolicLink(file), dangling);
            }
        } else {
            real = folder.resolve(file.getFileName());
        }
        if (!real.startsWith(root)) {
            throw new IOException(path + " links outside the clone, to " + real);
        }
        for (Path name : root.relativize(real)) {
            if (name.toString().equalsIgnoreCase(".git")) {
                throw new IOException(path + " links into git's own files, to " + real);
            }
        }
        return real;
    }

    /** The bytes of a file as text, with Unix line ends. Refused when they hold a NUL byte or are not UTF-8. */
    public static String text(byte[] bytes) throws IOException {
        for (byte value : bytes) {
            if (value == 0) {
                throw new IOException("A binary file: nothing to show");
            }
        }
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
                    .replace("\r\n", "\n");
        } catch (CharacterCodingException e) {
            throw new IOException("Not UTF-8 text: nothing to show", e);
        }
    }

    /** The refusal of a file over {@link #MAX_BYTES}. */
    public static String tooLarge(long size) {
        return "Too large to show here (" + size / 1024 + " KB)";
    }
}
