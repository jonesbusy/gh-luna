package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** What is left of the agents' plans, in the list that chooses one. */
class AgentQuotasTest {

    private static final List<AgentKind> INSTALLED =
            List.of(AgentKind.CLAUDE, AgentKind.CODEX, AgentKind.COPILOT, AgentKind.OPENCODE, AgentKind.PI);

    private static Effect opened(AppModel model, List<AgentKind> installed) {
        Effect.FindAgents find = (Effect.FindAgents) AgentFixtures.localAgent(model);
        return model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(installed, AgentFixtures.trusted(), false));
    }

    private static Effect.ReadQuotas reading(AppModel model) {
        return assertInstanceOf(Effect.ReadQuotas.class, opened(model, INSTALLED));
    }

    private static void answer(AppModel model, Effect.ReadQuotas read, Quota claude, Quota codex, Quota copilot) {
        model.agents().onAgentQuota(read.requestId(), AgentKind.CLAUDE, claude);
        model.agents().onAgentQuota(read.requestId(), AgentKind.CODEX, codex);
        model.agents().onAgentQuota(read.requestId(), AgentKind.COPILOT, copilot);
    }

    private static AgentPopup.Choosing list(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Choosing.class, model.state().agents().popup().orElseThrow());
    }

    private static List<String> rows(AppModel model, int width) {
        return ScreensGoldenTest.frame(model, width, 24).lines().toList();
    }

    private static String row(AppModel model, int width, String agent) {
        return rows(model, width).stream()
                .filter(line -> line.contains("│  " + agent) || line.contains("│› " + agent))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void theListIsOpenAndUsableWhileOnlyTheAgentsWithAQuotaAreAsked() {
        AppModel model = overview();
        Effect.ReadQuotas read = reading(model);
        assertEquals(List.of(AgentKind.CLAUDE, AgentKind.CODEX, AgentKind.COPILOT), read.kinds());
        assertEquals(CloneFixtures.CLONE, read.folder());

        model.update(Command.MOVE_DOWN);
        List<String> before = rows(model, 80);
        answer(model, read, QuotaFixtures.CLAUDE, QuotaFixtures.CODEX, QuotaFixtures.COPILOT);
        List<String> after = rows(model, 80);
        assertEquals(1, list(model).cursor());
        for (int index = 0; index < before.size(); index++) {
            for (AgentKind kind : INSTALLED) {
                assertEquals(
                        before.get(index).indexOf(kind.title()),
                        after.get(index).indexOf(kind.title()),
                        "no row moves");
            }
        }

        // An exhausted agent can still be chosen
        model.update(Command.OPEN);
        assertEquals(
                AgentKind.CODEX,
                assertInstanceOf(
                                AgentPopup.Asking.class,
                                model.state().agents().popup().orElseThrow())
                        .kind());
    }

    @Test
    void theAgentsWithAQuotaComeFirstWhateverTheOrderFound() {
        AppModel model = overview();
        Effect.ReadQuotas read = assertInstanceOf(
                Effect.ReadQuotas.class,
                opened(model, List.of(AgentKind.OPENCODE, AgentKind.PI, AgentKind.CODEX, AgentKind.COPILOT)));
        assertEquals(
                List.of(AgentKind.CODEX, AgentKind.COPILOT, AgentKind.OPENCODE, AgentKind.PI),
                list(model).choices());
        assertEquals(0, list(model).cursor());

        model.agents().onAgentQuota(read.requestId(), AgentKind.CODEX, new Quota.Unread("offline"));
        assertEquals(AgentKind.CODEX, list(model).choices().getFirst(), "an answer moves no row");
    }

    @Test
    void theBarsAndTheNumbersOfEveryAgentLineUpOnTheRight() {
        AppModel model = overview();
        answer(model, reading(model), QuotaFixtures.CLAUDE, QuotaFixtures.CODEX, QuotaFixtures.COPILOT);
        for (int width : List.of(60, 80, 120)) {
            String claude = row(model, width, "Claude Code");
            String heading = rows(model, width).stream()
                    .filter(line -> line.contains("What is left of each plan"))
                    .findFirst()
                    .orElseThrow();
            assertEquals(claude.lastIndexOf('%') + 1, heading.indexOf("each plan") + "each plan".length());
            for (String agent : List.of("Codex", "Copilot CLI")) {
                String row = row(model, width, agent);
                assertEquals(claude.lastIndexOf('%'), row.lastIndexOf('%'), agent + " at " + width);
                assertEquals(lastBar(claude), lastBar(row), agent + " at " + width);
            }
        }
    }

    /** The column after the last bar of a row, 0 without one. */
    private static int lastBar(String row) {
        return Math.max(row.lastIndexOf('█'), row.lastIndexOf('░')) + 1;
    }

    @Test
    void openingItAgainKeepsTheNumbersAndDropsOlderAnswers() {
        AppModel model = overview();
        Effect.ReadQuotas first = reading(model);
        answer(model, first, QuotaFixtures.CLAUDE, QuotaFixtures.CODEX, QuotaFixtures.COPILOT);
        model.update(Command.CLOSE_OVERLAY);
        Effect.ReadQuotas second = reading(model);
        assertTrue(row(model, 80, "Claude Code").contains("82%"), "no flicker");

        model.agents().onAgentQuota(first.requestId(), AgentKind.CLAUDE, new Quota.Unlimited());
        assertTrue(row(model, 80, "Claude Code").contains("82%"));
        model.agents().onAgentQuota(second.requestId(), AgentKind.CLAUDE, new Quota.Unlimited());
        assertTrue(row(model, 80, "Claude Code").contains("unlimited"));
    }

    @Test
    void escOnTheQuestionReadsThemAgainAndTheTrustPopupComesFirst() {
        AppModel model = overview();
        reading(model);
        model.update(Command.OPEN);
        assertInstanceOf(Effect.ReadQuotas.class, model.update(Command.CLOSE_OVERLAY));

        AppModel untrusted = overview();
        Effect.FindAgents find = (Effect.FindAgents) AgentFixtures.localAgent(untrusted);
        assertEquals(
                Effect.NONE,
                untrusted
                        .agents()
                        .onAgentsFound(
                                find.requestId(), AgentLookup.found(INSTALLED, AgentFixtures.firstTime(), false)));
        Effect.TrustAgentFolder trust = (Effect.TrustAgentFolder) untrusted.update(Command.OPEN);
        assertInstanceOf(
                Effect.ReadQuotas.class, untrusted.agents().onAgentFolderTrusted(trust.requestId(), Optional.empty()));
    }

    @Test
    void nothingIsReadWithoutAListOrWithoutAnAgentThatHasAQuota() {
        assertEquals(Effect.NONE, opened(overview(), List.of(AgentKind.CLAUDE)));
        assertEquals(Effect.NONE, opened(overview(), List.of(AgentKind.OPENCODE, AgentKind.PI)));
    }

    @Test
    void oneThatCannotBeReadHasNoNumberAndTheOthersKeepTheirs() {
        AppModel model = overview();
        answer(
                model,
                reading(model),
                new Quota.Unread("signed out, or on an API key"),
                QuotaFixtures.CODEX,
                new Quota.Unlimited());
        assertTrue(row(model, 80, "Claude Code").contains("quota not read: signed out, or on an API key"));
        assertTrue(!row(model, 80, "Claude Code").contains("%"));
        assertTrue(row(model, 80, "Codex").contains("resets in 42 min"));
        assertEquals(
                "",
                row(model, 80, "OpenCode").split("OpenCode")[1].split("│")[0].strip());
    }

    @Test
    void frames() throws IOException {
        AppModel model = overview();
        Effect.ReadQuotas read = reading(model);
        assertGolden("agent-quota-loading-80x24.txt", model, 80, 24);
        answer(model, read, QuotaFixtures.CLAUDE, QuotaFixtures.CODEX, QuotaFixtures.COPILOT);
        assertGolden("agent-quota-80x24.txt", model, 80, 24);
        assertGolden("agent-quota-120x24.txt", model, 120, 24);
        assertGolden("agent-quota-60x16.txt", model, 60, 16);
        answer(
                model,
                read,
                new Quota.Unread("signed out, or on an API key"),
                new Quota.Unread("no answer in time"),
                new Quota.Unlimited());
        assertGolden("agent-quota-unread-80x24.txt", model, 80, 24);
        assertGolden("agent-quota-unread-60x16.txt", model, 60, 16);
    }

    @Test
    void monochromeAndColourSayTheSame() {
        AppModel model = overview();
        answer(model, reading(model), QuotaFixtures.CLAUDE, QuotaFixtures.CODEX, QuotaFixtures.COPILOT);
        for (Theme theme : List.of(Theme.MONO, Theme.RGB)) {
            AppView view = new AppView(theme, "1.2.3", TestClock.FIXED);
            String frame = Frames.toPlainText(Frames.render(view.render(model.state(), 80, 24), 80, 24))
                    .replace('\\', '/');
            assertEquals(ScreensGoldenTest.frame(model, 80, 24), frame);
        }
    }
}
