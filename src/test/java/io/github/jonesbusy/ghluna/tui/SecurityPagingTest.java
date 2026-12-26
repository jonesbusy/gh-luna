package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The security popup shows GitHub's first page of alerts at once and reads the next one as the cursor nears the end of
 * the alerts read, as the other lists grow: the count says more exist, a refresh keeps the rows, and a page for an
 * older read or another kind is dropped.
 */
class SecurityPagingTest {

    private static final String NEXT = "/repositories/1/dependabot/alerts?state=open&per_page=100&after=Y3Vyc29y";

    /** {@code count} medium alerts numbered from {@code from}, the higher number the newer. */
    private static List<SecurityAlert> alerts(int from, int count) {
        return IntStream.range(from, from + count)
                .mapToObj(number -> (SecurityAlert) SecurityTest.alert(
                        number, AlertSeverity.MEDIUM, "pkg" + number, "npm", "package-lock.json", 1200 - number))
                .toList();
    }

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

    /** The popup with the first page of 100 alerts read, GitHub naming a next page. */
    private static AppModel firstPage() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security()
                .onSecurityAlerts(load.requestId(), new SecurityClient.Listed(alerts(1000, 100), Optional.of(NEXT)));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static Effect.LoadMoreSecurityAlerts toTheEnd(AppModel model) {
        return assertInstanceOf(Effect.LoadMoreSecurityAlerts.class, model.update(Command.END));
    }

    @Test
    void theFirstPageShowsAtOnceAndNoMoreIsReadUntilTheCursorNearsItsEnd() {
        AppModel model = firstPage();
        assertEquals(100, popup(model).alerts().orElseThrow().size());
        assertTrue(popup(model).more());
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        assertEquals(Effect.NONE, model.update(Command.PAGE_DOWN));
    }

    @Test
    void nearingTheEndReadsTheNextPageOnceAndItJoinsTheList() {
        AppModel model = firstPage();
        Effect.LoadMoreSecurityAlerts more = toTheEnd(model);
        assertEquals(SecurityKind.DEPENDABOT, more.kind());
        assertEquals(List.of(NEXT), more.next());
        String last = popup(model).selected().orElseThrow().id();
        // Already asked: moving again asks nothing more
        assertEquals(Effect.NONE, model.update(Command.MOVE_UP));
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));

        model.security().onMoreSecurityAlerts(more.requestId(), new SecurityClient.Listed(alerts(900, 100)));
        assertEquals(200, popup(model).alerts().orElseThrow().size());
        assertFalse(popup(model).more());
        assertEquals(last, popup(model).selected().orElseThrow().id());
        // The last page is read: nothing more to ask
        assertEquals(Effect.NONE, model.update(Command.END));
    }

    @Test
    void anAlertOnTwoPagesIsListedOnce() {
        AppModel model = firstPage();
        Effect.LoadMoreSecurityAlerts more = toTheEnd(model);
        model.security().onMoreSecurityAlerts(more.requestId(), new SecurityClient.Listed(alerts(1050, 100)));
        assertEquals(150, popup(model).alerts().orElseThrow().size());
    }

    @Test
    void aRefreshReadsTheFirstPageAgainKeepingTheRowsAndDropsThePageOfTheEarlierRead() {
        AppModel model = firstPage();
        Effect.LoadMoreSecurityAlerts more = toTheEnd(model);
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertEquals(100, popup(model).alerts().orElseThrow().size());
        model.security().onMoreSecurityAlerts(more.requestId(), new SecurityClient.Listed(alerts(900, 100)));
        assertEquals(100, popup(model).alerts().orElseThrow().size());
        // Nothing grows while the list is read again: its answer replaces it
        assertEquals(Effect.NONE, model.update(Command.MOVE_UP));
        assertEquals(Effect.NONE, model.update(Command.END));

        model.security()
                .onSecurityAlerts(again.requestId(), new SecurityClient.Listed(alerts(1001, 100), Optional.of(NEXT)));
        assertEquals(100, popup(model).alerts().orElseThrow().size());
        assertInstanceOf(Effect.LoadMoreSecurityAlerts.class, model.update(Command.END));
    }

    @Test
    void aPageForAnotherKindIsDropped() {
        AppModel model = firstPage();
        Effect.LoadMoreSecurityAlerts more = toTheEnd(model);
        model.update(Command.NEXT_TAB);
        assertEquals(SecurityKind.CODE_SCANNING, popup(model).kind());
        model.security().onMoreSecurityAlerts(more.requestId(), new SecurityClient.Listed(alerts(900, 100)));
        assertTrue(popup(model).alerts().isEmpty());
    }

    @Test
    void aPageThatCannotBeReadSaysWhyAndIsNotAskedAgainUntilRefresh() throws IOException {
        AppModel model = firstPage();
        Effect.LoadMoreSecurityAlerts more = toTheEnd(model);
        model.security().onMoreSecurityAlertsFailure(more.requestId(), "API rate limit exceeded");
        assertEquals(
                Optional.of("API rate limit exceeded"), popup(model).paging().failure());
        assertEquals(100, popup(model).alerts().orElseThrow().size());
        assertEquals(Effect.NONE, model.update(Command.MOVE_UP));
        assertEquals(Effect.NONE, model.update(Command.END));
        ScreensGoldenTest.assertGolden("security-more-failed-80x24.txt", model, 80, 24);

        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        model.security()
                .onSecurityAlerts(again.requestId(), new SecurityClient.Listed(alerts(1000, 100), Optional.of(NEXT)));
        assertInstanceOf(Effect.LoadMoreSecurityAlerts.class, model.update(Command.END));
    }

    /** {@code count} secrets numbered from {@code from}, generic ones or of a default pattern. */
    private static List<SecurityAlert> secrets(int from, int count, boolean generic) {
        return IntStream.range(from, from + count)
                .mapToObj(number -> (SecurityAlert) SecurityTest.secret(
                        number,
                        generic ? "password" : "slack_api_token",
                        generic ? "Password" : "Slack API Token",
                        generic ? "Generic" : "Slack",
                        generic ? "unknown" : "inactive",
                        false,
                        false,
                        List.of(),
                        1 + number % 50))
                .toList();
    }

    @Test
    void theDefaultAndTheGenericSecretsAreOneListEachPagedOnItsOwn() {
        String defaults = "/repositories/1/secret-scanning/alerts?state=open&per_page=100&hide_secret=true&page=2";
        String generic = defaults.replace("page=2", "secret_type=password&page=2");
        String lastGeneric = generic.replace("page=2", "page=3");
        AppModel model = repository();
        model.update(Command.SECURITY);
        model.update(Command.NEXT_TAB);
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        assertEquals(SecurityKind.SECRET_SCANNING, load.kind());
        List<SecurityAlert> first = new ArrayList<>(secrets(1000, 60, false));
        first.addAll(secrets(2000, 60, true));
        model.security()
                .onSecurityAlerts(load.requestId(), new SecurityClient.Listed(first, List.of(defaults, generic)));
        assertEquals(120, popup(model).rows().size());
        assertTrue(popup(model).more());
        // Sorted as one list: a generic secret, whose validity is unknown, is worse than an inactive one
        assertTrue(((SecretScanningAlert) popup(model).rows().getFirst()).generic());
        assertFalse(((SecretScanningAlert) popup(model).rows().getLast()).generic());

        Effect.LoadMoreSecurityAlerts more = toTheEnd(model);
        assertEquals(List.of(defaults, generic), more.next());
        List<SecurityAlert> second = new ArrayList<>(secrets(1100, 30, false));
        second.addAll(secrets(2100, 30, true));
        model.security()
                .onMoreSecurityAlerts(more.requestId(), new SecurityClient.Listed(second, List.of(lastGeneric)));
        assertEquals(180, popup(model).rows().size());
        assertTrue(popup(model).more());

        Effect.LoadMoreSecurityAlerts last = toTheEnd(model);
        assertEquals(List.of(lastGeneric), last.next());
        model.security().onMoreSecurityAlerts(last.requestId(), new SecurityClient.Listed(secrets(2200, 10, true)));
        assertEquals(190, popup(model).rows().size());
        assertFalse(popup(model).more());
        assertEquals(Effect.NONE, model.update(Command.END));

        // The filter covers both: every generic secret read, from each page
        model.update(Command.START_FILTER);
        "is:generic".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertEquals(100, popup(model).rows().size());
    }

    @Test
    void firstPage80x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-more-80x24.txt", firstPage(), 80, 24);
    }

    @Test
    void readingMore80x24() throws IOException {
        AppModel model = firstPage();
        toTheEnd(model);
        ScreensGoldenTest.assertGolden("security-reading-more-80x24.txt", model, 80, 24);
    }
}
