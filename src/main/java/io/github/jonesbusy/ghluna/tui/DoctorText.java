package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Diagnosis;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The rows of the doctor popup, from a {@link Diagnosis}: the popup draws them, and {@code y} copies them as the plain
 * text of a bug report. Pure, so both say the same.
 */
final class DoctorText {

    /** What a row's value means: its colour and the symbol that keeps the meaning without colour. */
    enum Status {
        FACT(""),
        MUTED(""),
        PASSED("✓ "),
        WARNING("! "),
        FAILED("✗ ");

        private final String symbol;

        Status(String symbol) {
            this.symbol = symbol;
        }

        String symbol() {
            return symbol;
        }
    }

    /** A section heading when {@code label} is empty and {@code value} the title, or a label and its value. */
    record Row(boolean heading, String label, Status status, String value) {

        static Row heading(String title) {
            return new Row(true, "", Status.FACT, title);
        }

        static Row of(String label, Status status, String value) {
            return new Row(false, label, status, value);
        }

        /** The value with its symbol. */
        String text() {
            return status.symbol() + value;
        }
    }

    /** The width the labels are padded to. */
    static final int LABEL = 15;

    private DoctorText() {}

    /**
     * The rows for the popup open in a {@code width} by {@code height} terminal at {@code now}: a waiting line until
     * the first answer.
     */
    static List<Row> rows(Doctor doctor, int width, int height, Instant now) {
        if (doctor.diagnosis().isEmpty()) {
            return List.of(Row.of("", Status.MUTED, "Reading the token, the rate limits and the tools…"));
        }
        Diagnosis diagnosis = doctor.diagnosis().get();
        List<Row> rows = new ArrayList<>();
        account(diagnosis.account(), rows);
        limits(diagnosis, now, rows);
        rows.add(Row.heading("Tools"));
        for (Diagnosis.Tool tool : diagnosis.tools()) {
            rows.add(tool(tool));
        }
        agents(diagnosis.agents(), now, rows);
        Diagnosis.Environment environment = diagnosis.environment();
        rows.add(Row.heading("Environment"));
        rows.add(Row.of("gh-luna", Status.FACT, environment.version()));
        rows.add(Row.of("System", Status.FACT, environment.system()));
        rows.add(Row.of("Terminal", Status.FACT, width + "×" + height));
        for (Diagnosis.Variable variable : environment.variables()) {
            rows.add(variable.value()
                    .map(value -> Row.of(variable.name(), Status.FACT, value))
                    .orElseGet(() -> Row.of(variable.name(), Status.MUTED, "not set")));
        }
        return List.copyOf(rows);
    }

    private static void account(Diagnosis.Account account, List<Row> rows) {
        rows.add(Row.heading("Account"));
        switch (account) {
            case Diagnosis.Account.NoToken _ -> {
                rows.add(Row.of("Token", Status.FAILED, "none found in GH_TOKEN or gh auth token"));
                rows.add(Row.of("", Status.MUTED, "Run gh auth login, or set GH_TOKEN."));
            }
            case Diagnosis.Account.Rejected rejected -> {
                rows.add(token(rejected.source(), rejected.kind()));
                rows.add(Row.of("Login", Status.FAILED, "GitHub rejected the token"));
                rows.add(Row.of("", Status.MUTED, "Run gh auth refresh, or set another GH_TOKEN."));
            }
            case Diagnosis.Account.Failed failed -> {
                rows.add(token(failed.source(), failed.kind()));
                rows.add(Row.of("Login", Status.FAILED, "cannot ask GitHub: " + failed.message()));
            }
            case Diagnosis.Account.SignedIn signedIn -> {
                rows.add(token(signedIn.source(), signedIn.kind()));
                rows.add(Row.of("Login", Status.PASSED, signedIn.login()));
                scopes(signedIn, rows);
            }
        }
    }

    /** Where the token comes from and its kind, never its value. */
    private static Row token(String source, Diagnosis.TokenKind kind) {
        return Row.of("Token", Status.FACT, "from " + source + " · " + kind.description() + " · ***");
    }

    private static void scopes(Diagnosis.Account.SignedIn signedIn, List<Row> rows) {
        if (signedIn.scopes().isEmpty()) {
            rows.add(Row.of("Scopes", Status.MUTED, "none: its permissions are set on GitHub, per repository"));
            if (signedIn.kind() == Diagnosis.TokenKind.FINE_GRAINED) {
                rows.add(Row.of("Inbox", Status.WARNING, "GitHub refuses notifications to fine-grained tokens"));
            }
            // GitHub does not tell a fine-grained token's permissions: they are named, never tried
            rows.add(Row.of("Security", Status.MUTED, "$ reads alerts with the repository permissions Dependabot"));
            rows.add(Row.of(
                    "",
                    Status.MUTED,
                    "alerts, Code scanning alerts, Secret scanning alerts and Repository security advisories"));
            return;
        }
        classicScopes(signedIn, rows);
        security(signedIn, rows);
    }

    private static void classicScopes(Diagnosis.Account.SignedIn signedIn, List<Row> rows) {
        List<String> granted = signedIn.scopes().get();
        rows.add(
                granted.isEmpty()
                        ? Row.of("Scopes", Status.WARNING, "none")
                        : Row.of("Scopes", Status.FACT, String.join(", ", granted)));
        List<Diagnosis.Scope> missing = signedIn.missing();
        if (missing.isEmpty()) {
            rows.add(Row.of("Missing", Status.PASSED, "none of the scopes gh-luna uses"));
            return;
        }
        String label = "Missing";
        for (Diagnosis.Scope scope : missing) {
            rows.add(Row.of(
                    label, scope.required() ? Status.FAILED : Status.WARNING, scope.name() + ": " + scope.usedFor()));
            label = "";
        }
        rows.add(Row.of(
                "",
                Status.MUTED,
                "gh auth refresh -s "
                        + missing.stream().map(Diagnosis.Scope::name).collect(Collectors.joining(","))));
    }

    /**
     * Whether the security popup ({@code $}) can read the alerts: a classic token needs {@code security_events} or {@code
     * repo}, which covers it. Only one feature needs it: a missing one is a note, not a failure.
     */
    private static void security(Diagnosis.Account.SignedIn signedIn, List<Row> rows) {
        Optional<String> scope = signedIn.securityScope();
        if (scope.isEmpty()) {
            rows.add(Row.of(
                    "Security",
                    Status.WARNING,
                    "security_events or repo: GitHub refuses the $ popup's alerts without one"));
            rows.add(Row.of("", Status.MUTED, "gh auth refresh -s security_events"));
        } else if (scope.get().equals("repo")) {
            rows.add(Row.of("Security", Status.PASSED, "$ reads the alerts and advisories (repo covers them)"));
        } else {
            rows.add(Row.of("Security", Status.PASSED, "$ reads the alerts (security_events); advisories need repo"));
        }
    }

    private static void limits(Diagnosis diagnosis, Instant now, List<Row> rows) {
        rows.add(Row.heading("Rate limits"));
        if (diagnosis.limitsProblem().isPresent()) {
            rows.add(Row.of(
                    "",
                    Status.WARNING,
                    "cannot read them: " + diagnosis.limitsProblem().get()));
            return;
        }
        if (diagnosis.limits().isEmpty()) {
            rows.add(Row.of("", Status.MUTED, "read once a token works"));
            return;
        }
        for (Diagnosis.RateLimit limit : diagnosis.limits()) {
            Status status = limit.remaining() == 0 ? Status.FAILED : limit.low() ? Status.WARNING : Status.PASSED;
            rows.add(Row.of(
                    Diagnosis.limitTitle(limit.name()),
                    status,
                    "%s of %s left · %s"
                            .formatted(count(limit.remaining()), count(limit.limit()), resets(limit.reset(), now))));
        }
    }

    private static String count(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static String resets(Instant reset, Instant now) {
        Duration left = Duration.between(now, reset);
        if (left.isNegative() || left.isZero()) {
            return "full again";
        }
        long minutes = (left.getSeconds() + 59) / 60;
        return "resets in " + minutes + " min";
    }

    private static Row tool(Diagnosis.Tool tool) {
        if (!tool.found()) {
            boolean optional = tool.name().equals("gh");
            return Row.of(
                    tool.name(),
                    optional ? Status.WARNING : Status.FAILED,
                    "not found on the PATH: needed for " + tool.usedFor());
        }
        Optional<String> version = tool.version();
        return version.map(text -> Row.of(
                        tool.name(), Status.PASSED, text + " · " + tool.path().orElseThrow()))
                .orElseGet(() -> Row.of(
                        tool.name(),
                        Status.WARNING,
                        "no answer to --version · " + tool.path().orElseThrow()));
    }

    /** Agents are optional: one that is not installed, or no backend to run them in, is a note and not a failure. */
    private static void agents(Diagnosis.Agents agents, Instant now, List<Row> rows) {
        rows.add(Row.heading("Coding agents"));
        rows.add(agents.backend()
                .map(backend -> Row.of("Runs in", Status.PASSED, backend))
                .orElseGet(() -> Row.of("Runs in", Status.MUTED, "neither Herdr nor Herdr App: agents need one")));
        for (Diagnosis.Agent known : agents.known()) {
            Diagnosis.Tool agent = known.tool();
            if (agent.found()) {
                rows.add(tool(agent));
                known.quota().ifPresent(quota -> rows.addAll(QuotaText.rows(quota, now)));
            } else {
                String why = agent.usedFor().isEmpty() ? "" : ": " + agent.usedFor();
                rows.add(Row.of(agent.name(), Status.MUTED, "not installed" + why));
            }
        }
    }

    /** The rows as plain text, for a bug report: a heading per section, then each label and its value. */
    static String report(List<Row> rows) {
        StringBuilder text = new StringBuilder();
        for (Row row : rows) {
            if (row.heading()) {
                if (!text.isEmpty()) {
                    text.append('\n');
                }
                text.append("## ").append(row.value()).append('\n');
            } else {
                String line = pad(row.label()) + row.text();
                text.append(line.stripTrailing()).append('\n');
            }
        }
        return text.toString();
    }

    static String pad(String label) {
        return label.length() >= LABEL ? label + " " : label + " ".repeat(LABEL - label.length());
    }
}
