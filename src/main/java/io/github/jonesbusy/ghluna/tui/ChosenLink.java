package io.github.jonesbusy.ghluna.tui;

/**
 * The link {@code ]} or {@code [} chose in a text of the repository screen that is not a comment popup's: a release's
 * notes, an alert's text, a Markdown file or the README. It holds only in the text it was chosen in, named by {@link
 * LinkedText#place}, so leaving that text drops it without a reset at each way out.
 *
 * @param place the text it was chosen in
 * @param index which of the text's links, in reading order
 */
public record ChosenLink(String place, int index) {

    public static final ChosenLink NONE = new ChosenLink("", -1);

    /** The link chosen in the text at {@code value}, or -1 when none is chosen there. */
    public int in(String value) {
        return place.equals(value) ? index : -1;
    }
}
