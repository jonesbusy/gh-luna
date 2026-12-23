package io.github.jonesbusy.ghluna.github;

/**
 * The kinds of security alert a repository's security popup lists, one section each, in the order the popup shows them,
 * Tab moving from one to the next. Each later kind (secret scanning, advisories) is a constant here and a case in
 * {@link SecurityClient}.
 */
public enum SecurityKind {
    DEPENDABOT("Dependabot", "Dependabot alerts", "Dependabot alerts"),
    CODE_SCANNING("Code scanning", "code scanning alerts", "Code scanning alerts");

    private final String label;
    private final String title;
    private final String permission;

    SecurityKind(String label, String title, String permission) {
        this.label = label;
        this.title = title;
        this.permission = permission;
    }

    /** The section's short name, as its tab shows it. */
    public String label() {
        return label;
    }

    /** The alerts' name in a sentence: "Cannot read the Dependabot alerts". */
    public String title() {
        return title;
    }

    /** The fine-grained token's repository permission that reads them, which says "Read-only" when granted. */
    public String permission() {
        return permission;
    }
}
