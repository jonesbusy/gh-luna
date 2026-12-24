package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.stream.Stream;

/**
 * Why an alert is dismissed, as GitHub takes it for each kind of {@link NumberedAlert}: Dependabot's {@code
 * dismissed_reason}, code scanning's {@code dismissed_reason}, secret scanning's {@code resolution}. A repository
 * security advisory has none: GitHub does not dismiss it.
 */
public enum DismissReason {
    DEPENDABOT_FIX_STARTED(SecurityKind.DEPENDABOT, "fix_started", "A fix has already been started"),
    DEPENDABOT_NO_BANDWIDTH(SecurityKind.DEPENDABOT, "no_bandwidth", "No bandwidth to fix this"),
    DEPENDABOT_TOLERABLE_RISK(SecurityKind.DEPENDABOT, "tolerable_risk", "Risk is tolerable to this project"),
    DEPENDABOT_INACCURATE(SecurityKind.DEPENDABOT, "inaccurate", "This alert is inaccurate or incorrect"),
    DEPENDABOT_NOT_USED(SecurityKind.DEPENDABOT, "not_used", "Vulnerable code is not actually used"),
    CODE_SCANNING_FALSE_POSITIVE(SecurityKind.CODE_SCANNING, "false positive", "False positive"),
    CODE_SCANNING_WONT_FIX(SecurityKind.CODE_SCANNING, "won't fix", "Won't fix"),
    CODE_SCANNING_USED_IN_TESTS(SecurityKind.CODE_SCANNING, "used in tests", "Used in tests"),
    SECRET_SCANNING_FALSE_POSITIVE(SecurityKind.SECRET_SCANNING, "false_positive", "False positive"),
    SECRET_SCANNING_WONT_FIX(SecurityKind.SECRET_SCANNING, "wont_fix", "Won't fix"),
    SECRET_SCANNING_REVOKED(SecurityKind.SECRET_SCANNING, "revoked", "Revoked"),
    SECRET_SCANNING_USED_IN_TESTS(SecurityKind.SECRET_SCANNING, "used_in_tests", "Used in tests");

    /** The longest comment GitHub keeps with a dismissal, in characters. */
    public static final int MAX_COMMENT = 280;

    private final SecurityKind kind;
    private final String value;
    private final String label;

    DismissReason(SecurityKind kind, String value, String label) {
        this.kind = kind;
        this.value = value;
        this.label = label;
    }

    /** The reasons GitHub takes for an alert of {@code kind}, in the order its own menu lists them; none for advisories. */
    public static List<DismissReason> of(SecurityKind kind) {
        return Stream.of(values()).filter(reason -> reason.kind == kind).toList();
    }

    public SecurityKind kind() {
        return kind;
    }

    /** The word GitHub takes in the request: {@code tolerable_risk}, {@code won't fix}. */
    public String value() {
        return value;
    }

    /** The reason as GitHub's own menu words it. */
    public String label() {
        return label;
    }
}
