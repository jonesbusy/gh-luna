package io.github.jonesbusy.ghluna.github;

import java.util.Objects;

/**
 * The signed-in GitHub user.
 *
 * @param login the user login, never blank
 * @param name the display name, or {@code null} when the profile has none
 */
public record Viewer(String login, String name) {

    public Viewer {
        Objects.requireNonNull(login, "login");
        if (name != null && name.isBlank()) {
            name = null;
        }
    }
}
