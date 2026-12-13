package io.github.jonesbusy.ghluna.cli;

import io.github.jonesbusy.ghluna.github.LookupResult;
import io.github.jonesbusy.ghluna.github.Viewer;
import io.github.jonesbusy.ghluna.tui.Frames;
import io.github.jonesbusy.ghluna.tui.HomeModel;
import io.github.jonesbusy.ghluna.tui.HomeView;
import io.github.jonesbusy.ghluna.tui.Theme;
import java.io.PrintWriter;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine;

/**
 * {@code gh-luna smoke}: renders the home screen with sample data into an in-memory buffer and checks the frame. No
 * terminal, no network, no token. CI runs it against the JVM and native builds to prove TamboUI renders.
 */
@CommandLine.Command(
        name = "smoke",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Render the home screen without a terminal or network, and check it (for CI).")
public class SmokeCommand implements Callable<Integer> {

    static final int WIDTH = 80;
    static final int HEIGHT = 24;
    static final List<String> EXPECTED = List.of("gh-luna", "Signed in as octocat", "r refresh", "q quit");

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
        HomeModel model = new HomeModel();
        HomeModel.Effect effect = model.start();
        long requestId = ((HomeModel.Effect.Load) effect).requestId();
        model.onLoaded(requestId, new LookupResult.SignedIn(new Viewer("octocat", "The Octocat"), "sample"));
        HomeView view = new HomeView(Theme.MONO, VersionProvider.version());
        return Frames.toPlainText(Frames.render(view.render(model.state(), WIDTH, HEIGHT), WIDTH, HEIGHT));
    }
}
