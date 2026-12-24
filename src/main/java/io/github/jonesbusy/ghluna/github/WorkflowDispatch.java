package io.github.jonesbusy.ghluna.github;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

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

    /**
     * The trigger of a workflow file, or empty when it has no {@code workflow_dispatch}: GitHub then refuses to run it
     * by hand. A file that is not YAML has none either.
     *
     * <p>Read from SnakeYAML's nodes: they put an anchor's value where its alias is, which Jackson's tree does not, and
     * keep a value as the file writes it, so a default of {@code 1.10} is not read as the number 1.1.
     */
    public static Optional<WorkflowDispatch> parse(Workflow workflow, String yaml) {
        Node root;
        try {
            root = new Yaml(new SafeConstructor(new LoaderOptions())).compose(new StringReader(yaml));
        } catch (YAMLException unreadable) {
            return Optional.empty();
        }
        return field(root, "on").flatMap(on -> switch (on) {
            case ScalarNode event when isDispatch(event) -> Optional.of(new WorkflowDispatch(workflow, List.of()));
            case SequenceNode events
            when events.getValue().stream().anyMatch(WorkflowDispatch::isDispatch) ->
                Optional.of(new WorkflowDispatch(workflow, List.of()));
            case MappingNode events ->
                field(events, "workflow_dispatch").map(trigger -> new WorkflowDispatch(workflow, inputs(trigger)));
            default -> Optional.<WorkflowDispatch>empty();
        });
    }

    private static boolean isDispatch(Node event) {
        return text(event).equals("workflow_dispatch");
    }

    private static List<Input> inputs(Node trigger) {
        return field(trigger, "inputs").stream()
                .flatMap(WorkflowDispatch::entries)
                .map(entry -> input(text(entry.getKeyNode()), entry.getValueNode()))
                .toList();
    }

    private static Stream<NodeTuple> entries(Node node) {
        return node instanceof MappingNode mapping ? mapping.getValue().stream() : Stream.empty();
    }

    private static Optional<Node> field(Node node, String name) {
        return entries(node)
                .filter(entry -> text(entry.getKeyNode()).equals(name))
                .map(NodeTuple::getValueNode)
                .findFirst();
    }

    /** A scalar as the file writes it, empty for a null or for anything else. */
    private static String text(Node node) {
        return node instanceof ScalarNode scalar && !scalar.getTag().equals(Tag.NULL) ? scalar.getValue() : "";
    }

    private static String text(Node node, String name) {
        return field(node, name).map(WorkflowDispatch::text).orElse("");
    }

    private static Input input(String name, Node node) {
        Type type = switch (text(node, "type")) {
            case "choice" -> Type.CHOICE;
            case "boolean" -> Type.BOOLEAN;
            case "number" -> Type.NUMBER;
            case "environment" -> Type.ENVIRONMENT;
            default -> Type.STRING;
        };
        String value = text(node, "default");
        List<String> options = new ArrayList<>();
        if (type == Type.CHOICE) {
            if (field(node, "options").orElse(null) instanceof SequenceNode choices) {
                choices.getValue().forEach(option -> options.add(text(option)));
            }
            if (value.isEmpty() && !options.isEmpty()) {
                value = options.getFirst();
            }
        }
        if (type == Type.BOOLEAN) {
            options.addAll(List.of("true", "false"));
            value = value.equalsIgnoreCase("true") ? "true" : "false";
        }
        return new Input(
                name, text(node, "description"), type, text(node, "required").equalsIgnoreCase("true"), value, options);
    }
}
