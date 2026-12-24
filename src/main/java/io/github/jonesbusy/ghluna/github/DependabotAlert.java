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
 * @param epss how likely the advisory's vulnerability is to be exploited, when GitHub gives it
 * @param relationship {@code direct} or {@code transitive}, empty when GitHub does not say
 * @param closure how it was closed, for one that is not open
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
        String url,
        Optional<Epss> epss,
        String relationship,
        Optional<AlertClosure> closure)
        implements NumberedAlert {

    /** A CVSS rating: its score from 0 to 10, and the vector it comes from. */
    public record Cvss(double score, String vector) {}

    /**
     * The Exploit Prediction Scoring System's rating of the advisory.
     *
     * @param probability the chance it is exploited in the next 30 days, from 0 to 1
     * @param percentile the share of rated vulnerabilities less likely to be, from 0 to 1
     */
    public record Epss(double probability, double percentile) {

        /** The chance as a percentage: 0.42 for 0.0042. */
        public double percent() {
            return probability * 100;
        }
    }

    /** An alert whose EPSS and relationship GitHub did not give. */
    public DependabotAlert(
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
            String url) {
        this(
                number,
                state,
                severity,
                packageName,
                ecosystem,
                manifest,
                scope,
                summary,
                description,
                ids,
                vulnerableRange,
                patchedVersion,
                cvss,
                createdAt,
                url,
                Optional.empty(),
                "",
                Optional.empty());
    }

    /** An open alert, or one whose closure GitHub did not give. */
    public DependabotAlert(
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
            String url,
            Optional<Epss> epss,
            String relationship) {
        this(
                number,
                state,
                severity,
                packageName,
                ecosystem,
                manifest,
                scope,
                summary,
                description,
                ids,
                vulnerableRange,
                patchedVersion,
                cvss,
                createdAt,
                url,
                epss,
                relationship,
                Optional.empty());
    }

    public DependabotAlert {
        Objects.requireNonNull(severity, "severity");
        ids = List.copyOf(ids);
        epss = epss == null ? Optional.empty() : epss;
        relationship = relationship == null ? "" : relationship;
        closure = closure == null ? Optional.empty() : closure;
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
