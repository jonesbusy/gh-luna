package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Reads the user's saved replies from a local fake API: no network, no real token. */
class SavedRepliesTest extends FakeGitHub {

    private ProfileClient client() {
        return new ProfileClient(() -> Optional.of(TOKEN), endpoint());
    }

    @Test
    void everyPageIsReadInGitHubsOrder() throws IOException {
        graphqlWhen.add(java.util.Map.entry(List.of("\"after\":\"next\""), """
                {"data":{"viewer":{"savedReplies":{"pageInfo":{"hasNextPage":false,"endCursor":"end"},
                "nodes":[{"title":"Duplicate","body":"Duplicate of #"}]}}}}
                """));
        reply("POST", "/graphql", 200, """
                {"data":{"viewer":{"savedReplies":{"pageInfo":{"hasNextPage":true,"endCursor":"next"},
                "nodes":[{"title":"Thanks","body":"Thank you!\\n\\nMerging."}]}}}}
                """);
        assertEquals(
                List.of(
                        new SavedReply("Thanks", "Thank you!\n\nMerging."),
                        new SavedReply("Duplicate", "Duplicate of #")),
                client().savedReplies());
        assertEquals(2, requests.size());
    }

    @Test
    void aTokenWithoutTheScopeIsToldHowToAddIt() {
        reply("POST", "/graphql", 200, """
                {"errors":[{"type":"INSUFFICIENT_SCOPES","message":"Your token has not been granted the required scopes"}]}
                """);
        IOException refused = assertThrows(IOException.class, () -> client().savedReplies());
        assertTrue(refused.getMessage().contains("gh auth refresh -s read:user"), refused.getMessage());
    }

    @Test
    void anotherRefusalKeepsGitHubsWords() {
        reply("POST", "/graphql", 200, """
                {"data":{"viewer":null},"errors":[{"type":"FORBIDDEN","message":"Resource not accessible"}]}
                """);
        assertEquals(
                "Resource not accessible",
                assertThrows(IOException.class, () -> client().savedReplies()).getMessage());
    }
}
