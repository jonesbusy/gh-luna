package io.github.jonesbusy.ghluna.tui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An agent's answer laid out from Markdown while it arrives. The paragraphs already whole are laid out once, and only the
 * last one again as words come: a long answer is not laid out whole for each word. Once the run ended, the whole answer
 * is laid out once more, so a list or a table split by a blank line reads as it should.
 */
final class AgentAnswerText {

    private static final Pattern FENCE = Pattern.compile("^\\s*(`{3,}|~{3,}).*$");

    private record Laid(String text, int width, List<CommentText.Row> rows) {}

    /** The paragraphs whole, and the last one: each changes far less often than the frames are drawn. */
    private static Laid whole = new Laid("", 0, List.of());

    private static Laid last = new Laid("", 0, List.of());

    private AgentAnswerText() {}

    /** The rows of {@code answer} at {@code width}, the whole of it laid out once {@code ended}. */
    static List<CommentText.Row> rows(String answer, int width, boolean ended) {
        if (ended) {
            return CommentText.layout(answer, width);
        }
        int split = split(answer);
        if (split <= 0) {
            return laid(answer, width, false);
        }
        List<CommentText.Row> rows = new ArrayList<>(laid(answer.substring(0, split), width, true));
        rows.add(new CommentText.Row("", CommentText.Kind.TEXT));
        rows.addAll(laid(answer.substring(split), width, false));
        return rows;
    }

    /**
     * Where the last paragraph starts: after a blank line outside a fenced block, before a line that is not indented,
     * so it cannot continue a list item. Zero when the answer has a single paragraph.
     */
    static int split(String answer) {
        int split = 0;
        boolean fenced = false;
        String fence = "";
        boolean blankBefore = false;
        int at = 0;
        while (at < answer.length()) {
            int end = answer.indexOf('\n', at);
            int next = end < 0 ? answer.length() : end + 1;
            String line = answer.substring(at, end < 0 ? answer.length() : end);
            boolean blank = line.isBlank();
            if (fenced) {
                if (CommentText.closes(line, fence)) {
                    fenced = false;
                }
            } else {
                if (blankBefore && !blank && !Character.isWhitespace(line.charAt(0))) {
                    split = at;
                }
                Matcher opening = FENCE.matcher(line);
                if (opening.matches()) {
                    fenced = true;
                    fence = opening.group(1);
                }
            }
            blankBefore = blank && !fenced;
            at = next;
        }
        return split;
    }

    private static synchronized List<CommentText.Row> laid(String text, int width, boolean paragraphs) {
        Laid kept = paragraphs ? whole : last;
        if (kept.width() == width && kept.text().equals(text)) {
            return kept.rows();
        }
        Laid fresh = new Laid(text, width, CommentText.layoutUncached(text.strip(), width));
        if (paragraphs) {
            whole = fresh;
        } else {
            last = fresh;
        }
        return fresh.rows();
    }
}
