package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * How an agent says what is left of its plan: a request to its installed command that asks no model anything and leaves
 * no conversation behind. Checked with Claude Code 2.1.358, Codex 0.180.0 and Copilot CLI 1.0.129. The requests of
 * Claude Code and Copilot CLI are not in their help, so any answer of another shape is {@link Quota.Unread}.
 *
 * @param input its standard input
 * @param held whether its input stays open until it answered: Codex leaves without an answer when it closes
 * @param answers whether a message of its output is the answer
 * @param parser reads the answer
 */
record QuotaRequest(
        List<String> arguments,
        String input,
        boolean held,
        Predicate<JsonNode> answers,
        Function<JsonNode, Quota> parser) {

    static final Quota SIGNED_OUT = new Quota.Unread("signed out, or on an API key");
    static final Quota UNKNOWN = new Quota.Unread("answer not understood");
    static final Quota REFUSED = new Quota.Unread("the agent could not read it");
    static final Quota UNSUPPORTED = new Quota.Unread("not given by this version");

    private static final ObjectMapper JSON = new ObjectMapper();

    /** JSON-RPC's code of a method the other side does not have. */
    private static final int NO_SUCH_METHOD = -32601;

    /** Empty for the agents whose quota is their provider's. */
    static Optional<QuotaRequest> of(AgentKind kind) {
        return switch (kind) {
            case CLAUDE ->
                Optional.of(new QuotaRequest(
                        ModelListing.CLAUDE_PROTOCOL,
                        """
                        {"type":"control_request","request_id":"start","request":{"subtype":"initialize"}}
                        {"type":"control_request","request_id":"quota","request":{"subtype":"get_usage"}}
                        """,
                        true,
                        message -> message.path("response")
                                .path("request_id")
                                .asText("")
                                .equals("quota"),
                        QuotaRequest::claude));
            case CODEX ->
                Optional.of(new QuotaRequest(
                        List.of("app-server"), """
                        {"id":0,"method":"initialize","params":{"clientInfo":{"name":"gh-luna","title":"gh-luna","version":"1"}}}
                        {"method":"initialized"}
                        {"id":1,"method":"account/rateLimits/read"}
                        """, true, QuotaRequest::answersFirst, QuotaRequest::codex));
            // Its answer ends without a line break, so it is only read once the command ends, which a closed input does
            case COPILOT ->
                Optional.of(new QuotaRequest(
                        List.of("--server", "--stdio"),
                        framed("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"account.getQuota\",\"params\":{}}"),
                        false,
                        QuotaRequest::answersFirst,
                        QuotaRequest::copilot));
            case OPENCODE, PI, HERMES -> Optional.empty();
        };
    }

    /** The answer in {@code line}, when it is one. */
    Optional<Quota> read(String line) {
        // What follows the first value is ignored: the header of Copilot CLI's next message is on the same line
        JsonNode message = json(line);
        return answers.test(message) ? Optional.of(parser.apply(message)) : Optional.empty();
    }

    private static boolean answersFirst(JsonNode message) {
        return message.path("id").asInt(-1) == 1 && (message.has("result") || message.has("error"));
    }

    /** ASCII only: the length is in bytes. */
    private static String framed(String message) {
        return "Content-Length: " + message.length() + "\r\n\r\n" + message;
    }

    private static Quota claude(JsonNode message) {
        JsonNode response = message.path("response");
        if (!response.path("subtype").asText("").equals("success")) {
            return UNSUPPORTED;
        }
        JsonNode usage = response.path("response");
        JsonNode available = usage.path("rate_limits_available");
        if (available.isBoolean() && !available.asBoolean()) {
            return SIGNED_OUT;
        }
        JsonNode limits = usage.path("rate_limits");
        if (available.asBoolean() && limits.isNull()) {
            return REFUSED;
        }
        List<Quota.Window> windows = new ArrayList<>();
        used("5h", limits.path("five_hour"), "utilization", QuotaRequest::date).ifPresent(windows::add);
        used("week", limits.path("seven_day"), "utilization", QuotaRequest::date)
                .ifPresent(windows::add);
        return left(windows);
    }

    private static Quota codex(JsonNode message) {
        if (message.has("error")) {
            return error(message.path("error"));
        }
        JsonNode limits = message.path("result").path("rateLimits");
        // Which of the two is the 5-hour one is for its length to say, not its name
        TreeMap<Long, Quota.Window> windows = new TreeMap<>();
        for (String name : List.of("primary", "secondary")) {
            JsonNode window = limits.path(name);
            long minutes = window.path("windowDurationMins").asLong(0);
            if (minutes > 0) {
                used(Quota.label(minutes), window, "usedPercent", QuotaRequest::epoch)
                        .ifPresent(read -> windows.put(minutes, read));
            }
        }
        if (windows.isEmpty() && limits.path("credits").path("unlimited").asBoolean()) {
            return new Quota.Unlimited();
        }
        return left(List.copyOf(windows.values()));
    }

    private static Quota copilot(JsonNode message) {
        if (message.has("error")) {
            return error(message.path("error"));
        }
        JsonNode credits = message.path("result").path("quotaSnapshots").path("premium_interactions");
        if (credits.path("isUnlimitedEntitlement").asBoolean()) {
            return new Quota.Unlimited();
        }
        JsonNode left = credits.path("remainingPercentage");
        JsonNode total = credits.path("entitlementRequests");
        JsonNode used = credits.path("usedRequests");
        // Without an entitlement, a share of it means nothing
        if (!left.isNumber() || !total.isNumber() || !used.isNumber() || total.asLong() <= 0) {
            return UNKNOWN;
        }
        long rest = (long) Math.ceil(Math.max(0, total.asDouble() - used.asDouble()));
        return new Quota.Left(List.of(Quota.Window.of(
                "credits",
                left.asDouble(),
                Optional.of(new Quota.Amount(rest, total.asLong())),
                date(credits.path("resetDate")))));
    }

    /** The message is not shown: it may name the account. */
    private static Quota error(JsonNode error) {
        if (error.path("code").asInt() == NO_SUCH_METHOD) {
            return UNSUPPORTED;
        }
        return error.path("message").asText("").toLowerCase(Locale.ROOT).contains("authenticat") ? SIGNED_OUT : REFUSED;
    }

    /** A window from the percentage {@code field} that is used; none when there is no such number. */
    private static Optional<Quota.Window> used(
            String label, JsonNode window, String field, Function<JsonNode, Optional<Instant>> resets) {
        JsonNode used = window.path(field);
        return used.isNumber() && used.asDouble() >= 0
                ? Optional.of(Quota.Window.of(
                        label,
                        100 - used.asDouble(),
                        Optional.empty(),
                        resets.apply(window.path("resets_at")).or(() -> resets.apply(window.path("resetsAt")))))
                : Optional.empty();
    }

    private static Quota left(List<Quota.Window> windows) {
        return windows.isEmpty() ? UNKNOWN : new Quota.Left(windows);
    }

    private static Optional<Instant> date(JsonNode value) {
        try {
            return value.isTextual()
                    ? Optional.of(OffsetDateTime.parse(value.asText()).toInstant())
                    : Optional.empty();
        } catch (DateTimeException notADate) {
            return Optional.empty();
        }
    }

    private static Optional<Instant> epoch(JsonNode value) {
        try {
            return value.isIntegralNumber() ? Optional.of(Instant.ofEpochSecond(value.asLong())) : Optional.empty();
        } catch (DateTimeException outOfRange) {
            return Optional.empty();
        }
    }

    private static JsonNode json(String text) {
        try {
            JsonNode read = JSON.readTree(text);
            return read == null ? JSON.missingNode() : read;
        } catch (JsonProcessingException notJson) {
            return JSON.missingNode();
        }
    }
}
