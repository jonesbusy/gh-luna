package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * A secret scanning alert: a credential, such as a token or a key, that GitHub found in the repository.
 *
 * <p>The secret itself is never here: {@link SecurityClient} asks GitHub to hide it and never reads its field, nor any
 * other field that may hold it (a comment, a snippet, the alert's metadata). Only its type is kept, so no screen, log,
 * error or {@code toString} can show it.
 *
 * @param secretType GitHub's identifier of the kind of secret, such as {@code github_personal_access_token}
 * @param secretTypeDisplayName its name for people, such as {@code GitHub Personal Access Token}
 * @param provider who issues the secret, such as {@code GitHub}, empty when GitHub does not say
 * @param validity whether the provider still accepts the secret: {@code active}, {@code inactive} or {@code unknown}
 * @param publiclyLeaked whether GitHub found it in a public place too
 * @param multiRepo whether GitHub found it in other repositories too
 * @param bypass who pushed it past push protection, and when, when someone did
 * @param resolution how it was closed, when it was
 * @param locations where it was found: the first place from the list, every place on the first page once read alone
 * @param moreLocations whether GitHub knows more places than {@code locations}
 */
public record SecretScanningAlert(
        int number,
        String state,
        AlertSeverity severity,
        String secretType,
        String secretTypeDisplayName,
        String provider,
        String validity,
        boolean publiclyLeaked,
        boolean multiRepo,
        Optional<Bypass> bypass,
        Optional<Resolution> resolution,
        List<Location> locations,
        boolean moreLocations,
        Instant createdAt,
        Instant updatedAt,
        String url)
        implements NumberedAlert {

    /**
     * The generic patterns, which GitHub lists only when they are named: private keys, authentication headers, connection
     * strings, and the passwords its AI found. A type GitHub adds later is missing until it is added here.
     */
    public static final List<String> GENERIC_TYPES = List.of(
            "ec_private_key",
            "generic_private_key",
            "http_basic_authentication_header",
            "http_bearer_authentication_header",
            "mongodb_connection_string",
            "mysql_connection_url",
            "openssh_private_key",
            "pgp_private_key",
            "postgres_connection_string",
            "rsa_private_key",
            "password");

    /** Push protection blocked the secret, and {@code by} pushed it anyway at {@code at}. */
    public record Bypass(String by, Instant at) {}

    /**
     * How the alert was closed.
     *
     * @param reason GitHub's word: {@code false_positive}, {@code wont_fix}, {@code revoked}, {@code used_in_tests}...
     */
    public record Resolution(String reason, String by, Instant at) {

        /** The reason as people write it: {@code false positive}. */
        public String label() {
            return reason.replace('_', ' ');
        }
    }

    /**
     * One place the secret was found.
     *
     * @param type GitHub's word: {@code commit}, {@code wiki_commit}, {@code issue_comment}, {@code pull_request_body}...
     * @param path the file, for a commit, a wiki commit or a workflow log, empty otherwise
     * @param startLine the first line, from 1, 0 when GitHub gives none
     * @param endLine the last line, from 1, 0 when GitHub gives none
     * @param commitSha the commit that added it, empty when GitHub gives none
     * @param webUrl the place on GitHub, empty when GitHub gives no address people can open
     */
    public record Location(String type, String path, int startLine, int endLine, String commitSha, String webUrl) {

        /** Whether the file viewer can open it: a file of a commit in the repository itself, not in its wiki. */
        public boolean inFile() {
            return type.equals("commit") && !path.isBlank() && !commitSha.isBlank();
        }

        /** The kind of place as people write it: {@code issue comment}. */
        public String typeLabel() {
            return type.isBlank() ? "unknown place" : type.replace('_', ' ');
        }

        /** Where it is, short: {@code config/app.yml:3}, or the kind of place when it is not in a file. */
        public String place() {
            if (path.isBlank()) {
                return typeLabel();
            }
            if (startLine <= 0) {
                return path;
            }
            return path + ":" + startLine + (endLine > startLine ? "-" + endLine : "");
        }
    }

    public SecretScanningAlert {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(bypass, "bypass");
        Objects.requireNonNull(resolution, "resolution");
        locations = List.copyOf(locations);
    }

    @Override
    public SecurityKind kind() {
        return SecurityKind.SECRET_SCANNING;
    }

    /** The secret's validity, which stands for a severity GitHub does not give: active, inactive or unknown. */
    @Override
    public String severityLabel() {
        return validity.isBlank() ? "unknown" : validity.toLowerCase(Locale.ROOT);
    }

    /**
     * What makes it worse, in a few words: pushed past push protection, publicly leaked, found in other repositories.
     * Empty when nothing does.
     */
    @Override
    public String summary() {
        return String.join(" · ", flags());
    }

    /** The words of {@link #summary()}, one per thing that makes it worse. */
    public List<String> flags() {
        List<String> flags = new ArrayList<>();
        bypass.ifPresent(found -> flags.add("push protection bypassed"));
        if (publiclyLeaked) {
            flags.add("publicly leaked");
        }
        if (multiRepo) {
            flags.add("in other repositories");
        }
        return flags;
    }

    /** Whether it is a generic secret, which GitHub lists apart from the default patterns and never checks. */
    public boolean generic() {
        return GENERIC_TYPES.contains(secretType);
    }

    /** The name of the kind of secret, GitHub's identifier when it gives no name. */
    public String typeName() {
        return secretTypeDisplayName.isBlank() ? secretType : secretTypeDisplayName;
    }

    /** The first place it was found, when GitHub said. */
    public Optional<Location> firstLocation() {
        return locations.stream().findFirst();
    }

    /** The same alert with every place read alone. */
    public SecretScanningAlert withLocations(List<Location> places, boolean more) {
        return new SecretScanningAlert(
                number,
                state,
                severity,
                secretType,
                secretTypeDisplayName,
                provider,
                validity,
                publiclyLeaked,
                multiRepo,
                bypass,
                resolution,
                places.isEmpty() ? locations : places,
                more,
                createdAt,
                updatedAt,
                url);
    }
}
