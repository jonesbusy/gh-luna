package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * How an agent lists its models: a command that asks no model anything and leaves no conversation behind. Checked with
 * Claude Code 2.1.358, OpenCode 2.6.7, pi 1.12.0 and Codex 0.180.0.
 *
 * @param input its standard input
 * @param parser reads its whole output
 */
record ModelListing(List<String> arguments, String input, Function<String, List<ModelChoice>> parser) {

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * Empty for Copilot CLI: only its ACP server lists them, and each listing adds a session to the user's history.
     */
    static Optional<ModelListing> of(AgentKind kind) {
        return switch (kind) {
            // The request its SDK starts with: Claude Code has no command for it
            case CLAUDE ->
                Optional.of(new ModelListing(
                        List.of(
                                "-p",
                                "--input-format",
                                "stream-json",
                                "--output-format",
                                "stream-json",
                                "--verbose",
                                "--tools",
                                "",
                                "--strict-mcp-config",
                                "--setting-sources",
                                "user",
                                "--settings",
                                "{\"disableAllHooks\":true}",
                                "--no-session-persistence"),
                        "{\"type\":\"control_request\",\"request_id\":\"models\","
                                + "\"request\":{\"subtype\":\"initialize\"}}\n",
                        ModelListing::claude));
            case OPENCODE ->
                Optional.of(new ModelListing(List.of("models", "--standalone"), "", ModelListing::openCode));
            case PI ->
                Optional.of(
                        new ModelListing(List.of("--list-models", "--no-mcp", "--no-approve"), "", ModelListing::pi));
            case CODEX -> Optional.of(new ModelListing(List.of("debug", "models"), "", ModelListing::codex));
            case COPILOT, HERMES -> Optional.empty();
        };
    }

    /** Its own {@code default} is left out: gh-luna offers the default by passing no model. */
    private static List<ModelChoice> claude(String output) {
        List<ModelChoice> models = new ArrayList<>();
        output.lines()
                .map(ModelListing::json)
                .forEach(line -> line.path("response")
                        .path("response")
                        .path("models")
                        .forEach(model -> {
                            String id = model.path("value").asText("");
                            if (!id.equals("default")) {
                                ModelChoice.of(id, model.path("displayName").asText(""))
                                        .ifPresent(models::add);
                            }
                        }));
        return models;
    }

    private static List<ModelChoice> codex(String output) {
        List<ModelChoice> models = new ArrayList<>();
        json(output).path("models").forEach(model -> {
            if (model.path("visibility").asText("").equals("list")) {
                ModelChoice.of(
                                model.path("slug").asText(""),
                                model.path("display_name").asText(""))
                        .ifPresent(models::add);
            }
        });
        return models;
    }

    /** One {@code provider/model} per line. */
    private static List<ModelChoice> openCode(String output) {
        return output.lines()
                .map(String::strip)
                .filter(line -> line.contains("/"))
                .flatMap(line -> ModelChoice.of(line, "").stream())
                .toList();
    }

    /** A table under a heading, the provider then the model first; without a model it is a sentence. */
    private static List<ModelChoice> pi(String output) {
        return output.lines()
                .map(line -> line.strip().split("\\s+"))
                .dropWhile(
                        columns -> !(columns.length > 1 && columns[0].equals("provider") && columns[1].equals("model")))
                .skip(1)
                .filter(columns -> columns.length > 1)
                .flatMap(columns -> ModelChoice.of(columns[0] + "/" + columns[1], "").stream())
                .toList();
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
