package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;

/** No agent was started: the user has not trusted the folder for agents, or not as it is now. */
public final class UntrustedForAgentsException extends IOException {

    private final transient AgentTrust.Inspection seen;

    public UntrustedForAgentsException(AgentTrust.Inspection seen, String message) {
        super(message);
        this.seen = seen;
    }

    /** What the folder held at that moment, for the user to trust. */
    public AgentTrust.Inspection seen() {
        return seen;
    }
}
