package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A Dependabot alert: a dependency of a manifest that a published advisory says is vulnerable.
 *
 * @param scope {@code runtime} or {@code development}, empty when GitHub does not know
 * @param description the advisory's description, in Markdown
 * @param ids the advisory's identifiers, the GHSA one first, then the CVE one when it has one
 * @param vulnerableRange the versions the advisory names as vulnerable, such as {@code < 4.17.21}
 * @param patchedVersion the first version that fixes it, empty when none does yet
 * @param cvss the CVSS score and vector GitHub has, the newest version of CVSS first
 */
public record DependabotAlert(
        int number,
        String state,
        AlertSeverity severity,
        String packageName,
        String ecosystem,
        String manifest,
        String scope,
        String summary,
        String description,
        List<String> ids,
        String vulnerableRange,
        Optional<String> patchedVersion,
        Optional<Cvss> cvss,
        Instant createdAt,
        String url)
        implements SecurityAlert {

    /** A CVSS rating: its score from 0 to 10, and the vector it comes from. */
    public record Cvss(double score, String vector) {}

    public DependabotAlert {
        Objects.requireNonNull(severity, "severity");
        ids = List.copyOf(ids);
    }

    @Override
    public SecurityKind kind() {
        return SecurityKind.DEPENDABOT;
    }

    /** The advisory's GHSA identifier, as GitHub names its page. */
    public String ghsaId() {
        return ids.stream().filter(id -> id.startsWith("GHSA-")).findFirst().orElse("");
    }

    /** The advisory's CVE identifier, empty when it has none. */
    public Optional<String> cveId() {
        return ids.stream().filter(id -> id.startsWith("CVE-")).findFirst();
    }
}
