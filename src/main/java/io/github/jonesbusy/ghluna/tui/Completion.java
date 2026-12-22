package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The mentions and references offered while a comment or a description is written: {@code @} lists the conversation's
 * participants, then the repository's assignable users; {@code #} lists the repository's issues and pull requests.
 * Each list is read once per editor, the first time its sign is typed, and filtered as the word grows.
 *
 * @param people the assignable users, once read
 * @param peopleId the request that reads them, or 0 before the first {@code @}
 * @param items the issues and pull requests GitHub's search found, once read
 * @param itemsId the request that reads them, or 0 before the first {@code #}
 * @param failure why a list could not be read
 * @param cursor the choice under the cursor
 * @param dismissed the word Esc closed the choices of: they stay closed while it is typed
 */
public record Completion(
        Optional<List<String>> people,
        long peopleId,
        Optional<List<WorkItem>> items,
        long itemsId,
        Optional<String> failure,
        int cursor,
        Optional<Word> dismissed) {

    /** Choices shown at once: the list scrolls past them. */
    public static final int ROWS = 5;

    /** Nothing read yet. */
    public static final Completion NONE =
            new Completion(Optional.empty(), 0, Optional.empty(), 0, Optional.empty(), 0, Optional.empty());

    public Completion {
        people = people.map(List::copyOf);
        items = items.map(List::copyOf);
        cursor = Math.max(0, cursor);
    }

    /**
     * The mention or reference being typed: the sign, where it starts and what follows it up to the cursor.
     *
     * @param sign {@code @} or {@code #}
     * @param row the line it is on
     * @param start the column of the sign
     */
    public record Word(char sign, int row, int start, String query) {

        boolean mention() {
            return sign == '@';
        }

        /** The same word, however much of it is typed. */
        boolean sameAs(Word other) {
            return sign == other.sign && row == other.row && start == other.start;
        }
    }

    /**
     * A choice: what it puts in place of the word, and how the list shows it.
     *
     * @param insert the text that replaces the word, a space included
     * @param label the mention or the reference
     * @param detail what it is: a participant, or an item's title and state
     */
    public record Choice(String insert, String label, String detail) {}

    /**
     * The word under the cursor when it is a mention or a reference: {@code @} then letters, digits and dashes, or
     * {@code #} then letters, digits, dashes and underscores. The sign starts the line or follows a space or an opening
     * bracket, so an address or a heading's second {@code #} is no reference.
     */
    public static Optional<Word> wordAt(TextEdit edit) {
        String line = edit.lines().get(edit.row());
        int column = edit.column();
        int index = column;
        while (index > 0 && wordCharacter(line.charAt(index - 1))) {
            index--;
        }
        if (index == 0) {
            return Optional.empty();
        }
        char sign = line.charAt(index - 1);
        if (sign != '@' && sign != '#') {
            return Optional.empty();
        }
        int start = index - 1;
        if (start > 0 && !opening(line.charAt(start - 1))) {
            return Optional.empty();
        }
        String query = line.substring(index, column);
        if (sign == '@' && query.contains("_")) {
            return Optional.empty();
        }
        return Optional.of(new Word(sign, edit.row(), start, query));
    }

    private static boolean wordCharacter(char character) {
        return Character.isLetterOrDigit(character) || character == '-' || character == '_';
    }

    private static boolean opening(char character) {
        return Character.isWhitespace(character) || character == '(' || character == '[';
    }

    /**
     * The choices on screen for the word being typed.
     *
     * @param reading whether the list the word needs is still being read
     * @param failure why it could not be read
     */
    public record Offer(Word word, List<Choice> choices, boolean reading, Optional<String> failure) {

        public Offer {
            choices = List.copyOf(choices);
        }

        /** Whether Enter, Tab and the arrows pick a choice rather than edit the text. */
        public boolean picking() {
            return !choices.isEmpty();
        }
    }

    /**
     * What the editor offers now: the choices for the word under the cursor, or empty when no word is typed, Esc closed
     * it, or nothing matches once its list is read.
     */
    public Optional<Offer> offer(
            TextEdit edit, List<String> participants, Optional<String> login, List<WorkItem> held, int number) {
        return active(edit).flatMap(word -> {
            List<Choice> found = choices(word, participants, login, held, number);
            boolean wait = reading(word);
            Optional<String> why = word.mention()
                    ? failure.filter(ignored -> people.isEmpty())
                    : failure.filter(ignored -> items.isEmpty());
            return found.isEmpty() && !wait && why.isEmpty()
                    ? Optional.empty()
                    : Optional.of(new Offer(word, found, wait, why));
        });
    }

    /** The word typed, unless Esc closed its choices. */
    public Optional<Word> active(TextEdit edit) {
        return wordAt(edit).filter(word -> dismissed.filter(word::sameAs).isEmpty());
    }

    /** Whether the list the word needs is being read. */
    public boolean reading(Word word) {
        return word.mention() ? people.isEmpty() && peopleId != 0 : items.isEmpty() && itemsId != 0;
    }

    /** Whether the list the word needs has not been asked for yet. */
    public boolean unread(Word word) {
        return word.mention() ? peopleId == 0 : itemsId == 0;
    }

    /**
     * The choices for the word, filtered by what follows its sign: the ones that start with it first. A mention offers
     * the {@code participants} first, then the assignable users, never the signed-in {@code login}, a bot or a deleted
     * account. A reference offers the items read, then the {@code held} ones the tabs listed, never the item being
     * written on ({@code number}).
     */
    public List<Choice> choices(
            Word word, List<String> participants, Optional<String> login, List<WorkItem> held, int number) {
        String query = word.query().toLowerCase(Locale.ROOT);
        if (word.mention()) {
            Map<String, Choice> found = new LinkedHashMap<>();
            for (String name : participants) {
                person(found, name, "in the conversation", login);
            }
            for (String name : people.orElse(List.of())) {
                person(found, name, "can be assigned", login);
            }
            return ranked(found.values(), choice -> choice.label().substring(1).toLowerCase(Locale.ROOT), query);
        }
        Map<Integer, Choice> found = new LinkedHashMap<>();
        for (WorkItem item : items.orElse(List.of())) {
            reference(found, item, number);
        }
        for (WorkItem item : held) {
            reference(found, item, number);
        }
        return ranked(
                found.values(),
                choice -> choice.label().substring(1) + " " + choice.detail().toLowerCase(Locale.ROOT),
                query);
    }

    private static void person(Map<String, Choice> found, String name, String detail, Optional<String> login) {
        if (name.isBlank()
                || name.endsWith("[bot]")
                || name.equalsIgnoreCase("ghost")
                || login.filter(name::equalsIgnoreCase).isPresent()) {
            return;
        }
        found.putIfAbsent(name.toLowerCase(Locale.ROOT), new Choice("@" + name + " ", "@" + name, detail));
    }

    private static void reference(Map<Integer, Choice> found, WorkItem item, int number) {
        if (item.number() == number) {
            return;
        }
        String kind = item.kind() == WorkItem.Kind.PULL_REQUEST ? "pull request" : "issue";
        String state = item.state().name().toLowerCase(Locale.ROOT);
        found.putIfAbsent(
                item.number(),
                new Choice("#" + item.number() + " ", "#" + item.number(), item.title() + " · " + kind + " " + state));
    }

    /** The choices whose text holds every word of the query, those whose text starts with it first. */
    private static List<Choice> ranked(
            Iterable<Choice> choices, java.util.function.Function<Choice, String> text, String query) {
        List<String> words = List.of(query.split("[\\s_-]+")).stream()
                .filter(part -> !part.isEmpty())
                .toList();
        List<Choice> first = new ArrayList<>();
        List<Choice> then = new ArrayList<>();
        for (Choice choice : choices) {
            String haystack = text.apply(choice);
            if (haystack.startsWith(query)) {
                first.add(choice);
            } else if (!words.isEmpty() && words.stream().allMatch(haystack::contains)) {
                then.add(choice);
            }
        }
        first.addAll(then);
        return List.copyOf(first);
    }

    /** The text with the word replaced by the choice, the cursor after it. */
    public static TextEdit accepted(TextEdit edit, Word word, Choice choice) {
        List<String> lines = new ArrayList<>(edit.lines());
        String line = lines.get(word.row());
        int end = word.start() + 1 + word.query().length();
        // A space already after the word is kept rather than doubled
        String rest = line.substring(end);
        String insert = rest.startsWith(" ") ? choice.insert().stripTrailing() : choice.insert();
        lines.set(word.row(), line.substring(0, word.start()) + insert + rest);
        int column = word.start() + insert.length() + (rest.startsWith(" ") ? 1 : 0);
        return new TextEdit(lines, word.row(), column);
    }

    Completion moved(int delta, int size) {
        return withCursor(size == 0 ? 0 : Math.floorMod(cursor + delta, size));
    }

    Completion withCursor(int value) {
        return new Completion(people, peopleId, items, itemsId, failure, value, dismissed);
    }

    /** After an edit: the cursor goes back to the first choice, as the list has changed. */
    Completion edited() {
        return withCursor(0);
    }

    Completion dismissing(Word word) {
        return new Completion(people, peopleId, items, itemsId, failure, 0, Optional.of(word));
    }

    Completion askingPeople(long requestId) {
        return new Completion(people, requestId, items, itemsId, failure, cursor, dismissed);
    }

    Completion askingItems(long requestId) {
        return new Completion(people, peopleId, items, requestId, failure, cursor, dismissed);
    }

    Completion withPeople(List<String> value) {
        return new Completion(Optional.of(value), peopleId, items, itemsId, failure, cursor, dismissed);
    }

    Completion withItems(List<WorkItem> value) {
        return new Completion(people, peopleId, Optional.of(value), itemsId, failure, cursor, dismissed);
    }

    Completion withFailure(String message) {
        return new Completion(people, peopleId, items, itemsId, Optional.of(message), cursor, dismissed);
    }

    /**
     * The authors of a conversation held as {@link DetailScreen#conversation()} has it, the description first: the
     * newest comment's author first, the description's last.
     */
    static List<String> participants(List<Comment> conversation) {
        List<String> names = new ArrayList<>();
        for (int index = 1; index < conversation.size(); index++) {
            names.add(conversation.get(index).author());
        }
        if (!conversation.isEmpty()) {
            names.add(conversation.getFirst().author());
        }
        return names;
    }
}
