package io.github.jonesbusy.ghluna.github;

/**
 * The kinds of entry a repository's security popup lists, one section each, in the order the popup shows them, Tab
 * moving from one to the next. A new kind is a constant here and a case in {@link SecurityClient}.
 */
public enum SecurityKind {
    DEPENDABOT(
            "Dependabot", "Dependabot", "Dependabot alert", "Dependabot alerts", "Dependabot alerts", "write access"),
    CODE_SCANNING(
            "Code scanning",
            "Code",
            "Code scanning alert",
            "code scanning alerts",
            "Code scanning alerts",
            "write access"),
    SECRET_SCANNING(
            "Secret scanning",
            "Secrets",
            "Secret scanning alert",
            "secret scanning alerts",
            "Secret scanning alerts",
            "admin access"),
    ADVISORIES(
            "Advisories",
            "Advisories",
            "Security advisory",
            "security advisories",
            "Repository security advisories",
            "admin access (or the security manager role)");

    private final String label;
    private final String shortLabel;
    private final String singular;
    private final String title;
    private final String permission;
    private final String access;

    SecurityKind(String label, String shortLabel, String singular, String title, String permission, String access) {
        this.label = label;
        this.shortLabel = shortLabel;
        this.singular = singular;
        this.title = title;
        this.permission = permission;
        this.access = access;
    }

    /** The section's name, as its tab shows it. */
    public String label() {
        return label;
    }

    /** The tab's name where the full ones do not fit side by side: "Secrets" for "Secret scanning". */
    public String shortLabel() {
        return shortLabel;
    }

    /** One entry's name, as the page that reads it is titled: "Dependabot alert", "Security advisory". */
    public String singular() {
        return singular;
    }

    /** The entries' name in a sentence: "Cannot read the Dependabot alerts". */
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

    /** The classic token's scope that reads them: {@code security_events}, or {@code repo} for the advisories. */
    public String scope() {
        return this == ADVISORIES ? "repo" : "security_events";
    }

    /** Whether the list holds the open entries only: every advisory is listed, whatever its state. */
    public boolean openOnly() {
        return this != ADVISORIES;
    }
}
