package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A repository security advisory: a vulnerability the maintainers of the repository report about their own project,
 * from its triage to its publication. A draft or one in triage may be private: it is shown to the user who can read it,
 * never logged.
 *
 * @param ghsaId the advisory's GHSA identifier, as GitHub names its page
 * @param cveId its CVE identifier, empty when it has none
 * @param state {@code triage}, {@code draft}, {@code published}, {@code closed} or {@code withdrawn}
 * @param description the advisory's description, in Markdown
 * @param cvss the CVSS score and vector it has, the newest version of CVSS first
 * @param cwes the weaknesses it names, such as {@code CWE-79}, each with its name
 * @param vulnerabilities the packages it says are vulnerable
 * @param credits the people it credits, with their part, such as {@code reporter}
 * @param author who wrote it, empty when GitHub does not say
 * @param publisher who published it, empty for one not published
 * @param publishedAt when it was published, the epoch for one not published
 * @param closedAt when it was closed, the epoch for one not closed
 */
public record SecurityAdvisory(
        String ghsaId,
        String cveId,
        String state,
        AlertSeverity severity,
        String summary,
        String description,
        Optional<DependabotAlert.Cvss> cvss,
        List<Cwe> cwes,
        List<Vulnerability> vulnerabilities,
        List<Credit> credits,
        String author,
        String publisher,
        Instant createdAt,
        Instant updatedAt,
        Instant publishedAt,
        Instant closedAt,
        String url)
        implements SecurityAlert {

    /** A weakness: its identifier, such as {@code CWE-79}, and its name. */
    public record Cwe(String id, String name) {}

    /**
     * A vulnerable package.
     *
     * @param vulnerableRange the versions that are vulnerable, such as {@code < 4.17.21}, empty when unknown
     * @param patchedVersions the versions that fix it, such as {@code 4.17.21}, empty when none does yet
     * @param functions the vulnerable functions it names, if any
     */
    public record Vulnerability(
            String ecosystem, String name, String vulnerableRange, String patchedVersions, List<String> functions) {

        public Vulnerability {
            functions = List.copyOf(functions);
        }

        /** The package as people write it: {@code lodash (npm)}. */
        public String packageLabel() {
            String named = name.isBlank() ? "unnamed package" : name;
            return ecosystem.isBlank() ? named : named + " (" + ecosystem + ")";
        }
    }

    /** A person the advisory credits, and their part: {@code reporter}, {@code finder}, {@code remediation_developer}. */
    public record Credit(String login, String type) {

        /** The part as people write it: {@code remediation developer}. */
        public String typeLabel() {
            return type.replace('_', ' ');
        }
    }

    public SecurityAdvisory {
        Objects.requireNonNull(severity, "severity");
        cwes = List.copyOf(cwes);
        vulnerabilities = List.copyOf(vulnerabilities);
        credits = List.copyOf(credits);
    }

    @Override
    public SecurityKind kind() {
        return SecurityKind.ADVISORIES;
    }

    @Override
    public String id() {
        return ghsaId;
    }

    @Override
    public String reference() {
        return ghsaId;
    }

    /** The CVE identifier, when it has one. */
    public Optional<String> cve() {
        return Optional.of(cveId).filter(id -> !id.isBlank());
    }

    /** When it was published, when it was. */
    public Optional<Instant> published() {
        return Optional.of(publishedAt).filter(at -> !at.equals(Instant.EPOCH));
    }

    /** When it was closed, when it was. */
    public Optional<Instant> closed() {
        return Optional.of(closedAt).filter(at -> !at.equals(Instant.EPOCH));
    }
}
