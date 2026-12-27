package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.UntrustedForAgentsException;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Why an agent did not start that the user can answer: a folder is not trusted, or not as it is now.
 *
 * @param seen what the folder holds for agents, to trust it for them; empty when git itself is not trusted there
 * @param message why nothing ran, said when the user does not trust the folder
 */
public record TrustNeeded(Path folder, Optional<AgentTrust.Inspection> seen, String message) {

    /** What {@code failure} asks the user; empty for any other failure. */
    static Optional<TrustNeeded> of(Throwable failure) {
        return switch (failure) {
            case UntrustedForAgentsException agents ->
                Optional.of(new TrustNeeded(agents.seen().folder(), Optional.of(agents.seen()), agents.getMessage()));
            case UntrustedFolderException git ->
                Optional.of(new TrustNeeded(git.folder(), Optional.empty(), git.getMessage()));
            default -> Optional.empty();
        };
    }
}
