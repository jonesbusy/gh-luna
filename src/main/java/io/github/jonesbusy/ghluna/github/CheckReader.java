package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.names;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.github.PullDetail.Checks;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

/** Reads the checks of a commit, for the client of the pull requests and the one of the commits. */
final class CheckReader {

    private final GitHubHttp http;

    CheckReader(GitHubHttp http) {
        this.http = http;
    }

    /** Check runs and commit statuses per request: the most GitHub returns at once. */
    static final int CHECKS_LIMIT = 100;

    /** Pages of check runs and of commit statuses read at most: a commit with more lists its first thousand of each. */
    static final int CHECKS_PAGES = 10;

    /**
     * Blocking. Every check run and commit status of the head commit, sorted by outcome, page after page up to {@link
     * #CHECKS_PAGES}. The two are read side by side and each on its own: a token without one of the permissions still
     * gets the other, and the failure is reported in {@link PullDetail.Checks#failure()} rather than thrown.
     */
    Checks checks(RepoRef repo, String headSha) {
        return checks(repo, headSha, Optional.empty());
    }

    /**
     * Blocking. The checks of a pull request's head commit: those of {@link #checks(RepoRef, String)}, and, as pending
     * {@link Check#expected expected} checks, the ones the base branch requires that have not reported yet. GitHub's
     * own page shows those as "Expected"; neither the check runs nor the statuses list them.
     */
    Checks checks(RepoRef repo, String headSha, Optional<String> baseBranch) {
        if (headSha == null || headSha.isBlank()) {
            return new Checks(List.of(), Optional.of("The head commit is not known yet"));
        }
        String base = "/repos/" + repo.fullName() + "/commits/" + headSha;
        List<Check> items = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<JsonNode>> runs = pool.submit(() -> pages(base + "/check-runs", "check_runs"));
            Future<List<JsonNode>> statuses = pool.submit(() -> pages(base + "/status", "statuses"));
            Future<Set<String>> required = pool.submit(() -> baseBranch
                    .filter(branch -> !branch.isBlank())
                    .map(branch -> requiredChecks(repo, branch))
                    .orElse(Set.of()));
            try {
                GitHubHttp.join(runs).forEach(node -> items.add(checkRun(node)));
            } catch (IOException failure) {
                failures.add(reasonOf(failure));
            }
            try {
                GitHubHttp.join(statuses).forEach(node -> items.add(commitStatus(node)));
            } catch (IOException failure) {
                failures.add(reasonOf(failure));
            }
            items.addAll(expected(required, items));
        }
        items.sort(Comparator.comparing(Check::outcome));
        return new Checks(items, failures.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", failures)));
    }

    /** The required checks that no check run or status reported, as pending checks; none when they are unread. */
    private static List<Check> expected(Future<Set<String>> required, List<Check> reported) {
        Set<String> names;
        try {
            names = GitHubHttp.join(required);
        } catch (IOException | RuntimeException unreadable) {
            return List.of();
        }
        Set<String> seen = reported.stream().map(Check::name).collect(Collectors.toSet());
        return names.stream()
                .filter(name -> !seen.contains(name))
                .sorted()
                .map(Check::expected)
                .toList();
    }

    /**
     * Blocking, never throws. The status checks a branch requires, from its classic protection and from the rulesets
     * that apply to it, read side by side. Both answer a user who can only read; one that fails adds nothing.
     */
    Set<String> requiredChecks(RepoRef repo, String branch) {
        String path = "/repos/" + repo.fullName();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> protection = pool.submit(
                    () -> http.send("GET", path + "/branches/" + GitHubHttp.branchPath(branch), Optional.empty())
                            .path("protection")
                            .path("required_status_checks"));
            Future<JsonNode> rules = pool.submit(() -> http.send(
                    "GET",
                    path + "/rules/branches/" + GitHubHttp.branchPath(branch) + "?per_page=100",
                    Optional.empty()));
            Set<String> names = new TreeSet<>();
            try {
                JsonNode checks = GitHubHttp.join(protection);
                checks.path("contexts").forEach(context -> names.add(context.asText("")));
                checks.path("checks").forEach(check -> names.add(text(check, "context")));
            } catch (IOException | RuntimeException unreadable) {
                // Unread protection adds no expected check: the reported ones still show
            }
            try {
                for (JsonNode rule : GitHubHttp.join(rules)) {
                    if ("required_status_checks".equals(text(rule, "type"))) {
                        rule.path("parameters")
                                .path("required_status_checks")
                                .forEach(check -> names.add(text(check, "context")));
                    }
                }
            } catch (IOException | RuntimeException unreadable) {
                // As above: the rulesets are only a source of expected checks
            }
            names.removeIf(String::isBlank);
            return names;
        }
    }

    /**
     * The entries of {@code field}: the first page says how many there are in {@code total_count}, and the pages after it
     * are read side by side, up to {@link #CHECKS_PAGES}.
     */
    private List<JsonNode> pages(String path, String field) throws IOException {
        String pages = path + "?per_page=" + CHECKS_LIMIT + "&page=";
        JsonNode first = http.send("GET", pages + 1, Optional.empty());
        List<JsonNode> all = new ArrayList<>();
        first.path(field).forEach(all::add);
        int total = first.path("total_count").asInt(all.size());
        if (all.size() < CHECKS_LIMIT || all.size() >= total) {
            return all;
        }
        int last = Math.min((total + CHECKS_LIMIT - 1) / CHECKS_LIMIT, CHECKS_PAGES);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<JsonNode>> rest = new ArrayList<>();
            for (int page = 2; page <= last; page++) {
                String next = pages + page;
                rest.add(pool.submit(() -> http.send("GET", next, Optional.empty())));
            }
            for (JsonNode page : GitHubHttp.joinAll(pool, rest)) {
                page.path(field).forEach(all::add);
            }
        }
        return all;
    }

    static String reasonOf(IOException failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? "GitHub could not list the checks" : message;
    }

    /**
     * A check run is still pending until it completes; its conclusion then says whether it passed. GitHub Actions gives
     * its check runs the id of the job they report, so that job's log can be read.
     */
    static Check checkRun(JsonNode node) {
        String status = text(node, "status");
        String conclusion = text(node, "conclusion");
        Optional<Long> id =
                node.path("id").canConvertToLong() ? Optional.of(node.path("id").asLong()) : Optional.empty();
        Optional<Long> job =
                "github-actions".equals(node.path("app").path("slug").asText("")) ? id : Optional.empty();
        String url = text(node, "html_url").isEmpty() ? text(node, "details_url") : text(node, "html_url");
        return new Check(
                text(node, "name"),
                Check.Outcome.of(status, conclusion),
                Check.stateWord(status, conclusion),
                url,
                job,
                id,
                "completed".equals(status)
                        ? Check.between(instant(node, "started_at"), instant(node, "completed_at"))
                        : Optional.empty());
    }

    static Check commitStatus(JsonNode node) {
        String state = text(node, "state");
        Check.Outcome outcome = switch (state) {
            case "success" -> Check.Outcome.PASSING;
            case "failure", "error" -> Check.Outcome.FAILING;
            case "pending" -> Check.Outcome.PENDING;
            default -> Check.Outcome.NEUTRAL;
        };
        String description = text(node, "description");
        return new Check(
                text(node, "context"),
                outcome,
                description.isBlank() ? state : state + ": " + description,
                text(node, "target_url"),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }
}
