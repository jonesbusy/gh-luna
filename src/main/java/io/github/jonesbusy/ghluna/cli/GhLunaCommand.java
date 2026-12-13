package io.github.jonesbusy.ghluna.cli;

import io.github.jonesbusy.ghluna.github.AccountLookup;
import io.github.jonesbusy.ghluna.tui.HomeApp;
import io.github.jonesbusy.ghluna.tui.HomeView;
import io.github.jonesbusy.ghluna.tui.Theme;
import io.quarkus.picocli.runtime.annotations.TopCommand;
import jakarta.inject.Inject;
import java.io.Console;
import java.util.concurrent.Callable;
import picocli.CommandLine;

/** {@code gh-luna}: opens the TUI when run in a terminal. Subcommands stay plain text for scripts and CI. */
@TopCommand
@CommandLine.Command(
        name = "gh-luna",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Read-only GitHub TUI for pull requests and issues.",
        subcommands = {SmokeCommand.class, WhoamiCommand.class})
public class GhLunaCommand implements Callable<Integer> {

    static final int EXIT_NO_TERMINAL = 2;

    @Inject
    AccountLookup lookup;

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() throws Exception {
        if (!isInteractive()) {
            spec.commandLine()
                    .getErr()
                    .println("gh-luna needs an interactive terminal. Try 'gh-luna whoami' or 'gh-luna --help'.");
            return EXIT_NO_TERMINAL;
        }
        new HomeApp(lookup, new HomeView(Theme.detect(System::getenv), VersionProvider.version())).run();
        return 0;
    }

    private static boolean isInteractive() {
        Console console = System.console();
        return console != null && console.isTerminal();
    }
}
