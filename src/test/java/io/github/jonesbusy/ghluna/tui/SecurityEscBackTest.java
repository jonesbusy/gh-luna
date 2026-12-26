package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Enter on a Dependabot alert's fixing pull request opens it on the pull requests tab, as every pull request opens.
 * Esc there must come back to the security popup over the tab it was opened from, and Esc again leave the user on that
 * tab, not on the pull requests tab.
 */
class SecurityEscBackTest {

    private static AppModel repository() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        return model;
    }

    /** From {@code section}: $, Enter on the alert, its fix found, Enter on it: the pull request is open. */
    private static AppModel fixOpenedFrom(AppModel model, Section section) {
        assertEquals(section, model.state().open().work().section());
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security()
                .onSecurityAlerts(
                        load.requestId(),
                        new SecurityClient.Listed(List.of(SecurityTest.alert(
                                5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40))));
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.security()
                .onFixingPull(
                        fix.requestId(),
                        new FixingPull(
                                Optional.of(
                                        new FixingPull.Pull(77, "Bump lodash", "open", "https://github.com/x/pull/77")),
                                false,
                                Optional.empty()));
        model.update(Command.OPEN);
        assertEquals(77, model.state().open().work().pull().orElseThrow().number());
        assertEquals(Section.PULLS, model.state().open().work().section());
        return model;
    }

    private static void escChainEndsOn(AppModel model, Section start) {
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals(start, model.state().open().work().section());
        RepoPopup.Security popup = assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
        assertEquals("5", popup.page().orElseThrow().alert().id());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(start, model.state().open().work().section());
    }

    @Test
    void fromTheOverviewEscEndsOnTheOverview() {
        AppModel model = fixOpenedFrom(repository(), Section.OVERVIEW);
        escChainEndsOn(model, Section.OVERVIEW);
    }

    @Test
    void fromTheIssuesTabEscEndsOnTheIssuesTab() {
        AppModel model = repository();
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        AppModel opened = fixOpenedFrom(model, Section.ISSUES);
        escChainEndsOn(opened, Section.ISSUES);
    }
}
