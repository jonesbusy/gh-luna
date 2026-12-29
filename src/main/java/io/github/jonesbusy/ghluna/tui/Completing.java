package io.github.jonesbusy.ghluna.tui;

import java.util.Optional;

/**
 * An editor of Markdown that offers mentions and references as they are typed, as GitHub does: the comment composer,
 * the description editor, a review's summary and its line comments, and the description of a new issue or a new pull
 * request. Ctrl+R lists the user's saved replies in the same editors. A title, a commit message and a tag message complete nothing, as on GitHub.
 */
interface Completing {

    /** The text the choices complete, or empty while the keys go elsewhere: a title, a preview, a confirmation. */
    Optional<TextEdit> completing();

    /** The mentions and references offered in this editor. */
    Completion completion();

    /** The same editor offering {@code value}. */
    Completing withCompletion(Completion value);

    /** The editor once a choice replaced the word: {@code text} in place of the one completed. */
    Completing completed(TextEdit text, Completion value);
}
