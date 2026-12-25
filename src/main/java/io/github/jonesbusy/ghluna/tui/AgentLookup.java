package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import java.util.List;
import java.util.Optional;

/**
 * What the agent popup needs before a question: the agents installed and what the clone holds for them, or why nothing
 * can be asked there.
 *
 * @param refusal why no agent can run here, with what to do about it; set alone
 * @param tabs whether a conversation runs in a tab of Herdr, in the agent's own interface, rather than hidden
 */
public record AgentLookup(
        List<AgentKind> installed, Optional<AgentTrust.Inspection> inspection, Optional<String> refusal, boolean tabs) {

    public AgentLookup {
        installed = List.copyOf(installed);
    }

    public AgentLookup(
            List<AgentKind> installed, Optional<AgentTrust.Inspection> inspection, Optional<String> refusal) {
        this(installed, inspection, refusal, false);
    }

    /** The same, with conversations in tabs of Herdr or not. */
    AgentLookup inTabs(boolean value) {
        return new AgentLookup(installed, inspection, refusal, value);
    }

    static AgentLookup refused(String why) {
        return new AgentLookup(List.of(), Optional.empty(), Optional.of(why));
    }

    static AgentLookup found(List<AgentKind> installed, AgentTrust.Inspection inspection) {
        return new AgentLookup(installed, Optional.of(inspection), Optional.empty());
    }
}
