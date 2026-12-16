package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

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
}
