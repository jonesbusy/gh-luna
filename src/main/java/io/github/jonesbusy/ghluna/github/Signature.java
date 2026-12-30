package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Locale;
import java.util.Optional;

/**
 * Whether a commit is signed, and whether GitHub verifies the signature, as its commit badge says.
 *
 * @param reason GitHub's word for why the signature is not verified, such as {@code unknown_key}; empty when verified
 *     or unsigned
 */
public record Signature(State state, String reason) {

    public enum State {
        VERIFIED,
        UNVERIFIED,
        UNSIGNED,
        LOCAL_UNSIGNED,
        LOCAL_SIGNED,
        UNAVAILABLE
    }

    public static final Signature LOCAL_UNSIGNED = new Signature(State.LOCAL_UNSIGNED, "");
    public static final Signature LOCAL_SIGNED = new Signature(State.LOCAL_SIGNED, "");
    public static final Signature UNAVAILABLE = new Signature(State.UNAVAILABLE, "");
    public static final Signature VERIFIED = new Signature(State.VERIFIED, "");
    public static final Signature UNSIGNED = new Signature(State.UNSIGNED, "");

    public Signature {
        reason = reason == null ? "" : reason;
    }

    public static Signature unverified(String reason) {
        return new Signature(State.UNVERIFIED, reason);
    }

    /** REST's {@code commit.verification}, empty when GitHub sent none. */
    static Optional<Signature> of(JsonNode verification) {
        if (!verification.isObject()) {
            return Optional.empty();
        }
        if (verification.path("verified").asBoolean(false)) {
            return Optional.of(VERIFIED);
        }
        String reason = verification.path("reason").asText("");
        boolean signed = verification.hasNonNull("signature")
                && !verification.path("signature").asText("").isBlank();
        if ("unsigned".equals(reason) || (!signed && reason.isEmpty())) {
            return Optional.of(UNSIGNED);
        }
        return Optional.of(unverified(reason));
    }

    /** Why GitHub does not verify the signature, in a few words. */
    public String why() {
        return switch (reason) {
            case "" -> "";
            case "expired_key" -> "the key has expired";
            case "not_signing_key" -> "the key cannot sign";
            case "gpgverify_error", "gpgverify_unavailable" -> "GitHub could not check it";
            case "unknown_signature_type" -> "unknown kind of signature";
            case "no_user" -> "no GitHub user has the committer's email";
            case "unverified_email" -> "the committer's email is not verified";
            case "bad_email" -> "the email in the signature is not the committer's";
            case "unknown_key" -> "the key is on no GitHub account";
            case "malformed_signature" -> "the signature cannot be read";
            case "invalid" -> "the signature does not match the commit";
            case "bad_cert" -> "the certificate is not valid";
            case "ocsp_pending" -> "the certificate is still being checked";
            case "ocsp_error", "ocsp_revoked" -> "the certificate is revoked or cannot be checked";
            default -> reason.replace('_', ' ').toLowerCase(Locale.ROOT);
        };
    }

    /** What the history shows, with the reason when it is not verified. */
    public String describe() {
        return switch (state) {
            case LOCAL_UNSIGNED -> "Unpushed · not signed";
            case LOCAL_SIGNED -> "Unpushed · signed (verification unavailable)";
            case UNAVAILABLE -> "Signature status unavailable";
            case VERIFIED -> "Verified";
            case UNSIGNED -> "Not signed";
            case UNVERIFIED -> why().isEmpty() ? "Unverified" : "Unverified: " + why();
        };
    }
}
