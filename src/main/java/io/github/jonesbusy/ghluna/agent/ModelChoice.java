package io.github.jonesbusy.ghluna.agent;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A model an agent offers.
 *
 * @param id what the agent takes to use it
 * @param name how the agent calls it, the id itself when it gives no other name
 */
public record ModelChoice(String id, String name) {

    /** Never an option of the agent, by its first character, nor anything to escape in JSON. */
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:/@+~#\\[\\]-]{0,199}");

    public ModelChoice {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not the id of a model");
        }
        name = name.isBlank() ? id : name.strip();
    }

    /** Empty for an id that could be read as something else than a model. */
    static Optional<ModelChoice> of(String id, String name) {
        return ID.matcher(id).matches() ? Optional.of(new ModelChoice(id, name)) : Optional.empty();
    }
}
