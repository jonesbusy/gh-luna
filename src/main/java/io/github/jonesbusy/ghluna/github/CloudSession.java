package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Optional;

/**
 * One session of a Copilot task: the first request, or a follow-up.
 *
 * @param id its own id, not the one of the task
 * @param model empty when GitHub does not say
 * @param error why it failed, empty otherwise
 */
public record CloudSession(
        String id,
        String name,
        CloudRun.State state,
        Instant created,
        Optional<Instant> completed,
        String model,
        String error) {}
