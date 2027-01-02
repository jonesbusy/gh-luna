package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real doctor client against a local fake API: no network, no real token, no real tool. */
class DoctorClientTest {

    private static final Token CLASSIC = new Token("ghp_fakeTestToken", "GH_TOKEN");

    private static final Diagnosis.Agents AGENTS = new Diagnosis.Agents(Optional.of("Herdr"), List.of());

    private static final String RATE_LIMIT = """
            {"resources":{
              "core":{"limit":5000,"remaining":4990,"reset":1800000000},
              "search":{"limit":30,"remaining":2,"reset":1800000060},
              "code_search":{"limit":10,"remaining":9,"reset":1800000060},
              "graphql":{"limit":5000,"remaining":5000,"reset":1800000000}}}
            """;

    private record Reply(int status, String body, Map<String, String> headers) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, String> environment = new HashMap<>();
    private final List<Path> asked = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}", Map.of()));
            reply.headers()
                    .forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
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

    private DoctorClient client(Optional<Token> token) {
        return new DoctorClient(
                () -> token,
                () -> {},
                "http://127.0.0.1:" + server.getAddress().getPort(),
                environment::get,
                tool -> {
                    asked.add(tool);
                    return Optional.of(tool.getFileName() + " version 9.9.9\nmore\n");
                },
                () -> "1.2.3",
                _ -> AGENTS);
    }

    @Test
    void readsTheLoginTheScopesAndTheRateLimitsOfAClassicToken() {
        replies.put(
                "GET /user",
                new Reply(200, "{\"login\":\"octocat\"}", Map.of("X-OAuth-Scopes", "repo, read:org, gist")));
        replies.put("GET /rate_limit", new Reply(200, RATE_LIMIT, Map.of()));

        Diagnosis diagnosis = client(Optional.of(CLASSIC)).diagnose(false);

        Diagnosis.Account.SignedIn signedIn = assertInstanceOf(Diagnosis.Account.SignedIn.class, diagnosis.account());
        assertEquals("octocat", signedIn.login());
        assertEquals("GH_TOKEN", signedIn.source());
        assertEquals(Diagnosis.TokenKind.CLASSIC, signedIn.kind());
        assertEquals(Optional.of(List.of("repo", "read:org", "gist")), signedIn.scopes());
        assertEquals(
                List.of("workflow", "delete_repo", "read:user"),
                signedIn.missing().stream().map(Diagnosis.Scope::name).toList());
        assertEquals(
                List.of(
                        new Diagnosis.RateLimit("core", 4990, 5000, Instant.ofEpochSecond(1800000000)),
                        new Diagnosis.RateLimit("search", 2, 30, Instant.ofEpochSecond(1800000060)),
                        new Diagnosis.RateLimit("code_search", 9, 10, Instant.ofEpochSecond(1800000060)),
                        new Diagnosis.RateLimit("graphql", 5000, 5000, Instant.ofEpochSecond(1800000000))),
                diagnosis.limits());
        assertTrue(diagnosis.limits().get(1).low());
        assertEquals("1.2.3", diagnosis.environment().version());
        // Only reads
        assertTrue(requests.stream().allMatch(request -> request.startsWith("GET ")), requests.toString());
    }

    @Test
    void aFineGrainedTokenHasNoScopesAndMissesNone() {
        replies.put("GET /user", new Reply(200, "{\"login\":\"octocat\"}", Map.of()));
        replies.put("GET /rate_limit", new Reply(200, RATE_LIMIT, Map.of()));

        Diagnosis diagnosis = client(Optional.of(new Token("github_pat_fake", "gh auth token")))
                .diagnose(false);

        Diagnosis.Account.SignedIn signedIn = assertInstanceOf(Diagnosis.Account.SignedIn.class, diagnosis.account());
        assertEquals(Diagnosis.TokenKind.FINE_GRAINED, signedIn.kind());
        assertEquals(Optional.empty(), signedIn.scopes());
        assertEquals(List.of(), signedIn.missing());
    }

    @Test
    void withoutATokenNothingIsAskedOfGitHub() {
        Diagnosis diagnosis = client(Optional.empty()).diagnose(false);

        assertInstanceOf(Diagnosis.Account.NoToken.class, diagnosis.account());
        assertEquals(List.of(), diagnosis.limits());
        assertEquals(List.of(), requests);
    }

    @Test
    void aRejectedTokenIsSaidSoAndItsLimitsAreNotRead() {
        replies.put("GET /user", new Reply(401, "{\"message\":\"Bad credentials\"}", Map.of()));

        Diagnosis diagnosis = client(Optional.of(CLASSIC)).diagnose(false);

        Diagnosis.Account.Rejected rejected = assertInstanceOf(Diagnosis.Account.Rejected.class, diagnosis.account());
        assertEquals("GH_TOKEN", rejected.source());
        assertEquals(List.of("GET /user"), requests);
    }

    @Test
    void aFailureNeverShowsTheToken() {
        replies.put("GET /user", new Reply(500, "{\"message\":\"broken for " + CLASSIC.value() + "\"}", Map.of()));

        Diagnosis diagnosis = client(Optional.of(CLASSIC)).diagnose(false);

        Diagnosis.Account.Failed failed = assertInstanceOf(Diagnosis.Account.Failed.class, diagnosis.account());
        assertFalse(failed.message().contains(CLASSIC.value()), failed.message());
        assertTrue(failed.message().contains("***"), failed.message());
    }

    @Test
    void rateLimitsThatCannotBeReadAreSaidSo() {
        replies.put("GET /user", new Reply(200, "{\"login\":\"octocat\"}", Map.of("X-OAuth-Scopes", "repo")));
        replies.put("GET /rate_limit", new Reply(503, "{\"message\":\"Unavailable\"}", Map.of()));

        Diagnosis diagnosis = client(Optional.of(CLASSIC)).diagnose(false);

        assertEquals(Optional.of("Unavailable"), diagnosis.limitsProblem());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void findsEachToolOnThePathWithTheFirstLineOfItsVersion(@TempDir Path bin) throws IOException {
        Path git = Files.createFile(
                bin.resolve("git"), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwxr-xr-x")));
        Path herdr = Files.createFile(
                bin.resolve("herdr"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwxr-xr-x")));
        environment.put("PATH", bin.toString());
        environment.put("GH_LUNA_THEME", "dracula");

        Diagnosis diagnosis = client(Optional.empty()).diagnose(false);

        Diagnosis.Tool foundGit = diagnosis.tools().get(0);
        assertEquals(Optional.of(git.toString()), foundGit.path());
        assertEquals(Optional.of("git version 9.9.9"), foundGit.version());
        Diagnosis.Tool gh = diagnosis.tools().get(1);
        assertFalse(gh.found());
        assertEquals(
                Optional.of("herdr version 9.9.9"), diagnosis.tools().get(2).version());
        assertEquals(List.of(git, herdr), asked);
        assertTrue(diagnosis
                .environment()
                .variables()
                .contains(new Diagnosis.Variable("GH_LUNA_THEME", Optional.of("dracula"))));
        assertTrue(diagnosis.environment().variables().contains(new Diagnosis.Variable("NO_COLOR", Optional.empty())));
    }

    @Test
    void readsTheKindOfATokenFromItsPrefixOnly() {
        assertEquals(Diagnosis.TokenKind.OAUTH, Diagnosis.TokenKind.of("gho_abc"));
        assertEquals(Diagnosis.TokenKind.CLASSIC, Diagnosis.TokenKind.of("ghp_abc"));
        assertEquals(Diagnosis.TokenKind.FINE_GRAINED, Diagnosis.TokenKind.of("github_pat_abc"));
        assertEquals(Diagnosis.TokenKind.UNKNOWN, Diagnosis.TokenKind.of("abc"));
    }
}
