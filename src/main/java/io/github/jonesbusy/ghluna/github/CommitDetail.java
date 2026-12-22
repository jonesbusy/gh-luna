package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What GitHub's commit page says about one commit, beyond its files: the whole message, who wrote and who committed it,
 * its parents and its signature.
 *
 * @param message the whole message, as written
 * @param parents the full hashes of its parents, the first parent first; two or more for a merge
 * @param signature whether it is signed and verified, empty when GitHub sent no verification
 */
public record CommitDetail(
        String sha,
        String message,
        Person author,
        Person committer,
        List<String> parents,
        Optional<Signature> signature) {

    private static final Pattern CO_AUTHOR =
            Pattern.compile("(?im)^\\s*co-authored-by:\\s*(.+?)\\s*(?:<([^>]*)>)?\\s*$");

    public CommitDetail {
        message = message == null ? "" : message.replace("\r", "");
        parents = List.copyOf(parents);
    }

    /**
     * A person on a commit, as git records them and GitHub matches them to an account.
     *
     * @param login the GitHub account whose email it is, empty when none matches
     * @param at when they wrote or committed it, the epoch when GitHub does not say
     */
    public record Person(String name, String email, String login, Instant at) {

        public Person {
            name = name == null ? "" : name;
            email = email == null ? "" : email;
            login = login == null ? "" : login;
            at = at == null ? Instant.EPOCH : at;
        }

        /** The person as one name: {@code Jane Doe (jdoe)}, the email when no account matches, or the login alone. */
        public String words() {
            String who = name.isBlank() ? login : name;
            if (who.isBlank()) {
                who = email.isBlank() ? "unknown" : email;
            }
            if (!login.isBlank() && !login.equalsIgnoreCase(who)) {
                return who + " (" + login + ")";
            }
            if (login.isBlank() && !email.isBlank() && !email.equalsIgnoreCase(who)) {
                return who + " <" + email + ">";
            }
            return who;
        }

        /** Whether two records name the same person: the same account, or the same name and email. */
        boolean same(Person other) {
            if (!login.isBlank() && !other.login.isBlank()) {
                return login.equalsIgnoreCase(other.login);
            }
            return name.equals(other.name) && email.equalsIgnoreCase(other.email);
        }
    }

    /** The first line of the message. */
    public String headline() {
        String text = message.strip();
        int end = text.indexOf('\n');
        return (end < 0 ? text : text.substring(0, end)).strip();
    }

    /** The message after its first line, without the blank lines around it; empty for a one-line message. */
    public String body() {
        String text = message.strip();
        int end = text.indexOf('\n');
        return end < 0 ? "" : text.substring(end + 1).strip();
    }

    /** Whether someone other than the author committed it: GitHub then names both. */
    public boolean committedByAnother() {
        return !author.same(committer);
    }

    /**
     * The people the message credits with {@code Co-authored-by} trailers, in their order, each once and never the
     * author.
     */
    public List<Person> coAuthors() {
        List<Person> people = new ArrayList<>();
        Matcher matcher = CO_AUTHOR.matcher(message);
        while (matcher.find()) {
            Person person = new Person(
                    matcher.group(1).strip(),
                    matcher.group(2) == null ? "" : matcher.group(2).strip(),
                    "",
                    Instant.EPOCH);
            if (!credited(person, author) && people.stream().noneMatch(seen -> credited(person, seen))) {
                people.add(person);
            }
        }
        return List.copyOf(people);
    }

    /** Whether a trailer names {@code other}: by the email, which is what GitHub matches, or by the name without one. */
    private static boolean credited(Person trailer, Person other) {
        if (!trailer.email().isEmpty()) {
            return trailer.email().equalsIgnoreCase(other.email());
        }
        return trailer.name().equals(other.name());
    }
}
