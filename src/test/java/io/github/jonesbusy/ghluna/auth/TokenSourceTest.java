package io.github.jonesbusy.ghluna.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TokenSourceTest {

    private final List<List<String>> commands = new ArrayList<>();

    private TokenSource source(Map<String, String> env, Optional<String> ghOutput) {
        return new TokenSource(env::get, command -> {
            commands.add(command);
            return ghOutput;
        });
    }

    @Test
    void prefersTheEnvironmentVariable() {
        Token token = source(Map.of("GH_TOKEN", " env-value\n"), Optional.of("gh-value"))
                .find()
                .orElseThrow();
        assertEquals("env-value", token.value());
        assertEquals("GH_TOKEN", token.source());
        assertTrue(commands.isEmpty(), "gh must not run when GH_TOKEN is set");
    }

    @Test
    void fallsBackToGhAuthToken() {
        Token token = source(Map.of(), Optional.of("gh-value\n")).find().orElseThrow();
        assertEquals("gh-value", token.value());
        assertEquals("gh auth token", token.source());
        assertEquals(List.of(List.of("gh", "auth", "token", "--hostname", "github.com")), commands);
    }

    @Test
    void ignoresABlankEnvironmentVariable() {
        Token token =
                source(Map.of("GH_TOKEN", "  "), Optional.of("gh-value")).find().orElseThrow();
        assertEquals("gh auth token", token.source());
    }

    @Test
    void emptyWhenGhFailsOrIsMissing() {
        assertTrue(source(Map.of(), Optional.empty()).find().isEmpty());
    }

    @Test
    void emptyWhenGhPrintsNothingOrSeveralLines() {
        assertTrue(source(Map.of(), Optional.of("\n")).find().isEmpty());
        assertTrue(source(Map.of(), Optional.of("one\ntwo\n")).find().isEmpty());
    }

    @Test
    void ghIsAskedOnceWhileItsTokenIsReused() {
        long[] now = {0};
        TokenSource source = new TokenSource(
                Map.<String, String>of()::get,
                command -> {
                    commands.add(command);
                    return Optional.of("gh-value");
                },
                () -> now[0]);
        source.find();
        source.find();
        assertEquals(1, commands.size());

        now[0] = TokenSource.GH_REUSE.toNanos();
        source.find();
        assertEquals(2, commands.size(), "after the reuse window gh is asked again");

        source.forget();
        source.find();
        assertEquals(3, commands.size(), "a rejected token is not reused");
    }

    @Test
    void aMissingTokenIsNotReused() {
        TokenSource source = source(Map.of(), Optional.empty());
        source.find();
        source.find();
        assertEquals(2, commands.size(), "after gh auth login the next call finds the token");
    }
}
