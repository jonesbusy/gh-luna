package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.*;

import io.github.jonesbusy.ghluna.github.ProfileClient.PackageOwner;
import io.github.jonesbusy.ghluna.github.ProfileClient.Version;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProfileClientTest extends FakeGitHub {
    @Test
    void packages() throws Exception {
        var client = new ProfileClient(() -> Optional.of(TOKEN), endpoint());
        var org = new PackageOwner("Team", true, false);
        reply("GET", "/orgs/Team/packages", 200, "[]");
        reply("GET", "/orgs/Team/packages?package_type=container&per_page=100", 200, """
        [{"name":"tools/api","html_url":"https://github.com/orgs/Team/packages/container/package/tools%2Fapi"},
        {"name":"cli","repository":{"full_name":"Team/tools"}}]
        """);
        var entries = client.packages(org);
        assertEquals(2, entries.size());
        assertEquals("", entries.getFirst().repository());
        assertEquals("Team/tools", entries.getLast().repository());
        assertEquals(6, requests.size());
        reply("GET", "/orgs/Team/packages/container/tools%2Fapi/versions", 200, """
        [{"name":"sha256:abc","created_at":"2026-01-02T12:00:00Z","metadata":{"container":{"tags":["stable","v1"]}}}]
        """);
        assertEquals(
                List.of(new Version("sha256:abc", List.of("stable", "v1"), "2026-01-02")),
                client.versions(org, entries.getFirst()));
        reply("GET", "/user/packages", 200, "[]");
        assertTrue(client.packages(new PackageOwner("Me", false, true)).isEmpty());
        reply("GET", "/users/Alice/packages", 403, """
        {"message":"Access denied"}
        """);
        assertTrue(assertThrows(IOException.class, () -> client.packages(new PackageOwner("Alice", false, false)))
                .getMessage()
                .contains("Access denied"));
    }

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
