package io.github.jonesbusy.ghluna.tui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * A filter keyword split into terms, in the manner of GitHub's search box: words are matched one by one, {@code
 * key:value} narrows on one field, a leading {@code -} excludes, and double quotes keep spaces in a word. Every term
 * must hold. A key the list does not know is matched as plain text, so a typed colon never hides everything, and a key
 * with no value yet ({@code label:} half typed) is left out until its value is typed.
 *
 * @param terms the terms, lowercased
 */
public record FilterQuery(List<Term> terms) {

    /** A qualifier's name: a quoted phrase with a colon in it ({@code "feat: x"}) is text, not a key. */
    private static final Pattern KEY = Pattern.compile("[a-z][a-z-]*");

    /**
     * One term of the keyword.
     *
     * @param key the qualifier before the colon, empty for a plain word
     * @param value the text to look for, lowercased
     * @param negated whether the term excludes what it matches
     */
    public record Term(Optional<String> key, String value, boolean negated) {

        /** The term as typed, without its minus sign: what a plain-text match looks for. */
        public String text() {
            return key.map(name -> name + ":" + value).orElse(value);
        }
    }

    public FilterQuery {
        terms = List.copyOf(terms);
    }

    public static FilterQuery parse(String keyword) {
        List<Term> terms = new ArrayList<>();
        for (String word : words(keyword.toLowerCase(Locale.ROOT))) {
            boolean negated = word.startsWith("-") && word.length() > 1;
            String body = negated ? word.substring(1) : word;
            int colon = body.indexOf(':');
            boolean keyed = colon > 0 && KEY.matcher(body.substring(0, colon)).matches();
            if (keyed && colon == body.length() - 1) {
                continue;
            }
            Optional<String> key = keyed ? Optional.of(body.substring(0, colon)) : Optional.empty();
            String value = key.isPresent() ? unquote(body.substring(colon + 1)) : unquote(body);
            if (!value.isEmpty()) {
                terms.add(new Term(key, value, negated));
            }
        }
        return new FilterQuery(terms);
    }

    /**
     * The qualifiers to show while the keyword is typed. With no word started, the keys of {@code vocabulary}, one per
     * key ({@code is:pr} and {@code is:draft} give {@code is:}); otherwise the qualifiers the last word, without its
     * minus sign, could still become.
     *
     * @param vocabulary every qualifier the list knows, as typed: {@code label:} for a key that takes any value,
     *     {@code is:draft} for a fixed one
     */
    public static List<String> suggestions(String keyword, List<String> vocabulary) {
        if (insideQuote(keyword)) {
            return List.of();
        }
        String word = keyword.substring(keyword.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT);
        if (word.startsWith("-")) {
            word = word.substring(1);
        }
        if (word.isEmpty()) {
            Map<String, List<String>> byKey = new LinkedHashMap<>();
            for (String qualifier : vocabulary) {
                String key = qualifier.substring(0, qualifier.indexOf(':') + 1);
                byKey.computeIfAbsent(key, ignored -> new ArrayList<>()).add(qualifier);
            }
            return byKey.entrySet().stream()
                    .map(entry -> entry.getValue().size() > 1
                            ? entry.getKey()
                            : entry.getValue().getFirst())
                    .toList();
        }
        String started = word;
        return vocabulary.stream()
                .filter(qualifier -> qualifier.startsWith(started) && !qualifier.equals(started))
                .toList();
    }

    /**
     * The keyword after Tab: the last word, when started, completed as far as every qualifier it could become agrees. A
     * single qualifier is completed in full, and a space follows it unless it still waits for a value ({@code label:}).
     * The keyword is unchanged when no qualifier fits.
     */
    public static String complete(String keyword, List<String> vocabulary) {
        int start = keyword.lastIndexOf(' ') + 1;
        String word = keyword.substring(start);
        String sign = word.startsWith("-") ? "-" : "";
        List<String> options = suggestions(keyword, vocabulary);
        if (word.length() == sign.length() || options.isEmpty()) {
            return keyword;
        }
        String common = options.getFirst();
        for (String option : options) {
            int same = 0;
            while (same < common.length() && same < option.length() && common.charAt(same) == option.charAt(same)) {
                same++;
            }
            common = common.substring(0, same);
        }
        boolean whole = options.size() == 1 && !common.endsWith(":");
        return keyword.substring(0, start) + sign + common + (whole ? " " : "");
    }

    public boolean isEmpty() {
        return terms.isEmpty();
    }

    /** The terms for which {@code kept} holds, the others left out. */
    public FilterQuery only(Predicate<Term> kept) {
        return new FilterQuery(terms.stream().filter(kept).toList());
    }

    /**
     * Whether every term holds for the item. {@code qualified} answers a term with a key, empty when the key is unknown;
     * {@code text} answers a plain word, or a term whose key is unknown.
     */
    public <T> boolean matches(T item, BiPredicate<T, Term> text, BiFunction<T, Term, Optional<Boolean>> qualified) {
        for (Term term : terms) {
            boolean hit = term.key().isPresent()
                    ? qualified.apply(item, term).orElseGet(() -> text.test(item, term))
                    : text.test(item, term);
            if (hit == term.negated()) {
                return false;
            }
        }
        return true;
    }

    /** Splits on spaces, except inside double quotes. An unclosed quote runs to the end, as it does while typing. */
    private static List<String> words(String keyword) {
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < keyword.length(); index++) {
            char next = keyword.charAt(index);
            if (next == '"') {
                quoted = !quoted;
                word.append(next);
            } else if (Character.isWhitespace(next) && !quoted) {
                if (!word.isEmpty()) {
                    words.add(word.toString());
                    word.setLength(0);
                }
            } else {
                word.append(next);
            }
        }
        if (!word.isEmpty()) {
            words.add(word.toString());
        }
        return words;
    }

    private static boolean insideQuote(String keyword) {
        return keyword.chars().filter(next -> next == '"').count() % 2 == 1;
    }

    private static String unquote(String value) {
        return value.replace("\"", "");
    }

    /** Whether {@code text} holds {@code needle}, which a term already gives in lower case. */
    static boolean contains(String text, String needle) {
        return text.toLowerCase(Locale.ROOT).contains(needle);
    }
}
