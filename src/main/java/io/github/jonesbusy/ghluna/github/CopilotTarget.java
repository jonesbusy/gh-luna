package io.github.jonesbusy.ghluna.github;

/** The default branch and identities checked again before assigning a GitHub issue to Copilot cloud. */
public record CopilotTarget(String branch, boolean assigned, String repositoryId, String issueId) {
    static final String LOGIN = "copilot-swe-agent";
    static final String REST_LOGIN = LOGIN + "[bot]";

    public CopilotTarget {
        if (branch.isBlank() || repositoryId.isBlank() || issueId.isBlank()) {
            throw new IllegalArgumentException("Incomplete Copilot cloud target");
        }
    }

    /** GitHub uses the bare login in GraphQL and the bot suffix in REST. */
    public static boolean isAgent(String login) {
        return LOGIN.equalsIgnoreCase(login) || REST_LOGIN.equalsIgnoreCase(login);
    }

    /** The coding agent as a PR author. REST calls it Copilot, GraphQL uses its app login. */
    public static boolean codingAgent(String login) {
        return isAgent(login) || "Copilot".equalsIgnoreCase(login);
    }
}
