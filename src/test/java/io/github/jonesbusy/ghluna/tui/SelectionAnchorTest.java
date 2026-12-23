package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** After a refresh, the cursor stays on the item it was on: space, x and Enter never act on another one. */
class SelectionAnchorTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    @Test
    void theRepositoryListKeepsTheSelectedItemWhenItMoves() {
        Pane pane = Pane.loading()
                .withItems(new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42))), NOW)
                .moved(1);
        assertEquals(42, pane.selected().orElseThrow().number());

        pane = pane.withItems(
                new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(40), PullFixtures.item(41))), NOW);

        assertEquals(42, pane.selected().orElseThrow().number());
    }

    @Test
    void aGoneItemLeavesTheCursorWhereItWas() {
        Pane pane = Pane.loading()
                .withItems(new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42))), NOW)
                .moved(1);

        pane = pane.withItems(new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(43))), NOW);

        assertEquals(43, pane.selected().orElseThrow().number());
    }

    @Test
    void theDashboardKeepsTheSelectedItemWhenAnotherIsAssigned() {
        Dashboard dashboard = Dashboard.initial()
                .withItems(
                        Dashboard.Group.ASSIGNED,
                        new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42))),
                        NOW)
                .withFocus(Dashboard.Group.ASSIGNED)
                .moved(1);

        dashboard = dashboard.withAssigned(PullFixtures.item(43), true);
        assertEquals(42, dashboard.selected().orElseThrow().item().number());

        dashboard = dashboard.withoutItems(item -> item.number() == 43);
        assertEquals(42, dashboard.selected().orElseThrow().item().number());
    }

    @Test
    void theDashboardKeepsTheSelectedItemWhenItMoves() {
        Dashboard dashboard = Dashboard.initial()
                .withItems(
                        Dashboard.Group.MINE,
                        new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42))),
                        NOW)
                .moved(1);
        assertEquals(42, dashboard.selected().orElseThrow().item().number());

        dashboard = dashboard.withItems(
                Dashboard.Group.MINE, new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(41))), NOW);

        WorkItem selected = dashboard.selected().orElseThrow().item();
        assertEquals(42, selected.number());
    }
}
