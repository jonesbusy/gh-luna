package io.github.jonesbusy.ghluna.cli;

import io.github.jonesbusy.ghluna.github.AccountLookup;
import io.github.jonesbusy.ghluna.github.LookupResult;
import jakarta.inject.Inject;
import java.io.PrintWriter;
import java.util.concurrent.Callable;
import picocli.CommandLine;

/** {@code gh-luna whoami}: prints the signed-in login. Plain text, no terminal needed. */
@CommandLine.Command(
        name = "whoami",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Print the GitHub login of the current token (GH_TOKEN, then gh auth token).")
public class WhoamiCommand implements Callable<Integer> {

    @Inject
    AccountLookup lookup;

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        return switch (lookup.lookup()) {
            case LookupResult.SignedIn signedIn -> {
                out.println(signedIn.viewer().login() + " (token: " + signedIn.tokenSource() + ")");
                yield 0;
            }
            case LookupResult.NoToken ignored -> {
                err.println("No GitHub token found. Run 'gh auth login' or set GH_TOKEN.");
                yield 1;
            }
            case LookupResult.Rejected rejected -> {
                err.println("GitHub rejected the token from " + rejected.tokenSource() + ". Run 'gh auth refresh'.");
                yield 1;
            }
            case LookupResult.Failed failed -> {
                err.println("Could not read the account: " + failed.message());
                yield 1;
            }
        };
    }
}
