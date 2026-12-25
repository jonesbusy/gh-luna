package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TerminalBackendTest {

    @Test
    void onlyHerdrProvidesInteractiveTabs() {
        assertTrue(TerminalBackend.HERDR.tabs().isPresent());
        assertFalse(TerminalBackend.HERDR_APP.tabs().isPresent());
    }

    private static Optional<TerminalBackend> with(Map<String, String> environment) {
        return TerminalBackend.detect(environment::get);
    }

    @Test
    void readsTheBackendFromTheEnvironment() {
        assertEquals(Optional.of(TerminalBackend.HERDR), with(Map.of("HERDR_ENV", "1")));
        assertEquals(Optional.of(TerminalBackend.HERDR_APP), with(Map.of("HC_TERMINAL_ID", "t7")));
    }

    @Test
    void herdrInsideHerdrAppIsTheNearerOne() {
        assertEquals(Optional.of(TerminalBackend.HERDR), with(Map.of("HERDR_ENV", "1", "HC_TERMINAL_ID", "t7")));
    }

    @Test
    void anythingElseIsNoBackend() {
        assertEquals(Optional.empty(), with(Map.of()));
        assertEquals(Optional.empty(), with(Map.of("HERDR_ENV", "0", "HC_TERMINAL_ID", " ")));
    }
}
