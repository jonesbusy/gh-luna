package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** A repository opened inside its clone, on the overview, with the git state the test gives. */
final class CloneFixtures {

    static final Path ROOT = Path.of("/work");
    static final Path CLONE = ROOT.resolve("gh-luna");

    private CloneFixtures() {}

    /** A clone of {@code repo} the scan finds, in a folder of its owner. */
    static LocalClone local(String repo) {
        RepoRef ref = RepoRef.parse(repo).orElseThrow();
        Remote remote = new Remote("origin", "git@github.com:" + repo + ".git");
        return new LocalClone(ref, ROOT.resolve(repo), new Match(remote, ref));
    }

    static AppModel insideAClone(GitStatus status) {
        return insideAClone(status, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
    }

    static AppModel insideAClone(GitStatus status, RepoInfo info) {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone = new LocalClone(PullFixtures.GH_LUNA, CLONE, new Match(remote, PullFixtures.GH_LUNA));
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.of(clone), Optional.empty(), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, info);
        model.onGitStatus(id, status);
        model.onFiles(id, List.of("README.md", "src/App.java"));
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of(IssueFixtures.item())));
        model.onRepoDone(id);
        model.onWorkDone(id);
        return model;
    }

    /** On main, tracking origin/main, with nothing to pull or push and no local change. */
    static GitStatus clean() {
        return new GitStatus("main", Optional.of("origin/main"), 0, 0, 0, 0);
    }

    /** {@code status} with the clone's remote, octocat/gh-luna as origin, read beside it. */
    static GitStatus withOrigin(GitStatus status) {
        return status.withRemotes(List.of(new Remote("origin", "git@github.com:octocat/gh-luna.git")));
    }

    /** Local branches with no copy on a remote, as git lists them for the branch picker. */
    static List<GitBranch> branches(String... names) {
        return Arrays.stream(names).map(GitBranch::local).toList();
    }

    /** GitHub's facts about the open repository, again, with {@code topics}. */
    static void answerTopics(AppModel model, List<String> topics) {
        RepoInfo.Details details =
                (RepoInfo.Details) model.state().open().info().orElseThrow();
        model.onRepoInfo(model.state().open().requestId(), details.withTopics(topics));
    }
}
