package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProfileClientTest extends FakeGitHub {
    @Test
    void weeks() throws Exception {
        reply("POST", "/graphql", 200, """
{"data":{"user":{"contributionsCollection":{"hasAnyRestrictedContributions":true,"contributionCalendar":{"totalContributions":3,"weeks":[{"contributionDays":[{"contributionCount":1},{"contributionCount":2}]}]}}}}}
""");
        var c = new ProfileClient(() -> Optional.of(TOKEN), endpoint()).contributions("Alice");
        assertEquals(java.util.List.of(3), c.weeks());
        assertTrue(c.restricted());
    }

    @Test
    void readsAvailableFields() throws Exception {
        var client = new ProfileClient(() -> Optional.of(TOKEN), endpoint());
        reply("POST", "/graphql", 200, """
{"data":{"repositoryOwner":{"login":"Alice","followers":{"totalCount":2},"pinnedItems":{"nodes":[{"nameWithOwner":"Alice/a"}]}}},"errors":[{"type":"FORBIDDEN"}]}
""");
        var user = client.profile("alice").orElseThrow();
        assertEquals("Alice", user.login());
        assertEquals(2, user.followers());
        assertEquals("Alice/a", user.pins().getFirst().name());
        assertNull(user.repositories());
        assertEquals(1, requests.size());
        assertTrue(lastBody.contains("privacy:PUBLIC"));
        reply("POST", "/graphql", 200, """
{"data":{"repositoryOwner":{"__typename":"Organization","login":"org","isVerified":true}}}
""");
        var org = client.profile("org").orElseThrow();
        assertTrue(org.organisation() && org.verified());
        assertTrue(org.name().isEmpty());
        reply("POST", "/graphql", 200, "{\"data\":{\"repositoryOwner\":null}}");
        assertTrue(client.profile("missing").isEmpty());
        reply("POST", "/graphql", 200, "{\"errors\":[{\"type\":\"NOT_FOUND\"}]}");
        assertTrue(client.profile("bot").isEmpty());
    }
}
