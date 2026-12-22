package io.github.jonesbusy.ghluna.git;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A stash of the clone, as {@code git stash list} names it.
 *
 * @param ref the name git takes, {@code stash@{0}} for the newest
 * @param branch the branch it was made on, empty when git did not say
 * @param message its message, or the subject of the commit it was made on for one stashed without a message
 * @param date when it was made, when git gave a readable date
 */
public record GitStash(String ref, Optional<String> branch, String message, Optional<Instant> date) {

    private static final Pattern REF = Pattern.compile("stash@\\{(0|[1-9][0-9]{0,5})}");

    /** "On main: message", or "WIP on main: abc1234 subject" for a stash without a message. */
    private static final Pattern SUBJECT = Pattern.compile("(WIP on|On) ([^:]+): (.*)", Pattern.DOTALL);

    public GitStash {
        if (!REF.matcher(ref).matches()) {
            throw new IllegalArgumentException("Not a stash: " + ref);
        }
    }

    /** Whether git would read {@code ref} as one stash, and nothing else. */
    public static boolean isRef(String ref) {
        return ref != null && REF.matcher(ref).matches();
    }

    /** Reads lines of {@code %gd}, a tab, {@code %ct}, a tab, then {@code %gs}. Unreadable lines are left out. */
    static List<GitStash> parse(List<String> lines) {
        List<GitStash> stashes = new ArrayList<>();
        for (String line : lines) {
            String[] fields = line.split("\t", 3);
            if (fields.length < 3 || !isRef(fields[0].strip())) {
                continue;
            }
            Optional<Instant> date;
            try {
                date = Optional.of(Instant.ofEpochSecond(Long.parseLong(fields[1].strip())));
            } catch (NumberFormatException unreadable) {
                date = Optional.empty();
            }
            Matcher subject = SUBJECT.matcher(fields[2].strip());
            if (subject.matches()) {
                String message = subject.group(3).strip();
                if (subject.group(1).equals("WIP on")) {
                    // The commit's short hash comes first: the subject alone says what it was
                    int space = message.indexOf(' ');
                    message = space < 0 ? message : message.substring(space + 1);
                }
                stashes.add(new GitStash(
                        fields[0].strip(), Optional.of(subject.group(2).strip()), message, date));
            } else {
                stashes.add(new GitStash(fields[0].strip(), Optional.empty(), fields[2].strip(), date));
            }
        }
        return stashes;
    }
}
