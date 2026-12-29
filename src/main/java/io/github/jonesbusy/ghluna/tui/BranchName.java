package io.github.jonesbusy.ghluna.tui;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** The name of a branch created from an issue: the one suggested, and what git would refuse. */
final class BranchName {

    static final int SUGGESTED_LENGTH = 60;

    private static final Pattern FORBIDDEN = Pattern.compile("[\\s\\p{Cntrl}~^:?*\\[\\\\]|\\.\\.|@\\{|//|/\\.");

    private BranchName() {}

    /** {@code <number>-<title in kebab-case>}, as GitHub suggests it, without accents. */
    static String suggested(int number, String title) {
        String words = Normalizer.normalize(title, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", "-");
        String name = (number + "-" + words).replaceAll("-{2,}", "-");
        if (name.length() > SUGGESTED_LENGTH) {
            int end = Character.isHighSurrogate(name.charAt(SUGGESTED_LENGTH - 1))
                    ? SUGGESTED_LENGTH - 1
                    : SUGGESTED_LENGTH;
            name = name.substring(0, end);
        }
        return name.replaceAll("-+$", "");
    }

    /** Why git would refuse {@code name} (git check-ref-format), in words. */
    static Optional<String> refusal(String name) {
        if (name.isBlank()) {
            return Optional.of("A branch needs a name");
        }
        boolean valid = !FORBIDDEN.matcher(name).find()
                && !name.startsWith("-")
                && !name.startsWith("/")
                && !name.startsWith(".")
                && !name.endsWith("/")
                && !name.endsWith(".")
                && !name.contains(".lock/")
                && !name.endsWith(".lock")
                && !name.equals("@")
                && !name.equals("HEAD");
        return valid ? Optional.empty() : Optional.of("Not a branch name: " + name);
    }
}
