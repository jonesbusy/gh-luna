package io.github.jonesbusy.ghluna.tui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The emoji shortcodes GitHub reads in a text, such as {@code :white_check_mark:}. One it draws as a picture of its own
 * ({@code :octocat:}) has no character to stand for it, and stays as typed.
 */
final class Emoji {

    /** A shortcode, never inside a word: {@code 10:100:20} is none. */
    private static final Pattern SHORTCODE = Pattern.compile("(?<![\\w\\\\]):([a-z0-9_+-]{1,50}):(?!\\w)");

    /** Read on the first text that may hold one. */
    private static final class Known {

        private static final Map<String, String> BY_NAME = read();

        private static Map<String, String> read() {
            InputStream file = Objects.requireNonNull(Emoji.class.getResourceAsStream("emoji.txt"), "emoji.txt");
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(file, StandardCharsets.UTF_8))) {
                return lines.lines()
                        .filter(line -> !line.startsWith("#"))
                        .map(line -> line.split(" ", 2))
                        .collect(Collectors.toUnmodifiableMap(entry -> entry[0], entry -> entry[1]));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private Emoji() {}

    /** The text with each shortcode that starts at a place {@code readable} accepts, asked in order, as its emoji. */
    static String read(String text, IntPredicate readable) {
        Matcher matcher = SHORTCODE.matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        int from = 0;
        int at = 0;
        while (matcher.find(at)) {
            String emoji = readable.test(matcher.start()) ? Known.BY_NAME.get(matcher.group(1)) : null;
            if (emoji == null) {
                // The colon that ends what is no shortcode may start one
                at = matcher.end() - 1;
                continue;
            }
            out.append(text, from, matcher.start()).append(emoji);
            from = matcher.end();
            at = from;
        }
        return from == 0 ? text : out.append(text, from, text.length()).toString();
    }
}
