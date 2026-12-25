package io.github.jonesbusy.ghluna.agent;

import java.util.Optional;
import java.util.function.Function;

/**
 * The program that keeps the terminals gh-luna runs in. Agents start only inside one: it is where a session opens
 * beside gh-luna. A new backend is a new constant here and its own implementation.
 */
public enum TerminalBackend {
    HERDR("Herdr", Optional.of(Herdr::connect)),
    HERDR_APP("Herdr App", Optional.empty());

    /** Said where an agent is asked for outside every backend. */
    public static final String NEEDED = "Agents need gh-luna to run in Herdr or Herdr App: https://herdr.dev";

    private final String title;

    private final Optional<Terminal.Factory> tabs;

    TerminalBackend(String title, Optional<Terminal.Factory> tabs) {
        this.tabs = tabs;
        this.title = title;
    }

    Optional<Terminal.Factory> tabs() {
        return tabs;
    }

    public String title() {
        return title;
    }

    /**
     * The backend this process runs in, read from the environment alone. A Herdr opened in a terminal of Herdr App has
     * the variables of both: Herdr is the nearer one.
     */
    public static Optional<TerminalBackend> detect(Function<String, String> environment) {
        if ("1".equals(environment.apply("HERDR_ENV"))) {
            return Optional.of(HERDR);
        }
        String terminal = environment.apply("HC_TERMINAL_ID");
        return terminal == null || terminal.isBlank() ? Optional.empty() : Optional.of(HERDR_APP);
    }
}
