package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Objects;

/**
 * How a Dependabot or code scanning alert was closed: dismissed by someone, with a reason and a comment, or fixed, or
 * dismissed by Dependabot itself. A secret scanning alert has its own {@link SecretScanningAlert.Resolution}, which
 * keeps no comment.
 *
 * @param state GitHub's word: {@code dismissed}, {@code fixed} or {@code auto_dismissed}
 * @param by who dismissed it, empty when GitHub does not say or nobody did
 * @param at when, the epoch when GitHub does not say
 * @param reason GitHub's word for why it was dismissed, such as {@code tolerable_risk} or {@code won't fix}, empty for
 *     one fixed
 * @param comment what the person who dismissed it wrote, empty for none
 */
public record AlertClosure(String state, String by, Instant at, String reason, String comment) {

    public AlertClosure {
        Objects.requireNonNull(at, "at");
    }

    /** The reason as GitHub's menu words it, or GitHub's word when it is not one gh-luna knows. */
    public String reasonLabel(SecurityKind kind) {
        return DismissReason.of(kind).stream()
                .filter(known -> known.value().equals(reason))
                .map(DismissReason::label)
                .findFirst()
                .orElse(reason.replace('_', ' '));
    }

    /** The state as people write it: {@code auto-dismissed}. */
    public String stateLabel() {
        return state.replace('_', '-');
    }
}
