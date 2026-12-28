package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.Quota;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * What is left of each agent's plan, as last read for the list of agents.
 *
 * @param requestId the last reading asked: the answers of an older one are dropped
 * @param read the last answer of each agent, kept while it is read again
 */
public record AgentQuotas(long requestId, Map<AgentKind, Quota> read) {

    static final AgentQuotas NONE = new AgentQuotas(0, Map.of());

    public AgentQuotas {
        read = Map.copyOf(read);
    }

    /** Empty until the agent's first answer. */
    Optional<Quota> of(AgentKind kind) {
        return Optional.ofNullable(read.get(kind));
    }

    AgentQuotas asking(long id) {
        return new AgentQuotas(id, read);
    }

    AgentQuotas answered(long id, AgentKind kind, Quota quota) {
        if (id != requestId) {
            return this;
        }
        Map<AgentKind, Quota> next = new HashMap<>(read);
        next.put(kind, quota);
        return new AgentQuotas(id, next);
    }
}
