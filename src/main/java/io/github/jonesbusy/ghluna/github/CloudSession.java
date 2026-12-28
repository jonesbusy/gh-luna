package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Optional;

/**
 * One session of a Copilot task: the first request, or a follow-up.
 *
 * @param model empty when GitHub does not say
 * @param error why it failed, empty otherwise
 */
public record CloudSession(
        String name, CloudRun.State state, Instant created, Optional<Instant> completed, String model, String error) {}
