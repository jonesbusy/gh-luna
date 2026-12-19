package io.github.jonesbusy.ghluna.repo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads a file of a clone for the file viewer, and checks that a file read from GitHub is text. Read-only: nothing here writes. */
public final class CloneFiles {

    /** Larger files are not shown: the viewer keeps the whole text in memory and colours it on screen. */
    public static final long MAX_BYTES = 1024 * 1024;

    private CloneFiles() {}

    /**
     * The text of {@code path} inside {@code clone}. Refused when the path leaves the clone (through {@code ..} or a
     * link), when the file is larger than {@link #MAX_BYTES}, or when it is not UTF-8 text.
     */
    public static String read(Path clone, String path) throws IOException {
        Path root = clone.toRealPath();
        Path file = root.resolve(path).normalize();
        if (!file.startsWith(root)) {
            throw new IOException(path + " is outside the clone");
        }
        if (!Files.isRegularFile(file)) {
            throw new IOException(path + " is not a file");
        }
        Path real = file.toRealPath();
        if (!real.startsWith(root)) {
            throw new IOException(path + " links outside the clone");
        }
        long size = Files.size(real);
        if (size > MAX_BYTES) {
            throw new IOException(tooLarge(size));
        }
        return text(Files.readAllBytes(real));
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
