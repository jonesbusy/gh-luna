package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The files and the README of a branch on GitHub, on the overview of a repository that is not cloned. */
class RemoteFilesTest {

    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";

    private static final ContentClient.Tree TREE = new ContentClient.Tree(
            COMMIT,
            List.of(
                    "README.md",
                    "pom.xml",
                    ".github/workflows/build.yml",
                    "src/main/java/App.java",
                    "src/test/java/AppTest.java"),
            false);

    private static final ContentClient.Readme README = new ContentClient.Readme("README.md", """
            # gh-luna

            A read-only terminal UI for **GitHub** pull requests and issues.

            ## Install

            - Homebrew: `brew install gh-luna`
            - Nix: `nix run`
            """);

    private static AppModel notCloned() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of()));
        model.onRepoDone(id);
        model.onWorkDone(id);
        return model;
    }

    /** Every effect of a batch, the batches inside it opened. */
    private static List<Effect> flat(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream()
                        .flatMap(inner -> flat(inner).stream())
                        .toList()
                : List.of(effect);
    }

    private static RemoteFiles remote(AppModel model) {
        return model.state().open().work().remote();
    }

    /** The tree and the README of the default branch, read. */
    private static AppModel withFiles() {
        AppModel model = notCloned();
        long id = remote(model).requestId();
        model.onRemoteTree(id, TREE);
        model.onReadme(id, Optional.of(README));
        return model;
    }

    private static void moveTo(AppModel model, String path) {
        FileTree files = model.state().open().work().files();
        int row = files.rows().stream().map(r -> r.node().path()).toList().indexOf(path);
        model.update(Command.HOME);
        for (int index = 0; index < row; index++) {
            model.update(Command.MOVE_DOWN);
        }
    }

    @Test
    void openingARepositoryNotClonedReadsTheFilesOfTheDefaultBranch() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);

        Effect.LoadRemoteFiles load = flat(model.start()).stream()
                .filter(Effect.LoadRemoteFiles.class::isInstance)
                .map(Effect.LoadRemoteFiles.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertEquals(Optional.empty(), load.branch());
        assertEquals(load.requestId(), remote(model).requestId());
    }

    @Test
    void aCloneDoesNotAskGitHubForItsFiles() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());

        List<Effect> effects = flat(model.update(Command.REFRESH));

        assertTrue(effects.stream().anyMatch(Effect.LoadRepo.class::isInstance));
        assertTrue(effects.stream().noneMatch(Effect.LoadRemoteFiles.class::isInstance));
    }

    @Test
    void theTreeFillsTheFileTreeAndTheReadmeIsKept() {
        AppModel model = withFiles();

        assertEquals(Optional.of(COMMIT), remote(model).commit());
        assertEquals(
                List.of(".github", "src", "README.md", "pom.xml"),
                model.state().open().work().files().rows().stream()
                        .map(row -> row.node().path())
                        .toList());
        assertEquals(Optional.of(README), model.state().open().work().readme().readme());
        assertEquals(
                Optional.of("README.md"),
                model.state().open().work().readme().readme().map(ContentClient.Readme::path));
    }

    @Test
    void enterOnAFileReadsItOnGitHubAtTheCommitOfTheTree() {
        AppModel model = withFiles();
        moveTo(model, "pom.xml");

        Effect.ReadRemoteFile read = assertInstanceOf(Effect.ReadRemoteFile.class, model.update(Command.OPEN));

        assertEquals("pom.xml", read.path());
        assertEquals(COMMIT, read.commit());
        RepoPopup.File file = assertInstanceOf(
                RepoPopup.File.class, model.state().open().work().popup().orElseThrow());
        assertEquals(Optional.of(COMMIT), file.commit());
        assertFalse(file.markdown());

        model.onFile(read.requestId(), "<project/>\n");
        assertEquals(
                Optional.of("<project/>\n"),
                ((RepoPopup.File) model.state().open().work().popup().orElseThrow()).text());
    }

    @Test
    void enterOnAFolderOpensIt() {
        AppModel model = withFiles();
        moveTo(model, "src");

        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertTrue(model.state().open().work().files().expanded().contains("src"));
    }

    @Test
    void theReadmeOpensLaidOutAsMarkdownAndOOpensTheFileOnGitHub() {
        AppModel model = withFiles();
        moveTo(model, "README.md");

        Effect.ReadRemoteFile read = (Effect.ReadRemoteFile) model.update(Command.OPEN);

        RepoPopup.File file =
                (RepoPopup.File) model.state().open().work().popup().orElseThrow();
        assertTrue(file.markdown());
        Effect.OpenUrl url = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/blob/" + COMMIT + "/README.md", url.url());
        assertEquals(Effect.NONE, model.update(Command.EDIT_TITLE), "no clone to edit in");
        assertEquals(read.requestId(), file.requestId());
    }

    @Test
    void nothingOpensBeforeTheTreeIsRead() {
        AppModel model = notCloned();

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void aRefreshKeepsTheTreeAndTheCursorUntilTheAnswerComes() {
        AppModel model = withFiles();
        moveTo(model, "pom.xml");
        long first = remote(model).requestId();

        assertTrue(flat(model.update(Command.REFRESH)).stream().anyMatch(Effect.LoadRemoteFiles.class::isInstance));

        assertTrue(remote(model).requestId() > first);
        assertEquals(Optional.of(COMMIT), remote(model).commit());
        assertEquals(
                Optional.of("pom.xml"),
                model.state()
                        .open()
                        .work()
                        .files()
                        .selected()
                        .map(row -> row.node().path()));
        model.onRemoteTree(remote(model).requestId(), TREE);
        assertEquals(
                Optional.of("pom.xml"),
                model.state()
                        .open()
                        .work()
                        .files()
                        .selected()
                        .map(row -> row.node().path()));
    }

    private static final ContentClient.Tree ROOT = new ContentClient.Tree(
            COMMIT, List.of("README.md", "pom.xml"), List.of(".github", "src"), ContentClient.Extent.READING);

    private static Effect.LoadRemoteFiles reload(AppModel model) {
        return flat(model.update(Command.REFRESH)).stream()
                .filter(Effect.LoadRemoteFiles.class::isInstance)
                .map(Effect.LoadRemoteFiles.class::cast)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void theRootShowsFirstAndAFolderOpenedMeanwhileFillsWhenTheRestComes() {
        AppModel model = notCloned();
        long id = remote(model).requestId();
        model.onRemoteTree(id, ROOT);
        moveTo(model, "src");
        model.update(Command.OPEN);

        model.onRemoteTree(id, TREE);

        assertEquals(
                List.of(".github", "src", "src/main", "src/test", "README.md", "pom.xml"),
                model.state().open().work().files().rows().stream()
                        .map(row -> row.node().path())
                        .toList());
        assertEquals(
                Optional.of("src"),
                model.state()
                        .open()
                        .work()
                        .files()
                        .selected()
                        .map(row -> row.node().path()));
    }

    @Test
    void theFinderOpenWhileTheFilesAreReadFindsTheOnesThatCome() {
        AppModel model = notCloned();
        long id = remote(model).requestId();
        model.onRemoteTree(id, ROOT);
        model.update(Command.START_FILTER);
        "App".codePoints().forEach(letter -> model.update(new Action.Type(letter)));
        RepoPopup.FindFile find = (RepoPopup.FindFile) model.state().repoPopup().orElseThrow();
        assertTrue(find.reading());
        assertTrue(find.selected().isEmpty());

        model.onRemoteTree(id, TREE);

        find = (RepoPopup.FindFile) model.state().repoPopup().orElseThrow();
        assertFalse(find.reading());
        assertEquals("App", find.filter());
        assertEquals("src/main/java/App.java", find.selected().orElseThrow().path());
    }

    @Test
    void aReloadNamesTheCommitOnScreenOnceItsTreeIsWhole() {
        AppModel model = notCloned();
        model.onRemoteTree(remote(model).requestId(), ROOT);
        Effect.LoadRemoteFiles early = reload(model);
        assertEquals(Optional.empty(), early.known());
        assertFalse(early.blank());

        model.onRemoteTree(early.requestId(), TREE);

        // The first reload is still reading the lists
        model.onRepoDone(model.state().open().requestId());
        model.onWorkDone(model.state().open().requestId());
        assertEquals(Optional.of(COMMIT), reload(model).known());
    }

    @Test
    void filesReplacedByAClonesAreReadAgain() {
        AppModel model = withFiles();

        assertEquals(Optional.of(COMMIT), remote(model).known());
        model.onOperationDone(new OperationResult(
                model.state().open().actionId(),
                RepoOperation.CLONE,
                true,
                "Cloned",
                Optional.of(CloneFixtures.ROOT.resolve("gh-luna"))));
        model.onFiles(model.state().open().requestId(), List.of("local.txt"));
        assertEquals(Optional.empty(), remote(model).known(), "the tree on screen is the clone's");
    }

    @Test
    void overviewReadingMore120x24() throws IOException {
        AppModel model = notCloned();
        long id = remote(model).requestId();
        model.onRemoteTree(id, ROOT);
        model.onReadme(id, Optional.of(README));
        ScreensGoldenTest.assertGolden("overview-github-files-reading-120x24.txt", model, 120, 24);
    }

    @Test
    void anAnswerForAnOlderReadIsDropped() {
        AppModel model = notCloned();
        long first = remote(model).requestId();
        flat(model.update(Command.REFRESH));
        assertTrue(remote(model).requestId() > first);

        model.onRemoteTree(first, TREE);

        assertTrue(model.state().open().work().files().isEmpty());
        assertEquals(Optional.empty(), remote(model).commit());
    }

    @Test
    void aFailureIsShownInsteadOfTheTree() {
        AppModel model = notCloned();

        model.onRemoteTreeFailure(remote(model).requestId(), "The repository is empty: it has no files yet");

        assertEquals(
                Optional.of("The repository is empty: it has no files yet"),
                remote(model).failure());
        assertTrue(model.state().open().work().files().isEmpty());
    }

    @Test
    void aReadmeThatCannotBeReadLeavesTheTree() {
        AppModel model = notCloned();
        long id = remote(model).requestId();
        model.onRemoteTree(id, TREE);

        model.onReadmeFailure(id, "Too large to show here (2048 KB)");

        assertEquals(
                Optional.of("Too large to show here (2048 KB)"),
                model.state().open().work().readme().failure());
        assertFalse(model.state().open().work().files().isEmpty());
    }

    @Test
    void overviewNotCloned80x24() throws IOException {
        ScreensGoldenTest.assertGolden("overview-github-files-80x24.txt", withFiles(), 80, 24);
    }

    @Test
    void overviewNotCloned120x24() throws IOException {
        AppModel model = withFiles();
        moveTo(model, "src");
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("overview-github-files-120x24.txt", model, 120, 24);
    }

    @Test
    void overviewNotClonedReading120x24() throws IOException {
        ScreensGoldenTest.assertGolden("overview-github-reading-120x24.txt", notCloned(), 120, 24);
    }

    @Test
    void overviewNotCloned60x16() throws IOException {
        ScreensGoldenTest.assertGolden("overview-github-files-60x16.txt", withFiles(), 60, 16);
    }

    @Test
    void readme80x24() throws IOException {
        AppModel model = withFiles();
        moveTo(model, "README.md");
        Effect.ReadRemoteFile read = (Effect.ReadRemoteFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), README.text());
        ScreensGoldenTest.assertGolden("github-readme-80x24.txt", model, 80, 24);
    }

    @Test
    void githubFile80x24() throws IOException {
        AppModel model = withFiles();
        moveTo(model, "pom.xml");
        Effect.ReadRemoteFile read = (Effect.ReadRemoteFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "<project>\n  <artifactId>gh-luna</artifactId>\n</project>\n");
        ScreensGoldenTest.assertGolden("github-file-80x24.txt", model, 80, 24);
    }
}
