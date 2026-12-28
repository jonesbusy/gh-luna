package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The models of the coding agents, for the session.
 *
 * @param listings what each agent answered, read when its list is opened first
 * @param chosen the model picked for each agent; one without uses its own default
 */
public record AgentModels(Map<AgentKind, Listing> listings, Map<AgentKind, ModelChoice> chosen) {

    static final AgentModels NONE = new AgentModels(Map.of(), Map.of());

    /** What the agent uses when gh-luna names no model. */
    static final String DEFAULT = "Default model";

    /**
     * @param models empty while they are read, or when they could not be
     * @param failed whether they could not be read: opening the list again asks again
     */
    record Listing(long requestId, Optional<List<ModelChoice>> models, boolean failed) {

        boolean pending() {
            return models.isEmpty() && !failed;
        }
    }

    public AgentModels {
        listings = Map.copyOf(listings);
        chosen = Map.copyOf(chosen);
    }

    Optional<Listing> listing(AgentKind kind) {
        return Optional.ofNullable(listings.get(kind));
    }

    Optional<ModelChoice> chosen(AgentKind kind) {
        return Optional.ofNullable(chosen.get(kind));
    }

    /** The models {@code kind} listed, none while they are read. */
    List<ModelChoice> of(AgentKind kind) {
        return listing(kind).flatMap(Listing::models).orElse(List.of());
    }

    AgentModels asking(AgentKind kind, long requestId) {
        return with(kind, new Listing(requestId, Optional.empty(), false));
    }

    /** The answer to {@code requestId}, empty when the models could not be read; any other request's is dropped. */
    AgentModels answered(AgentKind kind, long requestId, Optional<List<ModelChoice>> found) {
        return listing(kind)
                .filter(asked -> asked.requestId() == requestId)
                .map(_ -> with(kind, new Listing(requestId, found.map(List::copyOf), found.isEmpty())))
                .orElse(this);
    }

    private AgentModels with(AgentKind kind, Listing listing) {
        Map<AgentKind, Listing> next = new HashMap<>(listings);
        next.put(kind, listing);
        return new AgentModels(next, chosen);
    }

    /** {@code model} for the next questions to {@code kind}, empty for its own default. */
    AgentModels choosing(AgentKind kind, Optional<ModelChoice> model) {
        Map<AgentKind, ModelChoice> next = new HashMap<>(chosen);
        next.remove(kind);
        model.ifPresent(value -> next.put(kind, value));
        return new AgentModels(listings, next);
    }
}
