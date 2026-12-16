package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes an issue form as the Markdown GitHub makes of it when the form is sent: one {@code ###} heading per field, its
 * answer under it. A terminal has no form, so what the form shows around a field (its description, placeholder,
 * options, whether it is required, and the form's Markdown blocks) goes in HTML comments, which GitHub does not show.
 */
final class IssueForm {

    private IssueForm() {}

    static String markdown(JsonNode body) {
        List<String> blocks = new ArrayList<>();
        for (JsonNode field : body) {
            String type = IssueTemplates.text(field, "type");
            JsonNode attributes = field.path("attributes");
            switch (type) {
                case "markdown" -> {
                    String value = IssueTemplates.text(attributes, "value");
                    if (!value.isEmpty()) {
                        blocks.add(comment(List.of(value)));
                    }
                }
                case "input", "textarea", "dropdown", "checkboxes" -> blocks.add(field(type, field, attributes));
                default -> {}
            }
        }
        return blocks.isEmpty() ? "" : String.join("\n\n", blocks) + "\n";
    }

    private static String field(String type, JsonNode field, JsonNode attributes) {
        List<String> hints = new ArrayList<>();
        String description = IssueTemplates.text(attributes, "description");
        if (!description.isEmpty()) {
            hints.add(description);
        }
        String placeholder = IssueTemplates.text(attributes, "placeholder");
        if (!placeholder.isEmpty()) {
            hints.add("Example: " + placeholder);
        }
        List<String> options = options(attributes.path("options"));
        if (type.equals("dropdown") && !options.isEmpty()) {
            boolean multiple = attributes.path("multiple").asBoolean(false);
            hints.add((multiple ? "One or more of: " : "One of: ") + String.join(", ", options));
        }
        if (field.path("validations").path("required").asBoolean(false)) {
            hints.add("Required");
        }
        StringBuilder text = new StringBuilder("### ").append(IssueTemplates.text(attributes, "label"));
        text.append("\n\n");
        if (!hints.isEmpty()) {
            text.append(comment(hints)).append('\n');
        }
        // An empty answer still has its line, where the cursor waits for it
        return text.append(answer(type, attributes, options)).toString();
    }

    private static String answer(String type, JsonNode attributes, List<String> options) {
        return switch (type) {
            case "checkboxes" -> {
                List<String> boxes = new ArrayList<>();
                for (JsonNode option : attributes.path("options")) {
                    boxes.add("- [ ] " + IssueTemplates.text(option, "label"));
                }
                yield String.join("\n", boxes);
            }
            case "dropdown" -> {
                int chosen = attributes.path("default").asInt(-1);
                yield chosen >= 0 && chosen < options.size() ? options.get(chosen) : "";
            }
            default -> {
                String value = IssueTemplates.text(attributes, "value");
                String render = IssueTemplates.text(attributes, "render");
                // GitHub puts an answer to a field with render in a code block of that language
                yield type.equals("textarea") && !render.isEmpty() ? "```" + render + "\n" + value + "\n```" : value;
            }
        };
    }

    private static List<String> options(JsonNode node) {
        List<String> options = new ArrayList<>();
        for (JsonNode option : node) {
            String label = option.isValueNode() ? option.asText("").strip() : IssueTemplates.text(option, "label");
            if (!label.isEmpty()) {
                options.add(label);
            }
        }
        return options;
    }

    /** An HTML comment around {@code lines}; a {@code -->} inside would end it early. */
    private static String comment(List<String> lines) {
        String text = String.join("\n", lines).replace("-->", "-- >");
        return text.contains("\n") ? "<!--\n" + text + "\n-->" : "<!-- " + text + " -->";
    }
}
