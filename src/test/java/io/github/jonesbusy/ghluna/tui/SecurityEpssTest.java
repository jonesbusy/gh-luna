package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A Dependabot alert shows how likely its vulnerability is to be exploited (EPSS) and whether the package is a direct or
 * a transitive dependency, when GitHub gives them: never a zero for a missing one. With the filter and the orders.
 */
class SecurityEpssTest {

    static DependabotAlert alert(
            int number, AlertSeverity severity, String name, Optional<DependabotAlert.Epss> epss, String relationship) {
        DependabotAlert base = SecurityTest.alert(number, severity, name, "npm", "web/package-lock.json", number);
        return new DependabotAlert(
                base.number(),
                base.state(),
                base.severity(),
                base.packageName(),
                base.ecosystem(),
                base.manifest(),
                base.scope(),
                base.summary(),
                base.description(),
                base.ids(),
                base.vulnerableRange(),
                base.patchedVersion(),
                base.cvss(),
                base.createdAt(),
                base.url(),
                epss,
                relationship);
    }

    private static final List<SecurityAlert> ALERTS = List.of(
            alert(5, AlertSeverity.CRITICAL, "lodash", Optional.of(new DependabotAlert.Epss(0.0042, 0.7312)), "direct"),
            alert(
                    6,
                    AlertSeverity.HIGH,
                    "minimist",
                    Optional.of(new DependabotAlert.Epss(0.2715, 0.9921)),
                    "transitive"),
            alert(3, AlertSeverity.MEDIUM, "axios", Optional.empty(), ""),
            alert(4, AlertSeverity.LOW, "qs", Optional.of(new DependabotAlert.Epss(0.0001, 0.02)), "transitive"));

    private static AppModel listed() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS));
        return model;
    }

    private static List<String> filtered(String keyword) {
        FilterQuery query = FilterQuery.parse(keyword);
        return ALERTS.stream()
                .sorted(RepoPopup.Security.ORDER)
                .filter(alert -> SecurityFilter.keeps(alert, query, Map.of()))
                .map(SecurityAlert::id)
                .toList();
    }

    @Test
    void theRatingReadsAsAPercentageAndAPercentile() {
        DependabotAlert.Epss epss = new DependabotAlert.Epss(0.0042, 0.7312);
        assertEquals("0.4%", SecurityView.epssShort(epss));
        assertEquals("EPSS 0.42% · 73rd percentile", SecurityView.epssLong(epss));
        assertEquals("<0.1%", SecurityView.epssShort(new DependabotAlert.Epss(0.0001, 0.02)));
        assertEquals("EPSS <0.01% · 2nd percentile", SecurityView.epssLong(new DependabotAlert.Epss(0.00001, 0.02)));
        assertEquals("EPSS 27.15% · 99th percentile", SecurityView.epssLong(new DependabotAlert.Epss(0.2715, 0.9921)));
        assertEquals("EPSS 1.00% · 11th percentile", SecurityView.epssLong(new DependabotAlert.Epss(0.01, 0.111)));
        assertEquals("EPSS 1.00%", SecurityView.epssLong(new DependabotAlert.Epss(0.01, -1)));
    }

    @Test
    void theFilterKnowsTheRelationshipAndTheRating() {
        assertEquals(List.of("5"), filtered("is:direct"));
        assertEquals(List.of("6", "4"), filtered("is:transitive"));
        assertEquals(List.of("6"), filtered("epss:>1"));
        assertEquals(List.of("5", "6"), filtered("epss:>=0.4"));
        assertEquals(List.of("5", "4"), filtered("epss:<1"));
        // An alert GitHub does not rate never matches a rating, either way
        assertEquals(List.of("5", "6", "4"), filtered("-axios epss:>=0"));
        assertEquals(List.of(), filtered("axios epss:<100"));
    }

    @Test
    void theOrderByEpssPutsTheHighestFirstAndTheUnratedLast() {
        assertEquals(
                List.of("6", "5", "4", "3"),
                AlertSort.EPSS
                        .sorted(ALERTS.stream().sorted(RepoPopup.Security.ORDER).toList())
                        .stream()
                        .map(SecurityAlert::id)
                        .toList());
        AppModel model = listed();
        model.update(Command.SORT);
        assertEquals("EPSS", model.state().sortMenu().orElseThrow().options().getLast());
    }

    @Test
    void theLineUnderTheListAndThePageNameTheRelationship() throws IOException {
        AppModel model = listed();
        ScreensGoldenTest.assertGolden("security-epss-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-epss-120x24.txt", model, 120, 24);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-epss-alert-80x24.txt", model, 80, 24);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("EPSS 0.42% · 73rd percentile"));
    }

    @Test
    void anAlertWithoutThemShowsNothingForThem() throws IOException {
        AppModel model = listed();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        String frame = ScreensGoldenTest.frame(model, 120, 24);
        assertTrue(!frame.contains("0.0%"));
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-epss-none-alert-80x24.txt", model, 80, 24);
    }
}
