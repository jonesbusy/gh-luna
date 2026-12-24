package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * A code scanning alert: a rule of an analysis tool, such as CodeQL, that a line of the repository's code breaks.
 *
 * @param ruleId the rule's identifier, such as {@code js/zipslip}
 * @param ruleName the rule's name, often its identifier again
 * @param ruleSeverity the rule's own severity: {@code error}, {@code warning} or {@code note}, empty when unknown
 * @param securitySeverity the rule's security severity, {@code critical} to {@code low}, empty for a rule that is not
 *     about security
 * @param summary the rule's short description
 * @param description the rule's help, in Markdown, or its full description when GitHub gives no help; the list holds
 *     less than the alert read alone ({@link SecurityClient#alert})
 * @param tags the rule's tags, such as {@code security} and {@code external/cwe/cwe-022}
 * @param toolName the analysis tool's name, such as {@code CodeQL}
 * @param toolVersion the tool's version, empty when GitHub does not know it
 * @param instance where the alert was last found
 * @param closure how it was closed, for one that is not open
 */
public record CodeScanningAlert(
        int number,
        String state,
        AlertSeverity severity,
        String ruleId,
        String ruleName,
        String ruleSeverity,
        String securitySeverity,
        String summary,
        String description,
        List<String> tags,
        String toolName,
        String toolVersion,
        Instance instance,
        Instant createdAt,
        String url,
        Optional<AlertClosure> closure)
        implements NumberedAlert {

    /**
     * The alert's most recent instance: the branch or pull request it was found on, the commit, the file and its
     * lines, and the tool's message about this place.
     *
     * @param startLine the first line, from 1, 0 when GitHub gives none
     * @param endLine the last line, from 1, 0 when GitHub gives none
     */
    public record Instance(String ref, String commitSha, String path, int startLine, int endLine, String message) {

        public static final Instance NONE = new Instance("", "", "", 0, 0, "");

        /** The file and its lines as people write them: {@code src/app.js:12} or {@code src/app.js:12-14}. */
        public String place() {
            if (path.isBlank() || startLine <= 0) {
                return path;
            }
            return path + ":" + startLine + (endLine > startLine ? "-" + endLine : "");
        }

        /** The branch or pull request without its {@code refs/heads/} prefix. */
        public String shortRef() {
            return ref.startsWith("refs/heads/") ? ref.substring("refs/heads/".length()) : ref;
        }
    }

    public CodeScanningAlert {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(instance, "instance");
        tags = List.copyOf(tags);
        closure = closure == null ? Optional.empty() : closure;
    }

    /** An open alert, or one whose closure GitHub did not give. */
    public CodeScanningAlert(
            int number,
            String state,
            AlertSeverity severity,
            String ruleId,
            String ruleName,
            String ruleSeverity,
            String securitySeverity,
            String summary,
            String description,
            List<String> tags,
            String toolName,
            String toolVersion,
            Instance instance,
            Instant createdAt,
            String url) {
        this(
                number,
                state,
                severity,
                ruleId,
                ruleName,
                ruleSeverity,
                securitySeverity,
                summary,
                description,
                tags,
                toolName,
                toolVersion,
                instance,
                createdAt,
                url,
                Optional.empty());
    }

    @Override
    public SecurityKind kind() {
        return SecurityKind.CODE_SCANNING;
    }

    /** The security severity when the rule has one, otherwise the rule's own: error, warning or note. */
    @Override
    public String severityLabel() {
        return securitySeverity.isBlank() && !ruleSeverity.isBlank()
                ? ruleSeverity.toLowerCase(Locale.ROOT)
                : severity.label();
    }

    /** The tool's name and version: {@code CodeQL 2.19.0}. */
    public String tool() {
        return toolVersion.isBlank() ? toolName : (toolName + " " + toolVersion).strip();
    }

    /** The weaknesses the rule names, from its {@code external/cwe/cwe-022} tags: {@code CWE-022}. */
    public List<String> cwes() {
        return tags.stream()
                .filter(tag -> tag.startsWith("external/cwe/"))
                .map(tag -> tag.substring("external/cwe/".length()).toUpperCase(Locale.ROOT))
                .toList();
    }

    /** The tags that are not a weakness, such as {@code security} or {@code correctness}. */
    public List<String> otherTags() {
        return tags.stream().filter(tag -> !tag.startsWith("external/cwe/")).toList();
    }

    /** The same alert with the rule's help {@code value}, which an answer without it leaves out. */
    public CodeScanningAlert withDescription(String value) {
        return new CodeScanningAlert(
                number,
                state,
                severity,
                ruleId,
                ruleName,
                ruleSeverity,
                securitySeverity,
                summary,
                value,
                tags,
                toolName,
                toolVersion,
                instance,
                createdAt,
                url,
                closure);
    }

    /** The file the alert points at, when it points at one. */
    public Optional<Instance> location() {
        return Optional.of(instance).filter(found -> !found.path().isBlank());
    }
}
