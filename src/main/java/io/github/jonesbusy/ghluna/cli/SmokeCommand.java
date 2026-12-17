package io.github.jonesbusy.ghluna.cli;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppModel;
import io.github.jonesbusy.ghluna.tui.AppView;
import io.github.jonesbusy.ghluna.tui.Dashboard;
import io.github.jonesbusy.ghluna.tui.Frames;
import io.github.jonesbusy.ghluna.tui.Items;
import io.github.jonesbusy.ghluna.tui.Theme;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Instant;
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
    static final List<String> EXPECTED =
            List.of("gh-luna", "Dashboard", "Your pull requests", "#42", "?  help", "q  quit");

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
        AppModel.Effect.Batch start = (AppModel.Effect.Batch) model.start();
        long dashboard = start.effects().stream()
                .filter(AppModel.Effect.LoadDashboard.class::isInstance)
                .map(effect -> ((AppModel.Effect.LoadDashboard) effect).requestId())
                .findFirst()
                .orElseThrow();

        RepoRef gh = new RepoRef("octocat", "gh-luna");
        WorkItem review = new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                gh,
                42,
                "Add repository picker",
                "octocat",
                WorkItem.State.OPEN,
                true,
                Optional.of("feat/repo-picker"),
                List.of("docs"),
                Instant.parse("2026-12-12T10:00:00Z"),
                "https://github.com/octocat/gh-luna/pull/42");
        model.onDashboard(dashboard, Dashboard.Group.MINE, new Items.Ready(List.of(review)));
        model.onDashboard(dashboard, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(dashboard, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(dashboard, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));

        AppView view = new AppView(Theme.MONO, VersionProvider.version());
        return Frames.toPlainText(Frames.render(view.render(model.state(), WIDTH, HEIGHT), WIDTH, HEIGHT));
    }
}
