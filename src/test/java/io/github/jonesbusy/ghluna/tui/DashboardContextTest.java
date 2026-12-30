package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The organisation or user whose work the dashboard lists, chosen with c. */
class DashboardContextTest {

    private static final RepoRef MINE = new RepoRef("octocat", "dotfiles");
    private static final RepoRef THEIRS = new RepoRef("Octo-Org", "site");

    private static AppModel started() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        return model;
    }

    private static void owners(AppModel model, String... organisations) {
        model.onOwners(
                model.state().picker().requestId(),
                new RepoListing.Owners("octocat", "GH_TOKEN", List.of(organisations)));
    }

    private static WorkItem pull(RepoRef repo, int number) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                repo,
                number,
                "Change " + number,
                "octocat",
                WorkItem.State.OPEN,
                false,
                Optional.of("feature"),
                List.of(),
                TestClock.NOW.minus(Duration.ofHours(3)),
                "https://github.com/" + repo.fullName() + "/pull/" + number);
    }

    private static void answer(AppModel model, long id, WorkItem... mine) {
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(
                    id, group, new Items.Ready(group == Dashboard.Group.MINE ? List.of(mine) : List.<WorkItem>of()));
            model.onDashboardDone(id, group);
        }
    }

    /** The dashboard of octocat, a member of octo-org and github, with a pull request in two owners' repositories. */
    private static AppModel dashboard() {
        AppModel model = started();
        owners(model, "octo-org", "github");
        answer(model, model.state().dashboard().requestId(), pull(MINE, 1), pull(THEIRS, 2));
        return model;
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    /** Chooses octo-org, whose rows are not read yet. */
    private static Effect.LoadDashboard octoOrg(AppModel model) {
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        return assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.OPEN));
    }

    private static Optional<String> owner(AppModel model) {
        return model.state().dashboard().context().owner();
    }

    private static List<Integer> numbers(AppModel model) {
        return model.state().dashboard().rows(Dashboard.Group.MINE).stream()
                .map(WorkItem::number)
                .toList();
    }

    private static AppView view() {
        return new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(view().render(model.state(), width, height), width, height));
    }

    @Test
    void cListsEverythingTheUserAndTheirOrganisationsAndEscKeepsTheContext() {
        AppModel model = dashboard();

        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE));

        assertEquals(KeyMap.DASHBOARD_CONTEXT_HINTS, view().hintsFor(model.state()));
        String popup = frame(model, 80, 24);
        assertTrue(popup.contains("› Everything ✓"), popup);
        assertTrue(popup.contains("octocat (you)"), popup);
        assertTrue(popup.contains("octo-org"), popup);

        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertFalse(model.state().choosingContext());
        assertEquals(Optional.empty(), owner(model));
        assertEquals(List.of(1, 2), numbers(model));
    }

    @Test
    void enterReadsTheOwnerAndDropsTheOldRowsAndTheirMarks() {
        AppModel model = dashboard();
        long before = model.state().dashboard().requestId();
        model.update(Command.MARK);

        Effect.LoadDashboard load = octoOrg(model);

        assertEquals(Optional.of("octo-org"), load.owner());
        assertFalse(load.refresh(), "a recent search of the same context is reused");
        assertEquals(List.of(), numbers(model));
        assertEquals(List.of(), model.state().dashboard().bulk().marked());
        answer(model, before, pull(MINE, 1));
        assertEquals(List.of(), numbers(model), "an answer for the old context is dropped");
        answer(model, load.requestId(), pull(THEIRS, 2));
        assertEquals(List.of(2), numbers(model));
        assertTrue(frame(model, 80, 24).contains("Context octo-org"));

        Effect.LoadDashboard again =
                assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.REFRESH), "r keeps the context");
        assertEquals(Optional.of("octo-org"), again.owner());
    }

    @Test
    void theContextShownIsNotReadAgain() {
        AppModel model = dashboard();
        octoOrg(model);

        model.update(Command.CHANGE_SCOPE);
        assertEquals(Effect.NONE, model.update(Command.OPEN), "the cursor starts on the context shown");
        assertFalse(model.state().choosingContext());

        model.update(Command.CHANGE_SCOPE);
        type(model, "OCTO-org");
        assertEquals(Effect.NONE, model.update(Command.OPEN), "GitHub ignores the case of a login");
        assertEquals(Optional.of("octo-org"), owner(model));
    }

    @Test
    void aLoginCanBeTypedAndIsListedWhileItIsShown() {
        AppModel model = dashboard();
        model.update(Command.CHANGE_SCOPE);
        type(model, "kube netes!");
        model.update(Command.BACKSPACE);
        model.update(new Action.Paste("s\n"));

        Effect.LoadDashboard load = assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.OPEN));

        assertEquals(Optional.of("kubenetes"), load.owner());
        model.update(Command.CHANGE_SCOPE);
        assertTrue(frame(model, 80, 24).contains("› kubenetes ✓"));
    }

    @Test
    void anInvalidLoginIsRefusedAndEscClearsItBeforeClosing() {
        AppModel model = dashboard();
        model.update(Command.CHANGE_SCOPE);
        type(model, "-org");

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(frame(model, 80, 24).contains("Not a valid login"));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().choosingContext());
        assertFalse(frame(model, 80, 24).contains("Not a valid login"));
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().choosingContext());
    }

    @Test
    void theFilterOfATileAndTheContextNeverChangeEachOther() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        type(model, "change");
        model.update(Command.MOVE_DOWN);
        ListFilter filter = model.state().dashboard().filter(Dashboard.Group.MINE);
        assertEquals("change", filter.keyword());

        Effect.LoadDashboard load = octoOrg(model);
        answer(model, load.requestId(), pull(THEIRS, 2));

        assertEquals(
                "change", model.state().dashboard().filter(Dashboard.Group.MINE).keyword());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", model.state().dashboard().filter(Dashboard.Group.MINE).keyword());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.of("octo-org"), owner(model), "Esc never leaves the context");
    }

    @Test
    void theContextStaysWhenTheDashboardIsLeft() {
        AppModel model = dashboard();
        Effect.LoadDashboard load = octoOrg(model);
        answer(model, load.requestId(), pull(THEIRS, 2));

        model.update(Command.SHOW_PICKER);
        model.update(Command.SHOW_DASHBOARD);

        assertEquals(Optional.of("octo-org"), owner(model));
        assertEquals(List.of(2), numbers(model));
    }

    @Test
    void theCursorStaysOnItsOptionWhenTheOrganisationsArrive() {
        AppModel model = started();
        model.update(Command.CHANGE_SCOPE);
        type(model, "zeta");
        model.update(Command.OPEN);
        model.update(Command.CHANGE_SCOPE);

        owners(model, "octo-org");

        assertTrue(frame(model, 80, 24).contains("› zeta ✓"));
    }

    @Test
    void anItemOfAnotherOwnerDoesNotJoinATile() {
        AppModel model = dashboard();
        Effect.LoadDashboard load = octoOrg(model);
        answer(model, load.requestId(), pull(THEIRS, 2));
        Dashboard dashboard = model.state().dashboard();

        assertEquals(
                1,
                dashboard.withOpened(pull(MINE, 3)).rows(Dashboard.Group.MINE).size());
        assertEquals(
                2,
                dashboard.withOpened(pull(THEIRS, 3)).rows(Dashboard.Group.MINE).size(),
                "the case of the owner does not matter");
        assertEquals(
                0,
                dashboard
                        .withRequested(pull(MINE, 3), true)
                        .rows(Dashboard.Group.REVIEW)
                        .size());
    }

    @Test
    void aChangeMadeHereMakesTheNextContextAskGitHubAgain() {
        Dashboard dashboard = dashboard().state().dashboard();

        assertFalse(dashboard.context().edited());
        assertTrue(dashboard.withoutItems(item -> true).context().edited());
        assertTrue(dashboard.withAssigned(pull(MINE, 1), true).context().edited());
        assertTrue(dashboard.withRelabelled(item -> item).context().edited());
        assertFalse(dashboard.withDecisions(List.of(pull(MINE, 1))).context().edited(), "a read is no change");
    }

    @Test
    void aProposalKeepsTheKeys() {
        AppModel model = dashboard();
        model.update(Command.CLOSE);
        assertTrue(model.state().dashboard().bulk().proposed().isPresent());

        model.update(Command.CHANGE_SCOPE);

        assertFalse(model.state().choosingContext());
    }

    /** The dashboard of octo-org, once GitHub answered. */
    private static AppModel octoOrgRead(WorkItem... mine) {
        AppModel model = dashboard();
        answer(model, octoOrg(model).requestId(), mine);
        return model;
    }

    @Test
    void popup80x24() throws IOException {
        AppModel model = dashboard();
        model.update(Command.CHANGE_SCOPE);
        ScreensGoldenTest.assertGolden("dashboard-context-popup-80x24.txt", model, 80, 24);
    }

    @Test
    void popup60x16() throws IOException {
        AppModel model = dashboard();
        model.update(Command.CHANGE_SCOPE);
        ScreensGoldenTest.assertGolden("dashboard-context-popup-60x16.txt", model, 60, 16);
    }

    @Test
    void context80x24() throws IOException {
        AppModel model = octoOrgRead(pull(THEIRS, 2), pull(THEIRS, 3));
        ScreensGoldenTest.assertGolden("dashboard-context-80x24.txt", model, 80, 24);
    }

    @Test
    void context60x16() throws IOException {
        AppModel model = octoOrgRead(pull(THEIRS, 2), pull(THEIRS, 3));
        ScreensGoldenTest.assertGolden("dashboard-context-60x16.txt", model, 60, 16);
    }

    @Test
    void contextWithAFilter() throws IOException {
        AppModel model = octoOrgRead(pull(THEIRS, 2), pull(THEIRS, 3));
        model.update(Command.START_FILTER);
        type(model, "3");
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("dashboard-context-filtered-80x24.txt", model, 80, 24);
    }

    @Test
    void contextWithNothingInIt() throws IOException {
        ScreensGoldenTest.assertGolden("dashboard-context-empty-80x24.txt", octoOrgRead(), 80, 24);
    }
}
