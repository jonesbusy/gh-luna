package io.github.jonesbusy.ghluna.github;

import java.util.List;

/** The default branch and identities checked again before assigning a GitHub issue to Copilot cloud. */
public record CopilotTarget(String branch, boolean assigned, String repositoryId, String issueId) {
    static final String LOGIN = "copilot-swe-agent";
    static final String REST_LOGIN = LOGIN + "[bot]";

    public CopilotTarget {
        if (branch.isBlank() || repositoryId.isBlank() || issueId.isBlank()) {
            throw new IllegalArgumentException("Incomplete Copilot cloud target");
        }
    }

    /**
     * Whether {@code login} is the coding agent. A request names it with the bot suffix and GraphQL's actors without it,
     * but the assignees and the authors GitHub answers with are called {@code Copilot}.
     */
    public static boolean isAgent(String login) {
        return LOGIN.equalsIgnoreCase(login) || REST_LOGIN.equalsIgnoreCase(login) || "Copilot".equalsIgnoreCase(login);
    }

    /**
     * Whether a pull request is the coding agent's: GitHub opens it in the name of the user who asked, with the agent
     * among its assignees, or in the agent's own name.
     */
    public static boolean worksOn(String author, List<String> assignees) {
        return isAgent(author) || assignees.stream().anyMatch(CopilotTarget::isAgent);
    }
}
