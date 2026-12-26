package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Reading GitHub's JSON leniently: a missing or unexpected field gives an empty value, never an exception. */
final class Json {

    private Json() {}

    /** The field's text, or empty when it is missing or not text. */
    static String text(JsonNode node, String field) {
        return node.path(field).isTextual() ? node.get(field).asText() : "";
    }

    /**
     * The field's time, or the epoch when it is missing or unreadable: a pending review has no submission time yet, so
     * it sorts first and shows as old.
     */
    static Instant instant(JsonNode node, String field) {
        if (!node.hasNonNull(field)) {
            return Instant.EPOCH;
        }
        try {
            return Instant.parse(node.get(field).asText());
        } catch (DateTimeParseException unreadable) {
            return Instant.EPOCH;
        }
    }

    /** The name of each label in a list of labels, in order, without blank ones. */
    static List<String> names(JsonNode labels) {
        List<String> names = new ArrayList<>();
        labels.forEach(label -> {
            String name = text(label, "name");
            if (!name.isEmpty()) {
                names.add(name);
            }
        });
        return names;
    }

    /** A deleted account reads as GitHub shows it: ghost. */
    static String author(JsonNode node) {
        String login = node.path("user").path("login").asText("");
        return login.isEmpty() ? "ghost" : login;
    }

    /** The login of each user in a list of users, such as the assignees of an issue. */
    static List<String> logins(JsonNode users) {
        List<String> logins = new ArrayList<>();
        users.forEach(user -> {
            String login = text(user, "login");
            if (!login.isEmpty()) {
                logins.add(login);
            }
        });
        return logins;
    }

    /** GitHub's colour of each label, by name: six hex digits without a hash. A label without one is left out. */
    static Map<String, Integer> colors(JsonNode labels) {
        Map<String, Integer> colors = new LinkedHashMap<>();
        labels.forEach(label -> {
            String name = text(label, "name");
            String hex = text(label, "color");
            if (!name.isEmpty() && hex.matches("[0-9A-Fa-f]{6}")) {
                colors.put(name, Integer.parseInt(hex, 16));
            }
        });
        return colors;
    }

    static List<FileDiff> fileDiffs(JsonNode files) {
        List<FileDiff> list = new ArrayList<>();
        files.forEach(node -> list.add(new FileDiff(
                text(node, "filename"),
                text(node, "previous_filename"),
                text(node, "status"),
                node.path("additions").asInt(0),
                node.path("deletions").asInt(0),
                node.path("patch").isTextual() ? Optional.of(node.get("patch").asText()) : Optional.empty())));
        return list;
    }
}
