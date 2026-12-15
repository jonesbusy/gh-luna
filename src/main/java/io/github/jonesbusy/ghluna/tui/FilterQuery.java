package io.github.jonesbusy.ghluna.tui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;

/**
 * A filter keyword split into terms, in the manner of GitHub's search box: words are matched one by one, {@code
 * key:value} narrows on one field, a leading {@code -} excludes, and double quotes keep spaces in a word. Every term
 * must hold. A key the list does not know is matched as plain text, so a typed colon never hides everything.
 *
 * @param terms the terms, lowercased
 */
public record FilterQuery(List<Term> terms) {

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
            Optional<String> key =
                    colon > 0 && colon < body.length() - 1 ? Optional.of(body.substring(0, colon)) : Optional.empty();
            String value = key.isPresent() ? unquote(body.substring(colon + 1)) : unquote(body);
            if (!value.isEmpty()) {
                terms.add(new Term(key, value, negated));
            }
        }
        return new FilterQuery(terms);
    }

    public boolean isEmpty() {
        return terms.isEmpty();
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

    private static String unquote(String value) {
        return value.replace("\"", "");
    }
}
