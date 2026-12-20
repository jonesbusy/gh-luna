package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A fork's open pull requests, archiving and visibility, against a local fake API: no network, no real token. */
class RepoChangesClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef REPO = new RepoRef("octocat", "dotfiles");

    private HttpServer server;
    private int status = 200;
    private String answer = "{}";
    private final List<String> requests = new ArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                            + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private RepoInfoClient client() {
        return new RepoInfoClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String pulls(int branches, String intoFork, String fromBranches) {
        return """
                {"data":{"repository":{
                  "pullRequests":{"nodes":[%2$s]},
                  "refs":{"totalCount":%1$d,"nodes":[
                    {"associatedPullRequests":{"nodes":[%3$s]}},
                    {"associatedPullRequests":{"nodes":[]}}]}}}}""".formatted(branches, intoFork, fromBranches);
    }

    @Test
    void openPullsListThoseIntoTheForkAndThoseFromItsBranchesOnce() throws IOException {
        String upstream = "{\"number\":12,\"repository\":{\"nameWithOwner\":\"someone/dotfiles\"}}";
        String own = "{\"number\":3,\"repository\":{\"nameWithOwner\":\"octocat/dotfiles\"}}";
        answer = pulls(2, own, upstream + "," + upstream);

        assertEquals(OpenPulls.of(List.of("octocat/dotfiles#3", "someone/dotfiles#12")), client().openPulls(REPO));
        assertTrue(requests.getFirst().startsWith("POST /graphql "), requests.toString());
        assertTrue(requests.getFirst().contains("\"owner\":\"octocat\""), requests.toString());
    }

    @Test
    void openPullsCountThoseGitHubCountsButDoesNotList() throws IOException {
        answer = """
                {"data":{"repository":{
                  "pullRequests":{"totalCount":130,"nodes":[{"number":3,"repository":{"nameWithOwner":"octocat/dotfiles"}}]},
                  "refs":{"totalCount":1,"nodes":[{"associatedPullRequests":{"totalCount":2,
                    "nodes":[{"number":12,"repository":{"nameWithOwner":"someone/dotfiles"}}]}}]}}}}""";

        OpenPulls pulls = client().openPulls(REPO);

        assertEquals(List.of("octocat/dotfiles#3", "someone/dotfiles#12"), pulls.names());
        assertEquals(132, pulls.total());
        assertEquals(130, pulls.unnamed());
    }

    @Test
    void aForkWithoutOpenPullsHasNone() throws IOException {
        answer = pulls(2, "", "");
        assertTrue(client().openPulls(REPO).isEmpty());
    }

    @Test
    void aForkWithTooManyBranchesIsNotCalledClean() {
        answer = pulls(RepoInfoClient.BRANCH_LIMIT + 1, "", "");
        IOException failure = assertThrows(IOException.class, () -> client().openPulls(REPO));
        assertTrue(failure.getMessage().contains("not all checked"), failure.getMessage());
    }

    @Test
    void aGraphQlErrorIsAFailureNotAnEmptyList() {
        answer = "{\"errors\":[{\"message\":\"Could not resolve to a Repository\"}]}";
        IOException failure = assertThrows(IOException.class, () -> client().openPulls(REPO));
        assertEquals("Could not resolve to a Repository", failure.getMessage());
    }

    @Test
    void archivePatchesTheRepository() throws IOException {
        client().setArchived(REPO, true);
        client().setArchived(REPO, false);
        assertEquals(
                List.of(
                        "PATCH /repos/octocat/dotfiles {\"archived\":true}",
                        "PATCH /repos/octocat/dotfiles {\"archived\":false}"),
                requests);
    }

    @Test
    void visibilityPatchesTheRepository() throws IOException {
        client().setVisibility(REPO, false);
        client().setVisibility(REPO, true);
        assertEquals(
                List.of(
                        "PATCH /repos/octocat/dotfiles {\"visibility\":\"public\"}",
                        "PATCH /repos/octocat/dotfiles {\"visibility\":\"private\"}"),
                requests);
    }

    @Test
    void aRefusedChangeSaysAdminRightsAreNeededNeverTheToken() {
        status = 403;
        answer = "{\"message\":\"Must have admin rights to Repository.\"}";
        IOException failure = assertThrows(IOException.class, () -> client().setVisibility(REPO, false));
        assertTrue(failure.getMessage().contains("admin rights"), failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"));
    }
}
