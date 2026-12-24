package io.github.jonesbusy.ghluna.github;

/**
 * The kinds of security alert a repository's security popup lists, one section each, in the order the popup shows them.
 * Each later kind (code scanning, secret scanning, advisories) is a constant here and a case in {@link SecurityClient}.
 */
public enum SecurityKind {
    DEPENDABOT("Dependabot", "Dependabot alerts");

    private final String label;
    private final String title;

    SecurityKind(String label, String title) {
        this.label = label;
        this.title = title;
    }

    /** The section's short name, as its tab shows it. */
    public String label() {
        return label;
    }

    /** The alerts' name in a sentence: "Cannot read the Dependabot alerts". */
    public String title() {
        return title;
    }
}
