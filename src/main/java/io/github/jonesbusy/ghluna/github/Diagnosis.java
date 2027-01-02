package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.agent.Quota;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What the doctor popup shows to find why gh-luna misbehaves: the account and what its token may do, how much of each
 * rate limit is left, the local tools, the coding agents, and the environment. It never holds the token.
 *
 * @param limits GitHub's rate limits, empty when no token works
 * @param limitsProblem why the rate limits could not be read, when a token works
 */
public record Diagnosis(
        Account account,
        List<RateLimit> limits,
        Optional<String> limitsProblem,
        List<Tool> tools,
        Agents agents,
        Environment environment) {

    public Diagnosis {
        limits = List.copyOf(limits);
        tools = List.copyOf(tools);
    }

    /** The token gh-luna found, and what GitHub made of it. */
    public sealed interface Account {

        /** Neither {@code GH_TOKEN} nor {@code gh auth token} gave a token. */
        record NoToken() implements Account {}

        /** GitHub answered 401 to the token from {@code source}. */
        record Rejected(String source, TokenKind kind) implements Account {}

        /** GitHub could not be asked. {@code message} never contains the token. */
        record Failed(String source, TokenKind kind, String message) implements Account {}

        /**
         * The token works and belongs to {@code login}.
         *
         * @param scopes what GitHub says a classic or OAuth token may do; empty for a token that has no scopes, such as
         *     a fine-grained one, whose permissions are set on GitHub per repository
         */
        record SignedIn(String source, TokenKind kind, String login, Optional<List<String>> scopes) implements Account {

            public SignedIn {
                scopes = scopes.map(List::copyOf);
            }

            /**
             * The classic scope that reads the security alerts ({@code $}): {@code repo}, which covers them all, else
             * {@code security_events}, which reads every kind but the repository's advisories. Empty when the token
             * has neither, or has no scopes at all (a fine-grained token, whose permissions GitHub does not tell).
             */
            public Optional<String> securityScope() {
                return scopes.flatMap(granted -> Stream.of("repo", "security_events")
                        .filter(granted::contains)
                        .findFirst());
            }

            /** The scopes gh-luna uses that the token lacks, the required ones first. Empty without scopes. */
            public List<Scope> missing() {
                return scopes.map(granted -> Scope.USED.stream()
                                .filter(scope -> !scope.in(granted))
                                .toList())
                        .orElse(List.of());
            }
        }
    }

    /** The kind of a token, read from the prefix GitHub gives each kind: never from the secret part. */
    public enum TokenKind {
        OAUTH("gho_", "OAuth token"),
        CLASSIC("ghp_", "classic personal access token"),
        FINE_GRAINED("github_pat_", "fine-grained personal access token"),
        APP_USER("ghu_", "GitHub App user token"),
        APP_INSTALLATION("ghs_", "GitHub App installation token"),
        UNKNOWN("", "token of an unknown kind");

        private final String prefix;
        private final String description;

        TokenKind(String prefix, String description) {
            this.prefix = prefix;
            this.description = description;
        }

        public String description() {
            return description;
        }

        public static TokenKind of(String value) {
            for (TokenKind kind : values()) {
                if (!kind.prefix.isEmpty() && value.startsWith(kind.prefix)) {
                    return kind;
                }
            }
            return UNKNOWN;
        }
    }

    /**
     * A classic scope that gh-luna uses.
     *
     * @param required whether most of gh-luna needs it, rather than one feature
     * @param usedFor what lacks without it
     */
    public record Scope(String name, boolean required, String usedFor) {

        /** The required scope first, then the ones a single feature needs. */
        public static final List<Scope> USED = List.of(
                new Scope("repo", true, "private repositories, the inbox and every change"),
                new Scope("workflow", false, "run a workflow"),
                new Scope("delete_repo", false, "delete a fork"),
                new Scope("read:user", false, "insert a saved reply"));

        /** Whether the token has it: {@code user} covers {@code read:user}. */
        boolean in(List<String> granted) {
            return granted.contains(name) || name.equals("read:user") && granted.contains("user");
        }
    }

    /** One of GitHub's rate limits: {@code core} for REST, {@code search}, {@code code_search}, {@code graphql}. */
    public record RateLimit(String name, int remaining, int limit, Instant reset) {

        /** Under a tenth left: the next screens may be refused. */
        public boolean low() {
            return limit > 0 && remaining * 10 < limit;
        }
    }

    /**
     * A local program gh-luna runs.
     *
     * @param path where it was found on the {@code PATH}, empty when it was not
     * @param version the first line of its {@code --version}, empty when it did not answer
     * @param usedFor what lacks without it
     */
    public record Tool(String name, Optional<String> path, Optional<String> version, String usedFor) {

        public boolean found() {
            return path.isPresent();
        }
    }

    /**
     * The coding agents gh-luna can run.
     *
     * @param backend the terminal backend gh-luna runs in, empty outside every one, where no agent starts
     * @param known each agent gh-luna knows, installed or not
     */
    public record Agents(Optional<String> backend, List<Agent> known) {

        public Agents {
            known = List.copyOf(known);
        }
    }

    /**
     * A coding agent.
     *
     * @param quota what is left of its plan, empty when it is not installed
     */
    public record Agent(Tool tool, Optional<Quota> quota) {}

    /**
     * gh-luna's version, the system, and the variables that change what it does.
     *
     * @param variables each variable gh-luna reads, with its value when it is set
     */
    public record Environment(String version, String system, List<Variable> variables) {

        public Environment {
            variables = List.copyOf(variables);
        }
    }

    public record Variable(String name, Optional<String> value) {}

    /** The rate limit's name as GitHub's documentation writes it. */
    public static String limitTitle(String name) {
        return switch (name) {
            case "core" -> "REST";
            case "graphql" -> "GraphQL";
            case "code_search" -> "Code search";
            default -> name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
        };
    }
}
