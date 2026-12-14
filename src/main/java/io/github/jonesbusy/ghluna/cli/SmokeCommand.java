package io.github.jonesbusy.ghluna.cli;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppModel;
import io.github.jonesbusy.ghluna.tui.AppView;
import io.github.jonesbusy.ghluna.tui.Frames;
import io.github.jonesbusy.ghluna.tui.Theme;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import picocli.CommandLine;

/**
 * {@code gh-luna smoke}: renders the repository picker with sample data into an in-memory buffer and checks the
 * frame. No terminal, no network, no token. CI runs it against the JVM and native builds to prove TamboUI renders.
 */
@CommandLine.Command(
        name = "smoke",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Render the repository picker without a terminal or network, and check it (for CI).")
public class SmokeCommand implements Callable<Integer> {

    static final int WIDTH = 80;
    static final int HEIGHT = 24;
    static final List<String> EXPECTED = List.of("gh-luna", "signed in as octocat", "Personal", "r refresh", "q quit");

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        String frame = render();
        out.print(frame);
        List<String> missing =
                EXPECTED.stream().filter(text -> !frame.contains(text)).toList();
        if (!missing.isEmpty()) {
            spec.commandLine().getErr().println("Smoke test failed, missing from the frame: " + missing);
            return 1;
        }
        out.println("Smoke test passed: gh-luna " + VersionProvider.version());
        return 0;
    }

    static String render() {
        Path root = Path.of("/sample/git");
        AppModel model = new AppModel(new AppModel.Startup(root, Optional.empty(), Optional.empty(), false));
        long requestId = ((AppModel.Effect.Load) model.start()).requestId();

        RepoRef gh = new RepoRef("octocat", "gh-luna");
        Remote origin = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        model.onLocals(requestId, List.of(new LocalClone(gh, root.resolve("gh-luna"), new Match(origin, gh))));
        model.onRemote(
                requestId,
                new RepoListing.Listed(
                        "octocat",
                        "sample",
                        List.of(
                                gh,
                                new RepoRef("octocat", "dotfiles"),
                                new RepoRef("jenkins-infra", "plugin-modernizer"))));

        AppView view = new AppView(Theme.MONO, VersionProvider.version());
        return Frames.toPlainText(Frames.render(view.render(model.state(), WIDTH, HEIGHT), WIDTH, HEIGHT));
    }
}
