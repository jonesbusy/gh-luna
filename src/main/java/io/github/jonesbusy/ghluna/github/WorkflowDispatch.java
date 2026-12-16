package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a workflow asks for when it is run by hand: the inputs of its {@code workflow_dispatch} trigger, in the order its
 * file lists them.
 */
public record WorkflowDispatch(Workflow workflow, List<Input> inputs) {

    public WorkflowDispatch {
        inputs = List.copyOf(inputs);
    }

    /** The input types GitHub knows; an unknown one is taken as text. */
    public enum Type {
        STRING,
        CHOICE,
        BOOLEAN,
        NUMBER,
        ENVIRONMENT
    }

    /**
     * One input.
     *
     * @param value what the input starts with: its default, empty when it has none
     * @param options the choices of a choice input; {@code true} and {@code false} for a boolean
     */
    public record Input(
            String name, String description, Type type, boolean required, String value, List<String> options) {

        public Input {
            options = List.copyOf(options);
        }

        /** Whether the value is one of {@link #options()}: a choice or a boolean. */
        public boolean choice() {
            return !options.isEmpty();
        }
    }

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /**
     * The trigger of a workflow file, or empty when it has no {@code workflow_dispatch}: GitHub then refuses to run it
     * by hand. A file that is not YAML has none either.
     */
    public static Optional<WorkflowDispatch> parse(Workflow workflow, String yaml) {
        JsonNode root;
        try {
            root = YAML.readTree(yaml);
        } catch (JsonProcessingException unreadable) {
            return Optional.empty();
        }
        if (root == null) {
            return Optional.empty();
        }
        // YAML 1.1 reads a bare on as true: a parser may hand the key over either way
        JsonNode on = root.has("on") ? root.get("on") : root.path("true");
        if (on.isTextual()) {
            return on.asText().equals("workflow_dispatch")
                    ? Optional.of(new WorkflowDispatch(workflow, List.of()))
                    : Optional.empty();
        }
        if (on.isArray()) {
            for (JsonNode event : on) {
                if (event.asText().equals("workflow_dispatch")) {
                    return Optional.of(new WorkflowDispatch(workflow, List.of()));
                }
            }
            return Optional.empty();
        }
        if (!on.isObject() || !on.has("workflow_dispatch")) {
            return Optional.empty();
        }
        List<Input> inputs = new ArrayList<>();
        on.get("workflow_dispatch")
                .path("inputs")
                .properties()
                .forEach(entry -> inputs.add(input(entry.getKey(), entry.getValue())));
        return Optional.of(new WorkflowDispatch(workflow, inputs));
    }

    private static Input input(String name, JsonNode node) {
        Type type = switch (node.path("type").asText("string")) {
            case "choice" -> Type.CHOICE;
            case "boolean" -> Type.BOOLEAN;
            case "number" -> Type.NUMBER;
            case "environment" -> Type.ENVIRONMENT;
            default -> Type.STRING;
        };
        JsonNode fallback = node.path("default");
        String value = fallback.isMissingNode() || fallback.isNull() ? "" : fallback.asText();
        List<String> options = new ArrayList<>();
        if (type == Type.CHOICE) {
            node.path("options").forEach(option -> options.add(option.asText()));
            if (value.isEmpty() && !options.isEmpty()) {
                value = options.getFirst();
            }
        }
        if (type == Type.BOOLEAN) {
            options.addAll(List.of("true", "false"));
            value = value.equalsIgnoreCase("true") ? "true" : "false";
        }
        return new Input(
                name,
                node.path("description").asText(""),
                type,
                node.path("required").asBoolean(false),
                value,
                options);
    }
}
