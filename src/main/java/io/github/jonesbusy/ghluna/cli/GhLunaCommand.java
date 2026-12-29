package io.github.jonesbusy.ghluna.cli;

import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.ActionsClient;
import io.github.jonesbusy.ghluna.github.ActivityClient;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.CloudAgentClient;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DoctorClient;
import io.github.jonesbusy.ghluna.github.FeedClient;
import io.github.jonesbusy.ghluna.github.IssueClient;
import io.github.jonesbusy.ghluna.github.LabelClient;
import io.github.jonesbusy.ghluna.github.NotificationsClient;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.ReleasesClient;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.RepoLister;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.StackClient;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppModel;
import io.github.jonesbusy.ghluna.tui.AppView;
import io.github.jonesbusy.ghluna.tui.FeedFilterFile;
import io.github.jonesbusy.ghluna.tui.GhLunaApp;
import io.github.jonesbusy.ghluna.tui.HiddenSessionsFile;
import io.github.jonesbusy.ghluna.tui.Theme;
import io.quarkus.picocli.runtime.annotations.TopCommand;
import jakarta.inject.Inject;
import java.io.Console;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Callable;
import picocli.CommandLine;

/**
 * {@code gh-luna}: opens the TUI when run in a terminal. Subcommands stay plain text for scripts and CI.
 *
 * <p>Start: inside a clone with a GitHub remote, the TUI opens that repository ({@code --pick} shows the list
 * instead). Anywhere else it opens the dashboard, and {@code --pick} opens the repository list. Tab moves between the
 * two. {@code --repo} opens one repository directly.
 */
@TopCommand
@CommandLine.Command(
        name = "gh-luna",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Terminal UI for GitHub pull requests and issues, with local clones.",
        subcommands = {SmokeCommand.class, WhoamiCommand.class})
public class GhLunaCommand implements Callable<Integer> {

    static final int EXIT_NO_TERMINAL = 2;
    static final int EXIT_USAGE = 2;

    @Inject
    RepoLister lister;

    @Inject
    CloneFinder finder;

    @Inject
    RepoInfoClient infos;

    @Inject
    Git git;

    @Inject
    WorkClient work;

    @Inject
    PullClient pulls;

    @Inject
    LabelClient labels;

    @Inject
    IssueClient issues;

    @Inject
    BranchClient branches;

    @Inject
    io.github.jonesbusy.ghluna.github.ProfileClient profiles;

    @Inject
    CommitClient commits;

    @Inject
    ActionsClient actions;

    @Inject
    ReleasesClient releases;

    @Inject
    SecurityClient security;

    @Inject
    DiscussionClient discussions;

    @Inject
    StackClient stacks;

    @Inject
    NotificationsClient notifications;

    @Inject
    FeedClient feed;

    @Inject
    ContentClient contents;

    @Inject
    ActivityClient activity;

    @Inject
    DoctorClient doctor;

    @Inject
    CloudAgentClient cloud;

    @Inject
    Agents agents;

    @Inject
    AgentTrust agentTrust;

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @CommandLine.Option(
            names = "--repo",
            paramLabel = "OWNER/NAME",
            description = "Open this repository directly, without the list.")
    String repo;

    @CommandLine.Option(
            names = "--root",
            paramLabel = "DIR",
            description = "Folder to scan for clones, down to 3 levels. Default: the current folder.")
    Path root;

    @CommandLine.Option(names = "--pick", description = "Start on the repository list, even inside a clone.")
    boolean pick;

    @Override
    public Integer call() throws Exception {
        // A wrong flag is reported as such, even where there is no terminal to run in
        Optional<RepoRef> requested = Optional.empty();
        if (repo != null) {
            requested = RepoRef.parse(repo);
            if (requested.isEmpty()) {
                spec.commandLine().getErr().println("--repo expects OWNER/NAME, for example jonesbusy/gh-luna.");
                return EXIT_USAGE;
            }
        }
        if (root != null && !Files.isDirectory(root)) {
            spec.commandLine().getErr().println("--root expects a folder: " + root + " is not one.");
            return EXIT_USAGE;
        }
        if (!isInteractive()) {
            spec.commandLine()
                    .getErr()
                    .println("gh-luna needs an interactive terminal. Try 'gh-luna whoami' or 'gh-luna --help'.");
            return EXIT_NO_TERMINAL;
        }
        Path start = Path.of("").toAbsolutePath();
        Path scanRoot = root == null ? start : root.toAbsolutePath().normalize();
        AppModel model = new AppModel(new AppModel.Startup(
                scanRoot,
                finder.enclosing(start),
                requested,
                pick,
                CloneFinder.cloneRoot(scanRoot),
                WorktreeFolders.user()));
        model.restoreFeedFilter(FeedFilterFile.user().read());
        model.restoreHiddenSessions(HiddenSessionsFile.user().read());
        new GhLunaApp(
                        model,
                        finder,
                        lister,
                        infos,
                        git,
                        work,
                        pulls,
                        labels,
                        issues,
                        branches,
                        profiles,
                        commits,
                        actions,
                        releases,
                        security,
                        discussions,
                        stacks,
                        notifications,
                        feed,
                        contents,
                        activity,
                        doctor,
                        cloud,
                        agents,
                        agentTrust,
                        new AppView(Theme.detect(System::getenv), VersionProvider.version()))
                .run();
        return 0;
    }

    private static boolean isInteractive() {
        Console console = System.console();
        return console != null && console.isTerminal();
    }
}
