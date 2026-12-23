package io.github.jonesbusy.ghluna.github;

/**
 * The kinds of security alert a repository's security popup lists, one section each, in the order the popup shows them,
 * Tab moving from one to the next. Each later kind (advisories) is a constant here and a case in {@link SecurityClient}.
 */
public enum SecurityKind {
    DEPENDABOT("Dependabot", "Dependabot alerts", "Dependabot alerts", "write access"),
    CODE_SCANNING("Code scanning", "code scanning alerts", "Code scanning alerts", "write access"),
    SECRET_SCANNING("Secret scanning", "secret scanning alerts", "Secret scanning alerts", "admin access");

    private final String label;
    private final String title;
    private final String permission;
    private final String access;

    SecurityKind(String label, String title, String permission, String access) {
        this.label = label;
        this.title = title;
        this.permission = permission;
        this.access = access;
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

    /** The access to the repository GitHub asks of the user who reads them: "write access", or "admin access". */
    public String access() {
        return access;
    }
}
