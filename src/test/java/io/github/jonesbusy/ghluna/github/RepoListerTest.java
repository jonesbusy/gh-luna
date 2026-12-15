package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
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

/** Runs the real repository lister against a local fake API: no network, no real token. */
class RepoListerTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();
    private int userStatus;
    private int reposStatus;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requests.add(exchange.getRequestMethod() + " " + path);
            int status;
            String body;
            if (path.equals("/user")) {
                status = userStatus;
                body = user();
            } else if (path.equals("/user/repos")) {
                status = reposStatus;
                body = repos();
            } else if (path.equals("/orgs/jenkins-infra")) {
                status = 200;
                body = org();
            } else if (path.equals("/orgs/jenkins-infra/repos")) {
                status = 200;
                body = orgRepos();
            } else if (path.equals("/orgs/nobody") || path.equals("/users/nobody")) {
                status = 404;
                body = "{\"message\":\"Not Found\"}";
            } else if (path.equals("/user/orgs")) {
                status = 200;
                body = "[" + org() + "]";
            } else {
                status = 404;
                body = "{\"message\":\"Not Found\"}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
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

    private RepoLister lister(Optional<Token> token) {
        return new RepoLister(
                () -> token, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String user() {
        return """
                {"login":"octocat","name":"The Octocat","id":1,"type":"User",
                 "created_at":"2011-01-25T18:44:36Z","url":"https://api.github.com/users/octocat"}""";
    }

    private static String repos() {
        return """
                [{"id":10,"name":"gh-luna","full_name":"octocat/gh-luna","private":true,"fork":false,
                  "archived":false,"owner":{"login":"octocat","id":1,"type":"User"},
                  "url":"https://api.github.com/repos/octocat/gh-luna"},
                 {"id":11,"name":"plugin-modernizer","full_name":"jenkins-infra/plugin-modernizer","private":false,
                  "fork":false,"archived":false,"owner":{"login":"jenkins-infra","id":2,"type":"Organization"},
                  "url":"https://api.github.com/repos/jenkins-infra/plugin-modernizer"}]""";
    }

    private static String org() {
        return """
                {"login":"jenkins-infra","id":2,"type":"Organization",
                 "url":"https://api.github.com/orgs/jenkins-infra"}""";
    }

    private static String orgRepos() {
        return """
                [{"id":11,"name":"plugin-modernizer","full_name":"jenkins-infra/plugin-modernizer","private":false,
                  "fork":false,"archived":false,"owner":{"login":"jenkins-infra","id":2,"type":"Organization"},
                  "url":"https://api.github.com/repos/jenkins-infra/plugin-modernizer"}]""";
    }

    @Test
    void everythingListsTheOwnerAndEveryRepositoryTheTokenReaches() {
        userStatus = 200;
        reposStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Everything());

        assertInstanceOf(RepoListing.Listed.class, listing);
        RepoListing.Listed listed = (RepoListing.Listed) listing;
        assertEquals("octocat", listed.login());
        assertEquals("GH_TOKEN", listed.tokenSource());
        assertEquals(
                List.of(new RepoRef("octocat", "gh-luna"), new RepoRef("jenkins-infra", "plugin-modernizer")),
                listed.repos());
        assertEquals(new RepoFlags(false, false, true), listed.flags().get(new RepoRef("octocat", "gh-luna")));
        assertFalse(
                listed.flags().containsKey(new RepoRef("jenkins-infra", "plugin-modernizer")),
                "a public repository that is neither a fork nor archived has nothing to show");
    }

    @Test
    void theLocalScopeAsksGitHubForNothing() {
        RepoListing listing = lister(Optional.empty()).list(new RepoScope.Local());
        assertInstanceOf(RepoListing.Skipped.class, listing);
        assertEquals(List.of(), requests);
    }

    @Test
    void personalScopeAsksOnlyForRepositoriesOwnedByTheUser() {
        userStatus = 200;
        reposStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Personal());
        assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(
                List.of(new RepoRef("octocat", "gh-luna"), new RepoRef("jenkins-infra", "plugin-modernizer")),
                ((RepoListing.Listed) listing).repos());
        assertEquals(List.of("GET /user", "GET /user/repos"), requests);
    }

    @Test
    void ownerScopeLoadsOnlyThatOrganisation() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Owner("jenkins-infra"));
        RepoListing.Listed listed = assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(List.of(new RepoRef("jenkins-infra", "plugin-modernizer")), listed.repos());
        assertEquals(true, requests.contains("GET /orgs/jenkins-infra/repos"), requests.toString());
    }

    @Test
    void unknownOwnerIsReportedWithoutListingRepositories() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Owner("nobody"));
        RepoListing.Failed failed = assertInstanceOf(RepoListing.Failed.class, listing);
        assertEquals(true, failed.message().contains("nobody"), failed.message());
    }

    @Test
    void ownersListsTheOrganisationsTheUserBelongsTo() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).owners();
        RepoListing.Owners owners = assertInstanceOf(RepoListing.Owners.class, listing);
        assertEquals("octocat", owners.login());
        assertEquals(List.of("jenkins-infra"), owners.organisations());
    }

    @Test
    void noTokenMeansNoRequest() {
        assertEquals(new RepoListing.NoToken(), lister(Optional.empty()).list(new RepoScope.Everything()));
        assertEquals(List.of(), requests);
    }

    @Test
    void rejectedTokenIsReportedWithItsSource() {
        userStatus = 401;
        reposStatus = 401;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Everything());
        assertEquals(new RepoListing.Rejected("GH_TOKEN"), listing);
    }

    @Test
    void serverErrorIsFailedAndNeverShowsTheToken() {
        userStatus = 200;
        reposStatus = 500;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Everything());
        RepoListing.Failed failed = assertInstanceOf(RepoListing.Failed.class, listing);
        assertFalse(failed.message().contains("fake-test-token"), failed.message());
        assertEquals(true, failed.message().contains("500"), failed.message());
    }
}
