package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The issue templates of a repository, read from {@code .github/ISSUE_TEMPLATE}: what a new issue can start from.
 *
 * @param templates the templates, ordered by file name as GitHub orders them
 * @param blankIssues whether the repository accepts an issue that starts from no template
 * @param links the contact links of {@code config.yml}, which point somewhere else than a new issue
 * @param source the repository the templates come from: the repository itself, or its owner's {@code .github}
 */
public record IssueTemplates(List<IssueTemplate> templates, boolean blankIssues, List<Link> links, String source) {

    /** A contact link of {@code config.yml}: a question asked elsewhere, such as a forum. */
    public record Link(String name, String url, String about) {}

    public IssueTemplates {
        templates = List.copyOf(templates);
        links = List.copyOf(links);
    }

    /** No template: a new issue starts blank. */
    public static IssueTemplates none(String source) {
        return new IssueTemplates(List.of(), true, List.of(), source);
    }

    /** What the popup offers: the templates, then the blank issue when the repository accepts one. */
    public List<IssueTemplate> choices() {
        List<IssueTemplate> choices = new ArrayList<>(templates);
        if (blankIssues || templates.isEmpty()) {
            choices.add(IssueTemplate.blank());
        }
        return List.copyOf(choices);
    }

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /** The file that holds the template chooser's settings, which is not a template. */
    static final String CONFIG = "config";

    /** Whether {@code file} may be a template: an issue form or a Markdown template. */
    static boolean templateFile(String file) {
        String lower = file.toLowerCase(Locale.ROOT);
        return !isConfig(file) && (lower.endsWith(".md") || lower.endsWith(".yml") || lower.endsWith(".yaml"));
    }

    static boolean isConfig(String file) {
        String lower = file.toLowerCase(Locale.ROOT);
        return lower.equals(CONFIG + ".yml") || lower.equals(CONFIG + ".yaml");
    }

    /** The templates read from {@code files}, ordered by file name, with the settings of {@code config}. */
    static IssueTemplates of(List<IssueTemplate> files, Optional<String> config, String source) {
        List<IssueTemplate> sorted = files.stream()
                .sorted(Comparator.comparing(IssueTemplate::file, String.CASE_INSENSITIVE_ORDER))
                .toList();
        boolean blank = true;
        List<Link> links = new ArrayList<>();
        if (config.isPresent()) {
            JsonNode node = yaml(config.get()).orElse(YAML.missingNode());
            blank = !node.path("blank_issues_enabled").isBoolean()
                    || node.path("blank_issues_enabled").asBoolean();
            for (JsonNode link : node.path("contact_links")) {
                String name = text(link, "name");
                String url = text(link, "url");
                if (!name.isBlank() && url.startsWith("https://")) {
                    links.add(new Link(name, url, text(link, "about")));
                }
            }
        }
        return new IssueTemplates(sorted, blank, links, source);
    }

    /** The template in {@code text}, or empty when it is neither a valid issue form nor a Markdown template. */
    static Optional<IssueTemplate> parse(String file, String text) {
        String lower = file.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".md")) {
            return markdown(file, text);
        }
        return yaml(text).filter(JsonNode::isObject).flatMap(node -> form(file, node));
    }

    /** A Markdown template: YAML front matter between two {@code ---} lines, then the description. */
    private static Optional<IssueTemplate> markdown(String file, String text) {
        String normalised = text.replace("\r\n", "\n");
        if (normalised.startsWith("﻿")) {
            normalised = normalised.substring(1);
        }
        JsonNode head = YAML.missingNode();
        String body = normalised;
        if (normalised.startsWith("---\n")) {
            int end = normalised.indexOf("\n---", 3);
            if (end >= 0) {
                head = yaml(normalised.substring(4, end)).orElse(YAML.missingNode());
                int after = normalised.indexOf('\n', end + 4);
                body = after < 0 ? "" : normalised.substring(after + 1);
            }
        }
        String name = text(head, "name");
        return Optional.of(new IssueTemplate(
                file,
                name.isBlank() ? stem(file) : name,
                text(head, "about"),
                text(head, "title"),
                body.strip().isEmpty() ? "" : body.stripTrailing() + "\n",
                list(head.path("labels")),
                list(head.path("assignees")),
                optional(head, "type")));
    }

    /** An issue form: its fields become the Markdown GitHub writes when the form is sent. */
    private static Optional<IssueTemplate> form(String file, JsonNode node) {
        String name = text(node, "name");
        if (name.isBlank() || !node.path("body").isArray()) {
            return Optional.empty();
        }
        return Optional.of(new IssueTemplate(
                file,
                name,
                text(node, "description"),
                text(node, "title"),
                IssueForm.markdown(node.path("body")),
                list(node.path("labels")),
                list(node.path("assignees")),
                optional(node, "type")));
    }

    static Optional<JsonNode> yaml(String text) {
        try {
            JsonNode node = YAML.readTree(text);
            return Optional.ofNullable(node);
        } catch (JsonProcessingException | RuntimeException invalid) {
            return Optional.empty();
        }
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isValueNode() ? value.asText("").strip() : "";
    }

    private static Optional<String> optional(JsonNode node, String field) {
        String value = text(node, field);
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    /** A list as YAML writes it, or a comma-separated string as Markdown templates often do. */
    private static List<String> list(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(value -> values.add(value.asText("").strip()));
        } else if (node.isValueNode()) {
            values.addAll(Arrays.asList(node.asText("").split(",")));
        }
        return values.stream()
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    private static String stem(String file) {
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }
}
