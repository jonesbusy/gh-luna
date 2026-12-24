package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The keyword typed after {@code /} in the security popup, read as a {@link FilterQuery}: each plain word must appear in
 * what the row and the line under the list show of the alert, and each kind has qualifiers close to GitHub's own alert
 * filters. A secret scanning alert holds no secret, so no term can ever match one.
 */
final class SecurityFilter {

    private static final List<String> SEVERITIES =
            List.of("severity:critical", "severity:high", "severity:medium", "severity:low");

    private static final List<String> DEPENDABOT = Stream.concat(
                    SEVERITIES.stream(),
                    Stream.of(
                            "ecosystem:",
                            "package:",
                            "manifest:",
                            "scope:runtime",
                            "scope:development",
                            "has:patch",
                            "has:fix",
                            "is:direct",
                            "is:transitive",
                            "epss:",
                            "is:open",
                            "is:dismissed",
                            "is:fixed"))
            .toList();

    private static final List<String> CODE_SCANNING = Stream.concat(
                    SEVERITIES.stream(),
                    Stream.of(
                            "severity:error",
                            "severity:warning",
                            "severity:note",
                            "tool:",
                            "rule:",
                            "path:",
                            "tag:",
                            "cwe:",
                            "branch:",
                            "is:open",
                            "is:dismissed",
                            "is:fixed"))
            .toList();

    private static final List<String> SECRET_SCANNING = List.of(
            "validity:active",
            "validity:inactive",
            "validity:unknown",
            "provider:",
            "type:",
            "is:bypassed",
            "is:public",
            "is:multi-repo",
            "is:generic",
            "is:open",
            "is:resolved");

    private static final List<String> ADVISORIES = Stream.concat(
                    SEVERITIES.stream(),
                    Stream.of(
                            "state:triage",
                            "state:draft",
                            "state:published",
                            "state:closed",
                            "state:withdrawn",
                            "is:private",
                            "cve:",
                            "ecosystem:",
                            "package:",
                            "reporter:",
                            "credit:"))
            .toList();

    private SecurityFilter() {}

    /** The qualifiers the keyword knows for {@code kind}, suggested while it is typed. */
    static List<String> qualifiers(SecurityKind kind) {
        return switch (kind) {
            case DEPENDABOT -> DEPENDABOT;
            case CODE_SCANNING -> CODE_SCANNING;
            case SECRET_SCANNING -> SECRET_SCANNING;
            case ADVISORIES -> ADVISORIES;
        };
    }

    /** Whether the keyword asks which alerts have a fixing pull request: only a lookup answers it. */
    static boolean asksForFixes(String keyword) {
        return FilterQuery.parse(keyword).terms().stream()
                .anyMatch(term -> term.key().filter("has"::equals).isPresent()
                        && term.value().equals("fix"));
    }

    /**
     * Whether every term holds for {@code alert}.
     *
     * @param fixes whether each Dependabot alert, by its id, has a fixing pull request, for the ones looked up
     */
    static boolean keeps(SecurityAlert alert, FilterQuery query, Map<String, Boolean> fixes) {
        return query.matches(alert, SecurityFilter::matchesText, (item, term) -> qualified(item, term, fixes));
    }

    /** What a plain word is looked for in: the row and the line under the list, never anything else. */
    private static boolean matchesText(SecurityAlert alert, FilterQuery.Term term) {
        String needle = term.text();
        return shown(alert).anyMatch(text -> contains(text, needle));
    }

    private static Stream<String> shown(SecurityAlert alert) {
        Stream<String> common = Stream.of(alert.reference(), alert.severityLabel(), alert.summary());
        Stream<String> own = switch (alert) {
            case DependabotAlert dependabot ->
                Stream.of(
                        dependabot.packageName(),
                        dependabot.ecosystem(),
                        dependabot.manifest(),
                        dependabot.scope(),
                        dependabot.ghsaId(),
                        dependabot.cveId().orElse(""));
            case CodeScanningAlert scanning ->
                Stream.of(
                        scanning.ruleId(),
                        scanning.toolName(),
                        scanning.instance().place(),
                        scanning.instance().shortRef());
            // The kind of secret and where it was found: the alert holds no secret
            case SecretScanningAlert secret ->
                Stream.of(
                        secret.typeName(),
                        secret.secretType(),
                        secret.provider(),
                        secret.firstLocation()
                                .map(SecretScanningAlert.Location::place)
                                .orElse(""),
                        secret.bypass().map(SecretScanningAlert.Bypass::by).orElse(""));
            case SecurityAdvisory advisory ->
                Stream.concat(
                        Stream.concat(
                                Stream.of(advisory.cveId(), advisory.state()),
                                Stream.concat(
                                        advisory.reporters().stream(),
                                        advisory.credits().stream().map(SecurityAdvisory.Credit::login))),
                        advisory.vulnerabilities().stream().map(SecurityAdvisory.Vulnerability::packageLabel));
        };
        return Stream.concat(common, own);
    }

    /** A qualified term, or empty when the key or the value is not one this kind knows. */
    private static Optional<Boolean> qualified(SecurityAlert alert, FilterQuery.Term term, Map<String, Boolean> fixes) {
        String key = term.key().orElseThrow();
        String value = term.value();
        return switch (alert) {
            case DependabotAlert dependabot ->
                switch (key) {
                    case "severity" -> Optional.of(severity(alert, value));
                    case "ecosystem" -> Optional.of(named(dependabot.ecosystem(), value));
                    case "package" -> Optional.of(contains(dependabot.packageName(), value));
                    case "manifest" -> Optional.of(contains(dependabot.manifest(), value));
                    case "scope" -> Optional.of(named(dependabot.scope(), value));
                    case "has" ->
                        switch (value) {
                            case "patch" ->
                                Optional.of(dependabot.patchedVersion().isPresent());
                            // Unknown until the lookup answers: matches nothing meanwhile
                            case "fix" -> Optional.of(Boolean.TRUE.equals(fixes.get(alert.id())));
                            default -> Optional.empty();
                        };
                    case "is" ->
                        switch (value) {
                            case "direct", "transitive" -> Optional.of(named(dependabot.relationship(), value));
                            default -> closedState(alert, value);
                        };
                    // A percentage, as the list shows it: epss:>1 keeps a chance above 1%; unrated never matches
                    case "epss" -> epss(dependabot, value);
                    default -> Optional.empty();
                };
            case CodeScanningAlert scanning ->
                switch (key) {
                    case "severity" -> Optional.of(severity(alert, value));
                    case "tool" -> Optional.of(contains(scanning.toolName(), value));
                    case "rule" -> Optional.of(contains(scanning.ruleId(), value));
                    case "path" -> Optional.of(contains(scanning.instance().path(), value));
                    case "tag" -> Optional.of(scanning.tags().stream().anyMatch(tag -> contains(tag, value)));
                    case "cwe" -> Optional.of(scanning.cwes().stream().anyMatch(cwe -> sameCwe(cwe, value)));
                    case "branch" -> Optional.of(contains(scanning.instance().shortRef(), value));
                    case "is" -> closedState(alert, value);
                    default -> Optional.empty();
                };
            case SecretScanningAlert secret ->
                switch (key) {
                    case "validity" -> Optional.of(named(secret.severityLabel(), value));
                    case "provider" -> Optional.of(contains(secret.provider(), value));
                    case "type" ->
                        Optional.of(contains(secret.secretType(), value) || contains(secret.typeName(), value));
                    case "is" ->
                        switch (value) {
                            case "bypassed" -> Optional.of(secret.bypass().isPresent());
                            case "public" -> Optional.of(secret.publiclyLeaked());
                            case "multi-repo" -> Optional.of(secret.multiRepo());
                            case "generic" -> Optional.of(secret.generic());
                            default -> closedState(alert, value);
                        };
                    default -> Optional.empty();
                };
            case SecurityAdvisory advisory ->
                switch (key) {
                    case "severity" -> Optional.of(severity(alert, value));
                    case "state" -> Optional.of(named(advisory.state(), value));
                    case "is" ->
                        value.equals("private")
                                ? Optional.of(advisory.state().equals("triage")
                                        || advisory.state().equals("draft"))
                                : Optional.empty();
                    case "cve" -> Optional.of(contains(advisory.cveId(), value));
                    case "ecosystem" ->
                        Optional.of(advisory.vulnerabilities().stream()
                                .anyMatch(vulnerability -> named(vulnerability.ecosystem(), value)));
                    case "package" ->
                        Optional.of(advisory.vulnerabilities().stream()
                                .anyMatch(vulnerability -> contains(vulnerability.name(), value)));
                    // A finder reports too: reporter: matches either part, and the author of a private report
                    case "reporter" ->
                        Optional.of(advisory.reporters().stream().anyMatch(login -> named(login, value))
                                || advisory.credits().stream()
                                        .filter(credit -> credit.type().equals("reporter")
                                                || credit.type().equals("finder"))
                                        .anyMatch(credit -> named(credit.login(), value)));
                    case "credit" ->
                        Optional.of(advisory.credits().stream().anyMatch(credit -> named(credit.login(), value)));
                    default -> Optional.empty();
                };
        };
    }

    /**
     * {@code is:open}, {@code is:dismissed} (one Dependabot dismissed itself too), {@code is:fixed} and {@code
     * is:resolved}, by GitHub's state.
     */
    private static Optional<Boolean> closedState(SecurityAlert alert, String value) {
        String state = alert.state();
        return switch (value) {
            case "open", "fixed", "resolved" -> Optional.of(state.equals(value));
            case "dismissed" -> Optional.of(state.equals("dismissed") || state.equals("auto_dismissed"));
            default -> Optional.empty();
        };
    }

    private static final Pattern COMPARISON = Pattern.compile("(>=|<=|>|<|=)?(\\d+(?:\\.\\d+)?)%?");

    /** {@code >1}, {@code >=0.5}, {@code <2}, or a bare number for at least it, in percent. */
    private static Optional<Boolean> epss(DependabotAlert alert, String value) {
        Matcher comparison = COMPARISON.matcher(value);
        if (!comparison.matches()) {
            return Optional.empty();
        }
        double bound = Double.parseDouble(comparison.group(2));
        String operator = comparison.group(1) == null ? ">=" : comparison.group(1);
        return Optional.of(alert.epss()
                .map(DependabotAlert.Epss::percent)
                .filter(percent -> switch (operator) {
                    case ">" -> percent > bound;
                    case "<" -> percent < bound;
                    case "<=" -> percent <= bound;
                    case "=" -> Math.abs(percent - bound) < 0.005;
                    default -> percent >= bound;
                })
                .isPresent());
    }

    /**
     * A severity by GitHub's word ({@code moderate} is medium), or the word the row shows: a code scanning rule's {@code
     * warning}.
     */
    private static boolean severity(SecurityAlert alert, String value) {
        AlertSeverity wanted = AlertSeverity.of(value);
        return (wanted != AlertSeverity.UNKNOWN && alert.severity() == wanted) || named(alert.severityLabel(), value);
    }

    /** A weakness by its number, with or without its {@code cwe-} prefix and leading zeros: {@code 22}, {@code cwe-022}. */
    private static boolean sameCwe(String cwe, String value) {
        String wanted = value.toLowerCase(Locale.ROOT).replaceFirst("^cwe-", "").replaceFirst("^0+", "");
        String number = cwe.toLowerCase(Locale.ROOT).replaceFirst("^cwe-", "").replaceFirst("^0+", "");
        return !wanted.isEmpty() && number.equals(wanted);
    }

    /** Whether {@code name} is {@code value} whole, whatever its case. */
    private static boolean named(String name, String value) {
        return name.toLowerCase(Locale.ROOT).equals(value);
    }
}
